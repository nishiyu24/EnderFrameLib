package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.core.layout.model.LayoutMetrics;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import org.lwjgl.glfw.GLFW;

public class WebViewport {
    private int virtualWidth = 854;
    private int virtualHeight = 480;
    private float guiScaleFactor = 1.0f;
    private float offsetX = 0.0f;
    private float offsetY = 0.0f;

    public WebViewport() {}

    public WebViewport(int initialVirtualW, int initialVirtualH) {
        this.virtualWidth = initialVirtualW;
        this.virtualHeight = initialVirtualH;
    }

    public void update(int screenW, int screenH, int currentVirtualW, int currentVirtualH,
                       boolean fullscreenResponsive, float marginRatio, SessionContext session) {
        int targetW = currentVirtualW;
        int targetH = currentVirtualH;

        double guiScale = guiScale();
        if (fullscreenResponsive) {
            // ブラウザと同じく、ビューポート（CSS px）= 実ピクセル ÷ デバイスピクセル比（OS の拡大率 × ズーム）。
            // 以前は 854×480 を下限にした固定の大きさを画面いっぱいに引き伸ばしていた
            var viewport = LayoutMetrics.DeviceViewport.of(
                    (int) Math.round(screenW * marginRatio * guiScale), (int) Math.round(screenH * marginRatio * guiScale),
                    LayoutMetrics.DeviceViewport.devicePixelRatio(osContentScale(), EnderFrameBuiltInConfig.uiZoomPercent));
            targetW = viewport.cssWidth();
            targetH = viewport.cssHeight();
        }

        float scaleX = (screenW * marginRatio) / Math.max(1, targetW);
        float scaleY = (screenH * marginRatio) / Math.max(1, targetH);
        float scale = Math.min(scaleX, scaleY);
        if (session != null) {
            float dpr = (float) (scale * guiScale);
            boolean resize = fullscreenResponsive && (currentVirtualW != targetW || currentVirtualH != targetH);
            int w = targetW, h = targetH;
            session.post(() -> { // ビューへ渡すのは論理のスレッド（M3f-9b）
                if (session.view().document() == null) return;
                // 1 CSS px が実際に何ピクセルで描かれるか（@media (resolution) の値）
                session.view().setDevicePixelRatio(dpr);
                // その場で作り直さず予約だけする。ウィンドウをつかんで広げている間は毎フレーム大きさが変わるので、
                // 描画キューが 1 フレーム 1 回にまとめ、重い文書では間引いて反映する
                if (resize) session.requestResize(w, h);
            });
        }

        this.virtualWidth = targetW;
        this.virtualHeight = targetH;
        this.guiScaleFactor = scale;
        this.offsetX = Math.round((screenW - targetW * this.guiScaleFactor) / 2.0f);
        this.offsetY = Math.round((screenH - targetH * this.guiScaleFactor) / 2.0f);
    }

    /**
     * OS の画面の拡大率（Windows の「拡大/縮小」、macOS の Retina など）。ブラウザの devicePixelRatio の元になる値。
     * GLFW はウィンドウのある画面ごとの値を返す。取れないときは 1。
     */
    private static float osContentScale() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return 1.0f;
        try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            java.nio.FloatBuffer x = stack.mallocFloat(1);
            java.nio.FloatBuffer y = stack.mallocFloat(1);
            org.lwjgl.glfw.GLFW.glfwGetWindowContentScale(mc.getWindow().getWindow(), x, y);
            float scale = x.get(0);
            return Float.isFinite(scale) && scale > 0 ? scale : 1.0f;
        } catch (RuntimeException | LinkageError e) {
            return 1.0f;
        }
    }

    private static double guiScale() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScale() : 1.0;
    }

    public int virtualWidth() { return virtualWidth; }
    public int virtualHeight() { return virtualHeight; }
    public float guiScaleFactor() { return guiScaleFactor; }
    public float offsetX() { return offsetX; }
    public float offsetY() { return offsetY; }

    public double toWebX(double mouseX) { return (mouseX - offsetX) / guiScaleFactor; }
    public double toWebY(double mouseY) { return (mouseY - offsetY) / guiScaleFactor; }

    public Rect2i toScreenRect(int webX, int webY, int webW, int webH) {
        return new Rect2i(
                Math.round(this.offsetX + webX * this.guiScaleFactor),
                Math.round(this.offsetY + webY * this.guiScaleFactor),
                Math.round(webW * this.guiScaleFactor),
                Math.round(webH * this.guiScaleFactor)
        );
    }

    public Rect2i getViewportBounds() {
        return new Rect2i(
                Math.round(this.offsetX),
                Math.round(this.offsetY),
                Math.round(this.virtualWidth * this.guiScaleFactor),
                Math.round(this.virtualHeight * this.guiScaleFactor)
        );
    }
}
