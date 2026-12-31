package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.Picture;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * 比べる相手の絵を、ページごとに 1 枚覚える（ページの全体）。最後に撮った絵か、その後でファイルが直されていれば、直す前の姿。撮っておくのを忘れても、直した
 * ところが分かる。どのスレッドからでもよい。
 */
final class AiShots {
    /** 撮る絵の、長い辺の画素の上限。 */
    static final int MOST_SIDE = 2048;
    /** 覚えるページの数。 */
    private static final int MOST = 10;

    /**
     * @param density 1 CSS px の画素の数
     * @param edited  ファイルが直される前の姿か（まだ比べていない）
     */
    record Shot(Picture picture, float density, boolean edited) {}

    private final Map<String, Shot> shots = new ConcurrentHashMap<>();

    @Nullable Shot last(String page) { return shots.get(page); }

    void taken(String page, Picture picture, float density) { keep(page, new Shot(picture, density, false)); }

    /** 直されたファイルがページに出る直前（Minecraft のスレッド）。続けて直されたら、初めの 1 回だけ撮る。 */
    void beforeNewFiles(String page, SessionContext session, PageHands hands) {
        Shot last = shots.get(page);
        if (last != null && last.edited || session.frame().committed() == null) return;
        float density = last != null ? last.density : fitting(session);
        try {
            keep(page, new Shot(hands.pictureNow(density), density, true));
        } catch (RuntimeException e) { // 比べられないだけで、直したファイルは出す
            DevTools.LOGGER.warn("could not take a picture of {} before its files changed", page, e);
        }
    }

    /** ページの全体が {@link #MOST_SIDE} に収まる、1 以下の密度。 */
    static float fitting(SessionContext session) { return Math.min(1, (float) MOST_SIDE / Math.max(session.width(), session.height())); }

    private void keep(String page, Shot shot) {
        if (shots.size() >= MOST && !shots.containsKey(page)) shots.clear();
        shots.put(page, shot);
    }

    void forget() { shots.clear(); }
}
