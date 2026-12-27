package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.Canvas2DContext;
import io.github.bulixengine.web.CanvasGradient;
import io.github.bulixengine.web.HTMLCanvasElement;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 画面の {@code <canvas>} へ描く MOD の口（M6f-7G-2）: 補助関数は公開の標準の 2D の文脈（{@code HTMLCanvasElement#getContext}）の上に載り、
 * 描いた画素はセッションのビューのフレームに出る。中身は要素のもので、文書を替えれば消える。要素の無い間の描画は捨てる。
 * 以前は MOD がエンジンの内部の {@code CanvasSurface} を継いで画素を持ち、描画の橋が内部の画像の口へ渡していた。
 */
class Canvas2DContextTest {

    private static final int W = 100, H = 100;
    private static final int WHITE = 0xFFFFFFFF;

    private static void withCanvas(String attrs, Consumer<SessionContext> body) {
        String id = "canvas2dSession";
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        try {
            session.loadLocalHtml("<html><body style='margin:0;background:#fff'><canvas id='c' " + attrs
                    + " style='display:block'></canvas></body></html>", W, H);
            body.accept(session);
        } finally {
            ClientWebManager.clearSession(id);
        }
    }

    private static int[] pixels(SessionContext session) {
        SessionFrame f = SessionTesting.step(session);
        assertTrue(session.view().render(f.committed(), session.nowMs(), List.of()));
        return session.view().pixels();
    }

    private static int px(int[] pixels, int x, int y) {
        return pixels[y * W + x];
    }

    @Test
    void helpersDrawIntoTheStandardCanvasOfTheView() {
        withCanvas("width='100' height='100'", s -> {
            Canvas2DContext c = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("c_canvas"); // 末尾の _canvas は除く
            c.fillRect(10, 10, 20, 20, 0xFFFF0000)
                    .fillRoundedRect(50, 10, 30, 30, 15, 0xFF00FF00)
                    .drawLine(0, 60, 100, 60, 4, 0xFF0000FF)
                    .drawCircle(50, 80, 10, 0, 0xFFFFFF00)
                    .drawCircle(20, 80, 10, 2, 0xFF00FFFF);
            int[] p = pixels(s);
            assertEquals(0xFFFF0000, px(p, 15, 15));
            assertEquals(WHITE, px(p, 35, 35), "描いていない所は透明（背景）");
            assertEquals(0xFF00FF00, px(p, 65, 25));
            assertEquals(WHITE, px(p, 50, 10), "角は丸い");
            assertEquals(0xFF0000FF, px(p, 50, 60));
            assertEquals(0xFFFFFF00, px(p, 50, 80), "塗りつぶした円");
            assertEquals(WHITE, px(p, 20, 80), "輪の中は抜ける");
            assertEquals(0xFF00FFFF, px(p, 20, 71));
        });
    }

    @Test
    void arrowSparklineBezierAndClear() {
        withCanvas("width='100' height='100'", s -> {
            Canvas2DContext c = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("c");
            c.drawArrow(5, 30, 90, 30, 3, 10, 0xFF000000);
            int[] p = pixels(s);
            assertEquals(0xFF000000, px(p, 40, 30));
            assertNotEquals(WHITE, px(p, 84, 25), "矢じりの羽");
            c.clear();
            assertEquals(WHITE, px(pixels(s), 40, 30), "clear は透明に戻す");

            c.drawSparkline(new float[]{0f, 1f, 0f, 1f}, 0, 0, 90, 50, 2, 0xFFFF0000, 0x400000FF);
            c.drawNodeLink(5, 55, 95, 95, 3, 0xFF00AA00);
            p = pixels(s);
            assertNotEquals(WHITE, px(p, 15, 45), "スパークラインの塗り（下側）");
            assertEquals(0xFF00AA00, px(p, 50, 75), "S 字の中点");
        });
    }

    @Test
    void theStandardContextIsReachableAndTextUsesTheViewFonts() {
        withCanvas("width='100' height='100'", s -> {
            Canvas2DContext c = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("c");
            assertNotNull(c.context2d(), "論理の側から標準の文脈");
            c.draw(g -> {
                CanvasGradient grad = g.createLinearGradient(0, 0, 100, 0);
                grad.addColorStop(0, "black");
                grad.addColorStop(1, "white");
                g.setFillStyle(grad);
                g.fillRect(0, 0, 100, 20);
            });
            c.drawText("Hi", 0, 40, 0xFF000000, 2f);
            int[] p = pixels(s);
            assertTrue((px(p, 2, 5) & 0xFF) < (px(p, 97, 5) & 0xFF), "グラデーション");
            boolean inked = false;
            for (int y = 40; y < 60 && !inked; y++) for (int x = 0; x < 20; x++) if (px(p, x, y) != WHITE) inked = true;
            assertTrue(inked, "補助の文字はビューの書体で描く");
            assertTrue(c.context2d().measureText("Hi").getWidth() > 0);
        });
    }

    @Test
    void resizeFollowsTheAttributesAndTheContentBelongsToTheDocument() {
        withCanvas("", s -> {
            Canvas2DContext c = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("c");
            HTMLCanvasElement el = (HTMLCanvasElement) s.element("c");
            assertEquals(300, el.getWidth(), "既定の大きさ");
            assertEquals(150, el.getHeight());
            c.resize(64, 32).fillRect(0, 0, 64, 32, 0xFFFF0000);
            assertEquals(64, el.getWidth());
            assertEquals(32, el.getHeight());
            assertEquals(0xFFFF0000, px(pixels(s), 10, 10));
            c.resize(64, 32);
            assertEquals(WHITE, px(pixels(s), 10, 10), "大きさの属性を書けば中身は消える");

            c.fillRect(0, 0, 64, 32, 0xFFFF0000);
            s.loadLocalHtml("<html><body style='margin:0;background:#fff'><canvas id='c' style='display:block'></canvas></body></html>", W, H);
            assertEquals(WHITE, px(pixels(s), 10, 10), "文書を替えれば新しい canvas（透明）");
            assertNotEquals(el, s.element("c"));
        });
    }

    @Test
    void drawingWithoutTheElementOrWithInvalidArgumentsIsDropped() {
        withCanvas("width='20' height='20'", s -> {
            Canvas2DContext missing = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("nope");
            assertNull(missing.context2d());
            missing.fillRect(0, 0, 5, 5, 0xFF000000).resize(5, 5).clear(); // 要素が無ければ何もしない
            Canvas2DContext c = new AbstractEnderScreen(Component.literal("t"), s.sessionId()).getCanvas("c");
            c.fillRect(Float.NaN, 0, 5, 5, 0xFF000000)
                    .fillRect(0, 0, -5, 5, 0xFF000000)
                    .drawLine(0, 0, Float.POSITIVE_INFINITY, 5, 2, 0xFF000000)
                    .drawText(null, 0, 0, 0xFF000000, 1)
                    .drawText("x", 0, 0, 0xFF000000, 0)
                    .drawCircle(5, 5, 0, 0, 0xFF000000)
                    .drawSparkline(new float[]{1f}, 0, 0, 10, 10, 1, 0xFF000000, 0);
            int[] p = pixels(s);
            for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) assertEquals(WHITE, px(p, x, y), "何も描かない");
        });
    }
}
