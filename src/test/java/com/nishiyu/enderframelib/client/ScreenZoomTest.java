package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import io.github.bulixengine.host.KeyMods;
import java.nio.file.Path;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

/** Ctrl とホイールで、ページを拡大・縮小する（EF14-4）。画面の口から、ページの大きさまで。 */
class ScreenZoomTest {
    private static final String ID = "screen_zoom_test";
    private static final String PAGE = """
            <style>body { margin: 0 } #list { height: 200px; overflow: auto } #list div { height: 4000px } #own { height: 100px }</style>
            <div id=list><div></div></div><div id=own onwheel=turn></div>""";
    private static final int W = 1000, H = 500;

    private static final class Probe extends AbstractEnderScreen {
        Probe(int width, int height) { this(width, height, true); }

        Probe(int width, int height, boolean zoomable) {
            super(Component.literal("zoom"), ID, width, height);
            if (zoomable) allowZoom();
            this.width = W;
            this.height = H;
            init();
            SessionTesting.step(session());
        }

        @Override protected String buildInitialHtml() { return PAGE; }

        /** 次のフレーム。 */
        Probe frame() {
            updateViewportTransform();
            SessionTesting.step(session());
            return this;
        }

        /** 窓の {@code y} の高さで、{@code modifiers} を押したまま 1 目盛り回す。 */
        void wheel(int modifiers, double y, double notches) {
            SessionTesting.hold(session(), modifiers);
            mouseScrolled(W / 2.0, y, 0, notches);
            SessionTesting.hold(session(), 0);
            frame();
        }

        void key(int key, int modifiers) {
            keyPressed(key, 0, modifiers);
            frame();
        }

        double scale() { return support().scale(); }

        int width() { return session().width(); }
    }

    @TempDir Path folder;

    @BeforeEach
    void remember() { PageScripting.use(new PageScripting(null, new PageStorage(folder))); }

    @AfterEach
    void close() {
        PageZoom.keep(Probe.class.getName(), PageZoom.NONE);
        ClientWebManager.clearSession(ID);
    }

    @AfterEach
    void forget() {
        PageScripting.use(null);
    }

    private static SessionContext session() { return ClientWebManager.getSession(ID); }

    private static double scrolled(Probe screen) {
        for (int i = 0; i < 30; i++) screen.frame(); // 1 目盛りは減速して動く
        return SessionTesting.read(session(), () -> session().dom().getElementById("list").getScrollTop());
    }

    @Test
    void aPageThatFillsTheWindowIsLaidOutAgainLikeInABrowser() {
        Probe screen = new Probe(0, 0);
        assertEquals(W, session().width());
        screen.wheel(KeyMods.CONTROL, 50, 1);
        assertEquals(110, PageZoom.of(Probe.class.getName(), 100));
        screen.wheel(KeyMods.CONTROL, 50, 1);
        assertEquals(125, PageZoom.of(Probe.class.getName(), 100));
        assertEquals(W * 100 / 125, session().width(), "窓に入る CSS px が減る");
        assertEquals(1.25, screen.scale(), 1e-6);
        assertEquals(0, scrolled(screen), "拡大・縮小のホイールでは、スクロールしない");
        for (int i = 0; i < 4; i++) screen.wheel(KeyMods.CONTROL, 50, -1);
        assertEquals(80, PageZoom.of(Probe.class.getName(), 100));
        assertEquals(W * 100 / 80, session().width());

        screen.key(GLFW.GLFW_KEY_0, GLFW.GLFW_MOD_CONTROL);
        assertEquals(100, PageZoom.of(Probe.class.getName(), 100), "Ctrl+0 で元へ");
        assertEquals(W, session().width());

        screen.wheel(0, 50, -1);
        assertTrue(scrolled(screen) > 0, "Ctrl を押していないホイールは、スクロールする");
        assertEquals(W, session().width());
    }

    /** 何目盛り続けても、ホイールの速さの設定を変えても、1 目盛りは 1 段。 */
    @Test
    void oneNotchIsOneStepAtAnySpeed() {
        int speed = EnderFrameBuiltInConfig.CURRENT.scrollSensitivity;
        try {
            for (int now : new int[] {10, 30, 45, 100}) {
                EnderFrameBuiltInConfig.CURRENT.scrollSensitivity = now;
                Probe screen = new Probe(0, 0);
                for (int step : new int[] {110, 125, 150, 175, 200, 250, 300, 300}) {
                    screen.wheel(KeyMods.CONTROL, 50, 1);
                    assertEquals(step, PageZoom.of(Probe.class.getName(), 100), "速さ " + now);
                }
                for (int i = 0; i < 4; i++) screen.wheel(KeyMods.CONTROL, 50, -0.25);
                assertEquals(250, PageZoom.of(Probe.class.getName(), 100), "細かく送るタッチパッドは、1 目盛り分たまったら 1 段");
                close();
            }
        } finally {
            EnderFrameBuiltInConfig.CURRENT.scrollSensitivity = speed;
        }
    }

