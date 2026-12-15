package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.core.paint.RenderFrame;
import com.nishiyu.enderframelib.core.paint.software.SoftwareRenderBackend;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * M6a-6: MOD の画面も、画面の画素と CSS px の比（{@link WebViewport#update}）を DPR としてビューへ渡し、{@code @media (resolution)} と
 * 画像の候補（{@code srcset}）が実際の DPR に従う（core の {@code DevicePixelRatioTest} と同じ頁・同じ期待色）。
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
                new WebViewport(60, 40).update(60 * dpr, 40 * dpr, 60, 40, false, 1f, session); // 画面の画素は CSS px の dpr 倍
                assertEquals(dpr, session.view().devicePixelRatio(), 1e-6f, "画面の倍率がビューへ届く");
                session.view().flushInvalidation();
                RenderFrame frame = session.view().renderFrame(null, null, 0L);
                try (SoftwareRenderBackend cpu = new SoftwareRenderBackend(60, 40, dpr)) {
                    cpu.render(cpu.prepare(frame));
                    int w = cpu.pixmap().width();
                    int[] px = cpu.pixmap().pixels();
                    assertEquals(dpr == 2 ? GREEN : RED, px[30 * dpr * w + 40 * dpr] & 0xFFFFFF, "DPR " + dpr + " の @media (resolution)");
                    assertEquals(dpr == 2 ? BLUE : RED, px[5 * dpr * w + 5 * dpr] & 0xFFFFFF, "DPR " + dpr + " の srcset の候補");
                }
            } finally {
                session.view().close();
            }
        }
    }
}
