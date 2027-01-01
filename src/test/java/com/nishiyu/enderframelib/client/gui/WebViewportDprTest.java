package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M6a-6: MOD の画面も、画面の画素と CSS px の比（{@link WebViewport#update}）を DPR としてビューへ渡し、{@code @media (resolution)} と
 * 画像の候補（{@code srcset}）が実際の DPR に従う（core の {@code DevicePixelRatioTest} と同じページ・同じ期待色）。
 */
class WebViewportDprTest {
    private static final int RED = 0xFF0000, GREEN = 0x00FF00, BLUE = 0x0000FF;

    private static String png(int argb) throws Exception {
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) img.setRGB(x, y, argb);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private static String page() throws Exception {
        return "<html><head><style>body{margin:0;background:#f00}@media (min-resolution: 1.5dppx){body{background:#0f0}}</style></head><body>"
                + "<img srcset='" + png(0xFFFF0000) + " 1x, " + png(0xFF0000FF) + " 2x' style='display:block;width:10px;height:10px'>"
                + "</body></html>";
    }

    @Test
    void theScreenScaleReachesTheViewAsItsDevicePixelRatio() throws Exception {
        for (int dpr : new int[] {1, 2}) {
            SessionContext session = new SessionContext("webviewport_dpr_" + dpr);
            try {
                session.loadLocalHtml(page(), 60, 40);
                new WebViewport(60, 40).update(60 * dpr, 40 * dpr, 60, 40, false, 1f, 100, session); // 画面の画素は CSS px の dpr 倍
                assertEquals(dpr, session.devicePixelRatio(), 1e-6f, "画面の倍率がビューへ届く");
                var committed = com.nishiyu.enderframelib.client.SessionTesting.step(session).committed();
                assertTrue(session.view().render(committed, 0L, java.util.List.of()), "描いた");
                int w = session.view().pixelWidth();
                assertEquals(60 * dpr, w);
                int[] px = session.view().pixels();
                assertEquals(dpr == 2 ? GREEN : RED, px[30 * dpr * w + 40 * dpr] & 0xFFFFFF, "DPR " + dpr + " の @media (resolution)");
                assertEquals(dpr == 2 ? BLUE : RED, px[5 * dpr * w + 5 * dpr] & 0xFFFFFF, "DPR " + dpr + " の srcset の候補");
            } finally {
                session.view().close();
            }
        }
    }

    /**
     * ビューポート（CSS px）= 実ピクセル ÷ デバイスピクセル比（ブラウザの innerWidth と同じ。M6f-7G-1 でエンジンの内部の
     * {@code LayoutMetrics.DeviceViewport} と {@code DeviceViewportTest} から MOD へ移した）。以前は 16:9 の画面なら常に 854×480 で、
     * それを画面いっぱいに引き伸ばしていた。
     */
    @Test
    void theCssViewportIsTheDevicePixelsDividedByTheRatio() {
        assertEquals(1920, WebViewport.cssLength(1920, WebViewport.devicePixelRatio(1.0f, 100)), "Full HD・OS の拡大率 100%");
        assertEquals(2560, WebViewport.cssLength(3840, WebViewport.devicePixelRatio(1.5f, 100)), "4K・150%");
        assertEquals(1440, WebViewport.cssLength(2160, WebViewport.devicePixelRatio(1.5f, 100)));
        float zoomed = WebViewport.devicePixelRatio(1.25f, 200);
        assertEquals(2.5f, zoomed, 1e-6, "ズームはブラウザのズームと同じに比へ掛かる");
        assertEquals(1024, WebViewport.cssLength(2560, zoomed));
        assertEquals(2 * WebViewport.cssLength(1280, 1f), WebViewport.cssLength(2560, 1f), "大きな窓ほど多くの CSS px が入る");
        assertEquals(1.0f, WebViewport.devicePixelRatio(Float.NaN, 100), "取れない拡大率は 1");
        assertEquals(1.0f, WebViewport.devicePixelRatio(0f, 100));
        assertEquals(3200, WebViewport.cssLength(800, 0f), "比の下限 0.25");
    }

    /**
     * 窓いっぱいのページは、窓の最後の行と列まで覆う。GUI の大きさは切り上げなので（幅 1280・GUI の倍率 3 なら 427 = 1281 画素）、そこから CSS px を
     * 縦と横で別々に丸めて、小さい方の倍率を両方に使うと、1280×720 の窓・200% でページが 1281×719 になり、最下行にゲームの画面が見えていた（EF14-5）。
     */
    @Test
    void aPageThatFillsTheWindowCoversItsLastRowAndColumn() {
        for (float ratio : new float[] {0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.25f, 2.5f, 3f}) {
            for (int windowW = 854; windowW <= 3840; windowW += 7) {
                for (int windowH = 480; windowH <= 2160; windowH += 11) covers(windowW, windowH, ratio);
            }
            covers(1280, 720, ratio);
            covers(3840, 2160, ratio);
        }
    }

    /** はみ出す分は、右と下に寄せる（左と上が切れない）。 */
    @Test
    void thePartOutsideTheWindowIsOnTheRightAndBottom() {
        int zoom = EnderFrameBuiltInConfig.CURRENT.uiZoomPercent;
        EnderFrameBuiltInConfig.CURRENT.uiZoomPercent = 300;
        try {
            WebViewport viewport = new WebViewport();
            viewport.update(1279, 718, 854, 480, true, 1f, 100, null);
            assertEquals(427, viewport.virtualWidth(), "1279 ÷ 3 の切り上げ");
            assertEquals(240, viewport.virtualHeight());
            assertEquals(3f, viewport.guiScaleFactor());
            assertEquals(0f, viewport.offsetX());
            assertEquals(0f, viewport.offsetY());
        } finally {
            EnderFrameBuiltInConfig.CURRENT.uiZoomPercent = zoom;
        }
    }

    /** 余白を残すページは、窓からはみ出さず、真ん中に置く。 */
    @Test
    void aPageWithMarginsStaysInsideTheWindow() {
        WebViewport.Fit fit = WebViewport.fill(427, 240, 1280, 720, 3, 2f, 0.9f);
        assertEquals(576, fit.width());
        assertEquals(324, fit.height());
        WebViewport viewport = new WebViewport();
        viewport.update(1000, 500, 854, 480, true, 0.9f, 100, null);
        assertEquals(50f, viewport.offsetX());
        assertEquals(25f, viewport.offsetY());
    }

    private static void covers(int windowW, int windowH, float ratio) {
        int gui = 1; // Minecraft が自動で選ぶ GUI の倍率
        while (windowW / (gui + 1) >= 320 && windowH / (gui + 1) >= 240) gui++;
        int screenW = (windowW + gui - 1) / gui, screenH = (windowH + gui - 1) / gui;
        WebViewport.Fit fit = WebViewport.fill(screenW, screenH, windowW, windowH, gui, ratio, 1f);
        String at = windowW + "×" + windowH + "・GUI " + gui + "・比 " + ratio + " → " + fit;
        float drawn = fit.scale() * gui; // 1 CSS px を描く画素の数
        int pageW = Math.round(fit.width() * drawn), pageH = Math.round(fit.height() * drawn);
        assertTrue(pageW >= windowW && pageH >= windowH, "窓を覆う: " + pageW + "×" + pageH + "、" + at);
        assertEquals(ratio, drawn, 1e-6f * ratio, "1 CSS px は、拡大率のとおりの画素: " + at);
        assertTrue(fit.width() * drawn < windowW + ratio && fit.height() * drawn < windowH + ratio, "はみ出すのは 1 CSS px より少ない: " + at);
    }
}
