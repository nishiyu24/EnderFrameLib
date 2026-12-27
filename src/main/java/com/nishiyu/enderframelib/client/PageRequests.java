package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.RequestUiC2SPacket;

import java.util.HashMap;
import java.util.Map;

/**
 * 面が見えたが頁がまだ無いときの、サーバーへの頼み（Minecraft のスレッド。EF2-18）。セッションは頁が届いたときに作る。以前は描く側が
 * 空のセッションを先に作ったので、壊した画面が消えるまでの数フレームに空の頁ができ、固まったうえに 2 分残った。
 */
public final class PageRequests {
    /** 頼み直すまでの間隔（ミリ秒）。 */
    static final double INTERVAL_MS = 2000;

    /** 答えを待っている UI の ID → 頼んだ時刻。 */
    private static final Map<String, Double> WAITING = new HashMap<>();

    private PageRequests() {}

    /** 頁を頼む（描くたびに呼ぶ。答えを待っている間は送らない）。 */
    public static void ask(String id) {
        double now = ClientFrameClock.now();
        WAITING.values().removeIf(at -> now - at > INTERVAL_MS);
        if (WAITING.putIfAbsent(id, now) == null) ClientScreenInteractionManager.sendToServer(new RequestUiC2SPacket(id));
    }

    /** 頁が届いた。閉じられたら、待たずに頼み直せる。 */
    public static void answered(String id) { WAITING.remove(id); }

    /** ワールドを離れた。 */
    static void clear() { WAITING.clear(); }
}
