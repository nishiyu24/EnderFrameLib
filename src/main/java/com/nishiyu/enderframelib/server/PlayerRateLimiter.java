package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

/**
 * プレイヤー単位の回数の制限。C2S パケットの共通の入口。
 *
 * <p>時刻は処理するときに取るので、サーバーが詰まった後は溜まった操作が同じ瞬間に処理される。「前の操作から何 ms」で断ると、遊ぶ人が普通に
 * 打った文字とその後のクリックまで失われた（EF1-7）。{@link Rate#burst} 回までは続けて受け、長い時間の平均だけを {@link Rate#intervalMs}
 * に 1 回へ抑える。値の変更は、超えても最後の値を 1 つ覚えておいて後で渡す（{@link #submit}）。</p>
 *
 * <p>キーはパケット側が決めるが、<b>クライアントが自由に変えられる値をキーに混ぜてはいけない</b>。以前 {@code WebActionC2SPacket} は
 * {@code ElementId} をキーに入れていたため、要素 ID を変えるだけで制限を完全に迂回できた（I-7）。</p>
 */
@ApiStatus.Internal
final class PlayerRateLimiter {

    /**
     * @param intervalMs 長い時間の平均で、この間隔に 1 回まで
     * @param burst      続けて受ける回数（使った分は {@code intervalMs} に 1 回ずつ戻る）
     */
    record Rate(long intervalMs, int burst) {}

    /** 1 プレイヤーが同時に使えるキーの数の上限（無制限マップ化の防止）。 */
    private static final int MAX_KEYS_PER_PLAYER = 64;
    /** 1 プレイヤーの待っている値の数の上限。 */
    private static final int MAX_WAITING_PER_PLAYER = 16;

    /** 後で渡す値の変更。 */
    private record Waiting(String key, Rate rate, ServerPlayer player, Runnable action) {}

    private static final class Player {
        /** キーごとの、使った分が戻り切る時刻（ms）。過ぎていれば満タン。 */
        final Map<String, Long> fullAt = new HashMap<>();
        /** 欄ごとの、まだ渡していない最後の値（入れた順）。 */
        final Map<String, Waiting> waiting = new LinkedHashMap<>();
        long dropped;
    }

    // プレイヤーUUID単位に階層化し、ログアウト時の安全な解放を実現
    private static final Map<UUID, Player> RATE_LIMITS = new ConcurrentHashMap<>();

    private PlayerRateLimiter() {}

    /** 今の時刻（ms）。進むだけの時計（壁の時計の修正に影響されない）。 */
    static long now() {
        return System.nanoTime() / 1_000_000L;
    }

    /** {@code key} の操作を 1 回受けてよいか。受けたら回数を使う。 */
    static boolean allow(ServerPlayer player, String key, Rate rate, long nowMs) {
        if (player == null || key == null) return false;
        Player p = RATE_LIMITS.computeIfAbsent(player.getUUID(), k -> new Player());
        synchronized (p) {
            if (take(p, key, rate, nowMs)) return true;
            p.dropped++;
            return false;
        }
    }

    private static boolean take(Player p, String key, Rate rate, long nowMs) {
        p.fullAt.values().removeIf(at -> at <= nowMs); // 満タンのキーは覚えなくてよい
        long at = Math.max(p.fullAt.getOrDefault(key, nowMs), nowMs) + rate.intervalMs();
        if (at - nowMs > rate.intervalMs() * rate.burst()) return false;
        if (p.fullAt.size() >= MAX_KEYS_PER_PLAYER && !p.fullAt.containsKey(key)) return false;
        p.fullAt.put(key, at);
        return true;
    }

    /**
     * {@code action} を、受けてよければすぐ動かす。受けられないときは、値の変更（{@code slot} が欄を指す）なら同じ欄の前の値と置き換えて
     * 覚え、受けられるようになってから {@link #runWaiting} で動かす。それ以外（{@code slot} が null）は捨てて数える。
     *
     * <p>待っている値は、後から届いた操作より先に動かす（打った文字を渡す前に送信ボタンを処理しない）。</p>
     */
    static void submit(ServerPlayer player, String key, Rate rate, long nowMs, String slot, Runnable action) {
        if (player == null || key == null) return;
        Player p = RATE_LIMITS.computeIfAbsent(player.getUUID(), k -> new Player());
        String place = slot != null ? key + '\n' + slot : null;
        if (place != null) {
            synchronized (p) {
                p.waiting.remove(place); // 古い値はもう要らない
            }
        }
        runWaiting(p, nowMs, key);
        synchronized (p) {
            boolean behind = p.waiting.values().stream().anyMatch(w -> w.key().equals(key));
            if (behind || !take(p, key, rate, nowMs)) {
                if (place != null && p.waiting.size() < MAX_WAITING_PER_PLAYER) {
                    p.waiting.put(place, new Waiting(key, rate, player, action));
                } else {
                    p.dropped++;
                    EnderFrameLib.LOGGER.debug("操作が多すぎるため捨てました: player={} key={}", player.getUUID(), key);
                }
                return;
            }
        }
        action.run();
    }

    /** 待っている値のうち、受けられるようになったものを動かす（サーバーの tick から）。 */
    static void runWaiting(long nowMs) {
        for (Player p : RATE_LIMITS.values()) runWaiting(p, nowMs, null);
    }

    private static void runWaiting(Player p, long nowMs, String onlyKey) {
        while (true) {
            Waiting next = null;
            synchronized (p) {
                for (Iterator<Waiting> it = p.waiting.values().iterator(); it.hasNext() && next == null; ) {
                    Waiting w = it.next();
                    if (onlyKey != null && !onlyKey.equals(w.key()) || !take(p, w.key(), w.rate(), nowMs)) continue;
                    it.remove();
                    next = w;
                }
            }
            if (next == null) return;
            if (next.player().hasDisconnected() || next.player().isRemoved()) continue;
            try {
                next.action().run();
            } catch (RuntimeException e) { // 利用者の受け手の失敗で、サーバーの tick を止めない
                EnderFrameLib.LOGGER.error("[EnderFrameLib] a delayed UI action failed", e);
            }
        }
    }

    static void clearPlayer(UUID uuid) {
        if (uuid != null) {
            RATE_LIMITS.remove(uuid);
        }
    }

    /** サーバー停止時に全ての static 状態を捨てる（I-6）。 */
    static void clearAll() {
        RATE_LIMITS.clear();
    }

    static int trackedPlayerCount() {
        return RATE_LIMITS.size();
    }

    /** 今いるプレイヤーの、捨てた操作の数。 */
    static long droppedCount() {
        long n = 0;
        for (Player p : RATE_LIMITS.values()) {
            synchronized (p) {
                n += p.dropped;
            }
        }
        return n;
    }
}