    /** 作り手が許していないページは、プレイヤーが大きさを変えられない。ホイールとキーは、ページのもの。 */
    @Test
    void aPageKeepsItsSizeUnlessItsAuthorAllowsTheZoom() {
        Probe screen = new Probe(0, 0, false);
        screen.wheel(KeyMods.CONTROL, 50, 1);
        assertEquals(W, screen.width());
        screen.wheel(KeyMods.CONTROL, 50, -1);
        assertTrue(scrolled(screen) > 0, "ふつうのホイールとして届く");
        PageZoom.keep(Probe.class.getName(), 125);
        assertEquals(W, screen.frame().width(), "前に許していたときの大きさも使わない");
        screen.key(GLFW.GLFW_KEY_0, GLFW.GLFW_MOD_CONTROL);
        assertEquals(125, PageZoom.of(Probe.class.getName(), 100), "キーも取らない");

        UiScreen shared = new UiScreen(ID, 0, 0, PAGE, false);
        shared.support().fit(W, H);
        SessionTesting.hold(session(), KeyMods.CONTROL);
        session().input().wheel(50, 50, 0, 1);
        SessionTesting.hold(session(), 0);
        shared.support().fit(W, H);
        SessionTesting.step(session());
        assertEquals(W, session().width(), "共通の画面に出したページ");
    }

    /** 設定で切ると、ホイールとキーはページのもので、覚えた大きさも使わない。入れ直すと、覚えた大きさに戻る。 */
    @Test
    void thePlayerCanTurnItOff() {
        Probe screen = new Probe(0, 0);
        screen.wheel(KeyMods.CONTROL, 50, 1);
        assertEquals(910, session().width());
        EnderFrameBuiltInConfig.CURRENT.pageZoom = false;
        try {
            assertEquals(W, screen.frame().width(), "開いている画面も、すぐ元の大きさ");
            screen.wheel(KeyMods.CONTROL, 50, -1);
            assertTrue(scrolled(screen) > 0, "ふつうのホイールとして届く");
            screen.key(GLFW.GLFW_KEY_0, GLFW.GLFW_MOD_CONTROL);
            assertEquals(W, session().width());
        } finally {
            EnderFrameBuiltInConfig.CURRENT.pageZoom = true;
        }
        assertEquals(910, screen.frame().width(), "覚えた大きさは消さない");
    }

    /** この MOD の共通の画面に出した、ファイルの無いページは、開いている間だけ覚える（どのページか分からない）。 */
    @Test
    void aPageWithoutANameForgetsItsZoom() {
        for (int i = 0; i < 2; i++) {
            UiScreen screen = new UiScreen(ID, 0, 0, PAGE, true);
            screen.support().load(false);
            screen.support().fit(W, H);
            SessionTesting.step(session());
            assertEquals(W, session().width(), "新しく開いた画面");
            SessionTesting.hold(session(), KeyMods.CONTROL);
            session().input().wheel(50, 50, 0, 1);
            SessionTesting.hold(session(), 0);
            screen.support().fit(W, H);
            SessionTesting.step(session());
            assertEquals(910, session().width());
            ClientWebManager.clearSession(ID);
        }
    }

    @Test
    void aPageOfAFixedSizeGetsSmallerOnly() {
        Probe screen = new Probe(400, 200);
        double full = screen.scale();
        screen.wheel(KeyMods.CONTROL, 100, 1);
        assertEquals(full, screen.scale(), 1e-6, "窓に合わせて、もう広げてある");
        screen.wheel(KeyMods.CONTROL, 100, -1);
        assertEquals(full * 0.9, screen.scale(), 1e-6);
        assertEquals(400, session().width(), "ページの中の大きさは変わらない");
        assertEquals(W / 2.0, screen.support().offsetX() + 200 * screen.scale(), 1, "真ん中に置く");
    }

    /** ページが使うホイールとキーは、ページのもの。 */
    @Test
    void thePageComesFirst() {
        Probe screen = new Probe(0, 0);
        screen.wheel(KeyMods.CONTROL, 250, 1);
        assertEquals(W, session().width(), "onwheel のある所");

        int[] seen = new int[2];
        SessionTesting.read(session(), () -> {
            session().dom().getDefaultView().addEventListener("wheel", e -> { seen[0]++; e.preventDefault(); });
            session().dom().getDefaultView().addEventListener("keydown", e -> { seen[1]++; e.preventDefault(); });
            return null;
        });
        screen.wheel(KeyMods.CONTROL, 50, 1);
        assertEquals(1, seen[0]);
        assertEquals(W, session().width(), "ページが preventDefault したホイール");
        PageZoom.keep(Probe.class.getName(), 125);
        screen.key(GLFW.GLFW_KEY_0, GLFW.GLFW_MOD_CONTROL);
        assertEquals(1, seen[1]);
        assertEquals(125, PageZoom.of(Probe.class.getName(), 100), "ページが preventDefault したキー");
    }

    @Test
    void theNextScreenOpensWithTheSameZoom() {
        new Probe(0, 0).wheel(KeyMods.CONTROL, 50, 1);
        ClientWebManager.clearSession(ID);
        new Probe(0, 0).frame();
        assertEquals(910, session().width(), "1000 ÷ 1.1 の切り上げ");
    }
}
