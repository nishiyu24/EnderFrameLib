package com.nishiyu.enderframelib.devtest;

import com.nishiyu.enderframelib.client.SessionKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.FromServer;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * 試験用サイト {@code enderframelib:blocks_test}（{@link BlocksTestSite}。手順は {@code docs/TEST_SPEC_DRAG_DROP.html}）を MOD のクライアントの
 * セッションで動かす: ページの印でサンプルがつながり、ブロックをパレットからコピーする・並べ替える・パレットへ戻して消す・実行するが、画面の入力
 * （{@code SessionInput}）とワールドの面の入力（照準の押下・押したままの移動・離す）の両方で、手元で読んだページとサーバーから届いた木の両方で効く。
 */
public class BlocksTestSiteTest {
    private static final String SCREEN = "blocks_test_screen";
    private static final String WORLD = "blocks_test_world";
    private static final String SERVER = "blocks_test_server";
    private static final int W = 1000, H = 600;

    /** 開発の起動では、クライアントの MOD の準備で足す。 */
    private static final java.util.function.Function<String, io.github.bulixengine.extension.Extension> SITE = BlocksTestSite::extension;

    @org.junit.jupiter.api.BeforeEach
    void addTheSite() {
        com.nishiyu.enderframelib.client.PageExtensions.add(SITE);
    }

    @AfterEach
    void tearDown() {
        com.nishiyu.enderframelib.client.PageExtensions.remove(SITE);
        ClientWebManager.clearSession(SCREEN);
        ClientWebManager.clearSession(WORLD);
        ClientWebManager.clearSession(SERVER);
    }

    /** 開発の起動の MOD が読むページ（devTest の資源。ビルドがエンジンのサンプルからコピーする）。 */
    static String page() throws IOException {
        try (InputStream in = BlocksTestSiteTest.class.getResourceAsStream("/data/enderframelib/enderframe_ui/blocks_test.html")) {
            assertNotNull(in, "blocks_test.html が devTest の資源に無い");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** ドラッグの入力の口（画面か、ワールドの面か）。 */
    private interface Pointer {
        void press(double x, double y);

        void move(double x, double y);

        void release(double x, double y);
    }

    private static Pointer screen(SessionContext s) {
        return new Pointer() {
            public void press(double x, double y) { s.input().press(x, y, 0); }
            public void move(double x, double y) { s.input().move(x, y); }
            public void release(double x, double y) { s.input().release(x, y, 0); }
        };
    }

    private static Pointer world(String id) {
        return new Pointer() {
            public void press(double x, double y) { ClientScreenInteractionManager.handleClick(id, x, y, 0); }
            public void move(double x, double y) { ClientScreenInteractionManager.handleDrag(id, x, y); }
            public void release(double x, double y) { ClientScreenInteractionManager.handleRelease(id, x, y, 0); }
        };
    }

    @Test
    void blocksAreCopiedReorderedDeletedAndRunOnAScreen() throws IOException {
        SessionContext s = ClientWebManager.getOrCreateSession(SCREEN);
        s.loadLocalHtml(page(), W, H);
        SessionTesting.step(s);
        exercise(s, screen(s));
    }

    @Test
    void theSameWorksThroughTheWorldSurfaceInput() throws IOException {
        SessionContext s = ClientWebManager.getOrCreateSession(WORLD);
        s.loadLocalHtml(page(), W, H);
        SessionTesting.step(s);
        exercise(s, world(WORLD));
    }

    @Test
    void theSiteWiresItselfWhenThePageComesFromTheServer() throws IOException {
        FromServer.page(SERVER, page(), W, H); // 制御棒がサイトを映すときと同じ: サーバーがページの本文を送る
        SessionContext s = ClientWebManager.getSession(SERVER);
        SessionTesting.step(s);
        assertEquals(SessionKind.SERVER, s.kind());
        exercise(s, world(SERVER));
    }

    /** コピーする → コピーする（前へ）→ 並べ替え → 消す → 実行。 */
    private static void exercise(SessionContext s, Pointer p) {
        drag(s, p, palette("move", "60"), "#script");
        drag(s, p, palette("right", "90"), "#script");
        assertEquals(List.of("move 60", "right 90"), script(s), "パレットからコピーして並べた");

        drag(s, p, "#script .block:nth-child(2)", "#script .block:nth-child(1)");
        assertEquals(List.of("right 90", "move 60"), script(s), "前へ落とすと並べ替わる");

        drag(s, p, "#script .block:nth-child(1)", "#palette");
        assertEquals(List.of("move 60"), script(s), "パレットへ戻すと消える");

        drag(s, p, palette("pen", "0"), "#script"); // 消した後もコピーできる（dragend の来ない要素の記録を残さない）
        assertEquals(List.of("move 60", "pen 0"), script(s));

        click(s, p, "#run");
        double now = s.nowMs();
        for (int i = 0; i < 20; i++) SessionTesting.step(s, now += 50);
        assertEquals(1, SessionTesting.read(s, () -> s.dom().querySelectorAll("#stage .seg").getLength()), "実行すると線を 1 本引く");
    }

    private static String palette(String op, String arg) {
        return "#palette .block[data-op='" + op + "']" + (arg.isEmpty() ? "" : "[data-arg='" + arg + "']");
    }

    private static List<String> script(SessionContext s) {
        return SessionTesting.read(s, () -> {
            List<String> out = new ArrayList<>();
            NodeList blocks = s.dom().querySelectorAll("#script .block");
            for (int i = 0; i < blocks.getLength(); i++) {
                Element b = (Element) blocks.item(i);
                String arg = b.getAttribute("data-arg");
                out.add(b.getAttribute("data-op") + (arg == null || arg.isEmpty() ? "" : " " + arg));
            }
            return out;
        });
    }

    private static double[] center(SessionContext s, String selector) {
        ElementHandle h = SessionTesting.read(s, () -> {
            Element e = s.dom().querySelector(selector);
            assertNotNull(e, selector);
            return s.view().elements().handle(e);
        });
        DOMRect r = s.frame().committed().bounds(h).orElseThrow(() -> new AssertionError("描かれていない: " + selector));
        return new double[] {r.getX() + r.getWidth() / 2, r.getY() + Math.min(r.getHeight() / 2, 12)};
    }

    private static void drag(SessionContext s, Pointer p, String from, String to) {
        double[] a = center(s, from), b = center(s, to);
        p.move(a[0], a[1]);
        p.press(a[0], a[1]);
        SessionTesting.step(s);
        for (int i = 1; i <= 6; i++) {
            p.move(a[0] + (b[0] - a[0]) * i / 6, a[1] + (b[1] - a[1]) * i / 6);
            SessionTesting.step(s);
        }
        p.release(b[0], b[1]);
        SessionTesting.step(s);
        SessionTesting.step(s);
    }

    private static void click(SessionContext s, Pointer p, String selector) {
        double[] a = center(s, selector);
        p.move(a[0], a[1]);
        p.press(a[0], a[1]);
        p.release(a[0], a[1]);
        SessionTesting.step(s);
    }
}
