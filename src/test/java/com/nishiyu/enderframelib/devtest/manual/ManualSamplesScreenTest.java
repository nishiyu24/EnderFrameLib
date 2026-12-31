package com.nishiyu.enderframelib.devtest.manual;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import net.minecraft.client.renderer.Rect2i;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 人の手で回す 7H-7 のサンプル（devTest の {@link CanvasCheckScreen}・{@link DropCheckScreen}。M6f-7H-7）を頭の無いまま開き、画面の押下と
 * ドラッグからサンプルの動きまでが通ることを確かめる（ゲームの中で人が見る前に、サンプルそのものが壊れていないことを固める）。
 */
class ManualSamplesScreenTest {
    private static final String CANVAS = "devtest_canvas_test";
    private static final String DROP = "devtest_drop_test";
    /** GUI の座標の画面の大きさ（ページ 520×290 を 1 以外の倍率で描く）。 */
    private static final int SCREEN_W = 533, SCREEN_H = 300;

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(CANVAS);
        ClientWebManager.clearSession(DROP);
    }

    private static final class CanvasProbe extends CanvasCheckScreen {
        CanvasProbe() {
            super(CANVAS);
        }

        void open() {
            this.width = SCREEN_W;
            this.height = SCREEN_H;
            init();
        }
    }

    private static final class DropProbe extends DropCheckScreen {
        DropProbe() {
            super(DROP);
        }

        void open() {
            this.width = SCREEN_W;
            this.height = SCREEN_H;
            init();
        }
    }

    private static SessionContext session(String id) {
        SessionContext s = ClientWebManager.getSession(id);
        assertNotNull(s, "サンプルのページのセッションが無い");
        SessionTesting.step(s);
        return s;
    }

    /** ページの {@code selector} の中心の、画面（GUI の座標）の点。 */
    private static double[] center(com.nishiyu.enderframelib.api.client.AbstractEnderScreen screen, SessionContext s, String selector) {
        DOMRect r = SessionTesting.read(s, () -> {
            Element el = s.dom().querySelector(selector);
            assertNotNull(el, "ページに " + selector + " が無い");
            return el.getBoundingClientRect();
        });
        Rect2i sr = screen.toScreenRect((int) Math.round(r.getX()), (int) Math.round(r.getY()),
                (int) Math.round(r.getWidth()), (int) Math.round(r.getHeight()));
        return new double[]{sr.getX() + sr.getWidth() / 2.0, sr.getY() + sr.getHeight() / 2.0};
    }

    private static void click(com.nishiyu.enderframelib.api.client.AbstractEnderScreen screen, SessionContext s, double[] p) {
        screen.mouseMoved(p[0], p[1]);
        SessionTesting.step(s);
        screen.mouseClicked(p[0], p[1], 0);
        SessionTesting.step(s);
        screen.mouseReleased(p[0], p[1], 0);
        SessionTesting.step(s);
        SessionTesting.step(s);
    }

    private static String text(SessionContext s, String selector) {
        return SessionTesting.read(s, () -> s.dom().querySelector(selector).getTextContent());
    }

    /** canvas の中の点 (x, y)（canvas の CSS px）の画素。 */
    private static int canvasPixel(SessionContext s, int x, int y) {
        DOMRect r = SessionTesting.read(s, () -> s.dom().querySelector("#board").getBoundingClientRect());
        SessionFrame f = SessionTesting.step(s);
        assertTrue(s.view().render(f.committed(), s.nowMs(), List.of()));
        int[] px = s.view().pixels();
        int w = CanvasCheckScreen.WIDTH, h = CanvasCheckScreen.HEIGHT;
        double scale = Math.sqrt(px.length / (double) (w * h));
        int vx = (int) Math.round((r.getX() + 2 + x) * scale), vy = (int) Math.round((r.getY() + 2 + y) * scale); // 枠線 2px の内側
        return px[vy * (int) Math.round(w * scale) + vx];
    }

    @Test
    void canvasSampleDrawsWithTheHelpersAndASwappedDocumentStartsBlank() {
        CanvasProbe screen = new CanvasProbe();
        screen.open();
        SessionContext s = session(CANVAS);
        assertEquals(0xFFFFFFFF, canvasPixel(s, 80, 55), "描く前の canvas は白（背景）");

        click(screen, s, center(screen, s, "#draw"));
        assertEquals("描いた回数: 1", text(s, "#count"), "「描く」の押下が画面の動作に届かない");
        assertEquals(0xFF4A90D9, canvasPixel(s, 80, 55), "補助関数の角丸の矩形が canvas に出ない");

        click(screen, s, center(screen, s, "#swap"));
        assertNull(SessionTesting.read(s, () -> s.dom().querySelector("#board")), "替えた文書に canvas が残る");
        click(screen, s, center(screen, s, "#back"));
        assertNotNull(SessionTesting.read(s, () -> s.dom().querySelector("#board")), "戻した文書に canvas が無い");
        assertEquals(0xFFFFFFFF, canvasPixel(s, 80, 55), "文書を替えて戻した canvas に前の絵が残る");

        click(screen, s, center(screen, s, "#draw"));
        assertEquals("描いた回数: 2", text(s, "#count"), "文書を替えて戻した後の 1 回の押下で動作が重なって走る");
    }

    @Test
    void dropSampleReportsTheDraggedCardTheBoxAndItsAction() {
        DropProbe screen = new DropProbe();
        screen.open();
        SessionContext s = session(DROP);
        double[] from = center(screen, s, "#card-red");
        double[] to = center(screen, s, "#trash");
        screen.mouseMoved(from[0], from[1]);
        SessionTesting.step(s);
        screen.mouseClicked(from[0], from[1], 0);
        SessionTesting.step(s);
        for (int i = 1; i <= 8; i++) {
            double x = from[0] + (to[0] - from[0]) * i / 8, y = from[1] + (to[1] - from[1]) * i / 8;
            screen.mouseMoved(x, y);
            screen.mouseDragged(x, y, 0, (to[0] - from[0]) / 8, (to[1] - from[1]) / 8);
            SessionTesting.step(s);
        }
        screen.mouseReleased(to[0], to[1], 0);
        SessionTesting.step(s);
        SessionTesting.step(s);
        assertEquals("最後に落とした: card-red → trash（trash）", text(s, "#last"), "カードを箱へ落としても onWebDrop がページへコピーしない");
        assertEquals("落とした回数: 1", text(s, "#count"));
    }
}
