package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;

/**
 * プレイヤー単位の回数の制限。C2S パケットの共通の入口。
 *
 * <p>時刻は処理するときに取るので、サーバーが詰まった後は溜まった操作が同じ瞬間に処理される。「前の操作から何 ms」で断ると、遊ぶ人が普通に
 * 打った文字とその後のクリックまで失われた（EF1-7）。{@link Rate#burst} 回までは続けて受け、長い時間の平均だけを {@link Rate#intervalMs}
 * に 1 回へ抑える。値の変更は、超えても最後の値を 1 つ覚えておいて後で渡す（{@link #submit}）。</p>
 *
 * <p>回数は 2 段で数える（EF1-12）: 画面やチャンネルごとの {@link Limit#each} と、その種類の全部を合わせた {@link Limit#total}。
 * <b>{@code id} にクライアントが自由に変えられる値を渡さない</b>（サーバーが知らない ID は、呼び手が 1 つにまとめる）。以前は要素 ID（I-7）や
 * 無いセッションの ID を変えるだけで制限を抜けられた。{@code total} は、在る ID を回されたときの歯止めで、覚える {@code id} の数もこれで決まる
 * （どの種類でも、受けた分しか覚えず、およそ 1 秒で忘れる）。</p>
 */
@ApiStatus.Internal
final class PlayerRateLimiter {

    /**
     * @param intervalMs 長い時間の平均で、この間隔に 1 回まで
     * @param burst      続けて受ける回数（使った分は {@code intervalMs} に 1 回ずつ戻る）
     */
    record Rate(long intervalMs, int burst) {

        /** この {@code n} 倍まで受ける回数。 */
        Rate times(int n) {
            return new Rate(Math.max(1, intervalMs / n), burst * n);
        }
    }

    /**
     * 操作の種類 1 つの制限。
     *
     * @param name  種類の名前（種類どうしは回数を分け合わない）
     * @param each  {@code id} 1 つあたり
     * @param total 1 プレイヤーの、全ての {@code id} の合計
     */
    record Limit(String name, Rate each, Rate total) {}

    /** 1 プレイヤーの待っている値の数の上限。 */
    private static final int MAX_WAITING_PER_PLAYER = 16;

    /** 後で渡す値の変更。 */
    private record Waiting(Limit limit, String id, ServerPlayer player, Runnable action) {

        boolean isFor(Limit otherLimit, String otherId) {
            return limit.name().equals(otherLimit.name()) && id.equals(otherId);
        }
    }

    private static final class Player {
        /** 種類の名前（合計）と「種類・ID」ごとの、使った分が戻り切る時刻（ms）。過ぎていれば満タン。 */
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

    /** {@code id} への操作を 1 回受けてよいか。受けたら回数を使う。 */
    static boolean allow(ServerPlayer player, Limit limit, String id, long nowMs) {
        if (player == null || id == null) return false;
        Player p = RATE_LIMITS.computeIfAbsent(player.getUUID(), k -> new Player());
        synchronized (p) {
            if (take(p, limit, id, nowMs)) return true;
            p.dropped++;
            return false;
        }
    }

    /** ID と合計の両方に空きがあれば、両方の回数を使う（片方でも無ければ、どちらも使わない）。 */
    private static boolean take(Player p, Limit limit, String id, long nowMs) {
        p.fullAt.values().removeIf(at -> at <= nowMs); // 満タンのものは覚えなくてよい
        String key = limit.name() + '\n' + id;
        long each = after(p, key, limit.each(), nowMs), total = after(p, limit.name(), limit.total(), nowMs);
        if (each < 0 || total < 0) return false;
        p.fullAt.put(key, each);
        p.fullAt.put(limit.name(), total);
        return true;
    }

    /** もう 1 回使った後の、戻り切る時刻。空きが無ければ -1。 */
    private static long after(Player p, String key, Rate rate, long nowMs) {
        long at = p.fullAt.getOrDefault(key, nowMs) + rate.intervalMs();
        return at - nowMs > rate.intervalMs() * rate.burst() ? -1 : at;
    }

    /**
     * {@code action} を、受けてよければすぐ動かす。受けられないときは、値の変更（{@code slot} が欄を指す）なら同じ欄の前の値と置き換えて
     * 覚え、受けられるようになってから {@link #runWaiting} で動かす。それ以外（{@code slot} が null）は捨てて数える。
     *
     * <p>待っている値は、後から届いた操作より先に動かす（打った文字を渡す前に送信ボタンを処理しない）。</p>
     */
    static void submit(ServerPlayer player, Limit limit, String id, long nowMs, String slot, Runnable action) {
        if (player == null || id == null) return;
        Player p = RATE_LIMITS.computeIfAbsent(player.getUUID(), k -> new Player());
        String place = slot != null ? limit.name() + '\n' + id + '\n' + slot : null;
        if (place != null) {
            synchronized (p) {
                p.waiting.remove(place); // 古い値はもう要らない
            }
        }
        runWaiting(p, nowMs, w -> w.isFor(limit, id));
        synchronized (p) {
            boolean behind = p.waiting.values().stream().anyMatch(w -> w.isFor(limit, id));
            if (behind || !take(p, limit, id, nowMs)) {
                if (place != null && p.waiting.size() < MAX_WAITING_PER_PLAYER) {
                    p.waiting.put(place, new Waiting(limit, id, player, action));
                } else {
                    p.dropped++;
                    EnderFrameLib.LOGGER.debug("操作が多すぎるため捨てました: player={} {}={}", player.getUUID(), limit.name(), id);
                }
                return;
            }
        }
        action.run();
    }

    /** 待っている値のうち、受けられるようになったものを動かす（サーバーの tick から）。 */
    static void runWaiting(long nowMs) {
        for (Player p : RATE_LIMITS.values()) runWaiting(p, nowMs, w -> true);
    }

    private static void runWaiting(Player p, long nowMs, Predicate<Waiting> which) {
        while (true) {
            Waiting next = null;
            synchronized (p) {
                for (Iterator<Waiting> it = p.waiting.values().iterator(); it.hasNext() && next == null; ) {
                    Waiting w = it.next();
                    if (!which.test(w) || !take(p, w.limit(), w.id(), nowMs)) continue;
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
