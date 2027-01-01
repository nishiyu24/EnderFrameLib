package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.RequestUiC2SPacket;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * 面が見えたがページがまだ無いときの、サーバーへの頼み（Minecraft のスレッド。EF2-18）。セッションはページが届いたときに作る。以前は描く側が
 * 空のセッションを先に作ったので、壊した画面が消えるまでの数フレームに空のページができ、固まったうえに 2 分残った。
 */
public final class PageRequests {
    /** 頼み直すまでの間隔（ミリ秒）。 */
    static final double INTERVAL_MS = 2000;

    /** ページを頼んだ面の大きさ（ブロック）。届いたページの細かさを決める。 */
    public record Blocks(float width, float height) {}

    private record Request(double at, @Nullable Blocks blocks) {}

    /** 答えを待っている UI の ID → 頼み。 */
    private static final Map<String, Request> WAITING = new HashMap<>();

    private PageRequests() {}

    /** ページを頼む（描くたびに呼ぶ。答えを待っている間は送らない）。{@code blocks} は映す面（決まった大きさが無ければ null）。 */
    public static void ask(String id, @Nullable Blocks blocks) { ask(id, blocks, ClientFrameClock.now()); }

    static void ask(String id, @Nullable Blocks blocks, double now) {
        WAITING.values().removeIf(r -> now - r.at > INTERVAL_MS);
        if (WAITING.containsKey(id)) return;
        RequestUiC2SPacket packet = new RequestUiC2SPacket(id);
        // 長すぎる ID は、待っても送れない。ワールドを離れるまで覚えておき、断ったことを何度も書かない
        WAITING.put(id, new Request(packet.fits() ? now : Double.POSITIVE_INFINITY, blocks));
        ServerLink.send(packet);
    }

    /** ページ {@code id} を頼んだ面（頼んでいない・決まった大きさが無いなら null）。 */
    public static @Nullable Blocks asker(String id) {
        Request r = WAITING.get(id);
        return r == null ? null : r.blocks;
    }

    /** ページが届いた。閉じられたら、待たずに頼み直せる。 */
    public static void answered(String id) { WAITING.remove(id); }

    /** ワールドを離れた。 */
    static void clear() { WAITING.clear(); }
}
