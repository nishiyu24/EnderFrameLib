package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.loader.client.KeyPress;
import java.util.ServiceLoader;

/**
 * ページに重ねるツールの口（EF13-7・EF13-12）。ツールは別の MOD（DevTools）にあり、本体はそれを知らずに、{@code META-INF/services} で見つける。入って
 * いなければ、何もしないツールが答える。{@link #opens} のほかは、Minecraft のスレッドで呼ぶ。座標は GUI の単位。
 */
public interface PageTool {
    /** これから {@code session} のページを開く。まだビューも無く、時間を聞き始める（{@link SessionContext#work}）ことだけができる。どのスレッドからでも来る。 */
    default void opens(SessionContext session) {}

    /** ページ {@code session} を、窓の {@code (x, y)} から、1 CSS px を {@code scale} 単位にして描いた。 */
    default void drawn(SessionContext session, double x, double y, float scale) {}

    /** この点のポインターは、ツールのものか。下のページには、ポインターが無いことにする。 */
    default boolean covers(double x, double y) { return false; }

    /** 開いている画面が、これから受けるキー。使ったら true（画面にもほかの MOD にも届かない）。 */
    default boolean key(KeyPress press) { return false; }

    /** 入っているツール。 */
    static PageTool get() { return Installed.TOOL; }

    /** 初めて聞かれたときに、1 度だけ探す。 */
    final class Installed {
        private static final PageTool TOOL = ServiceLoader.load(PageTool.class, PageTool.class.getClassLoader()).findFirst().orElse(new PageTool() {});

        private Installed() {}
    }
}
