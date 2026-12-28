package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.client.PageSize;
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
        Fit fit = fit(screenW, screenH, currentVirtualW, currentVirtualH, fullscreenResponsive, marginRatio);
        int targetW = fit.width(), targetH = fit.height();
        float scale = fit.scale();
        if (session != null) {
            float dpr = fit.dpr();
            boolean resize = fullscreenResponsive && (currentVirtualW != targetW || currentVirtualH != targetH);
            int w = targetW, h = targetH;
            // 1 CSS px が実際に何ピクセルで描かれるか（@media (resolution) の値）と大きさを、変わったときだけビューへ渡す（M6f-7C。
            // ビューの resize は描画の側で、同じ値なら何もしない）
            if (resize) session.requestResize(w, h, dpr);
            else session.resize(session.width(), session.height(), dpr);
        }

        this.virtualWidth = targetW;
        this.virtualHeight = targetH;
        this.guiScaleFactor = scale;
        this.offsetX = Math.round((screenW - targetW * this.guiScaleFactor) / 2.0f);
        this.offsetY = Math.round((screenH - targetH * this.guiScaleFactor) / 2.0f);
    }

    /** 窓に置いた頁の大きさ（CSS px）と、GUI の単位への倍率。 */
    private record Fit(int width, int height, float scale) {
        float dpr() { return (float) (scale * guiScale()); }
    }

    private static Fit fit(int screenW, int screenH, int virtualW, int virtualH, boolean fullscreenResponsive, float marginRatio) {
        int targetW = virtualW;
        int targetH = virtualH;
        if (fullscreenResponsive) {
            // ブラウザと同じく、ビューポート（CSS px）= 実ピクセル ÷ デバイスピクセル比（OS の拡大率 × ズーム）。
            // 以前は 854×480 を下限にした固定の大きさを画面いっぱいに引き伸ばしていた
            double guiScale = guiScale();
            float ratio = devicePixelRatio(osContentScale(), EnderFrameBuiltInConfig.CURRENT.uiZoomPercent);
            targetW = cssLength((int) Math.round(screenW * marginRatio * guiScale), ratio);
            targetH = cssLength((int) Math.round(screenH * marginRatio * guiScale), ratio);
        }
        float scaleX = (screenW * marginRatio) / Math.max(1, targetW);
        float scaleY = (screenH * marginRatio) / Math.max(1, targetH);
        return new Fit(targetW, targetH, Math.min(scaleX, scaleY));
    }

    /** 今の窓に置くと {@link #update} が決める大きさ（ビューを作る前に聞く。窓が無ければ、渡した大きさのまま）。 */
    static PageSize sizeInWindow(int virtualW, int virtualH, boolean fullscreenResponsive, float marginRatio) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return PageSize.of(virtualW, virtualH, 1f);
        Fit fit = fit(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), virtualW, virtualH, fullscreenResponsive, marginRatio);
        return PageSize.of(fit.width(), fit.height(), fit.dpr());
    }

    /** デバイスピクセル比の下限（0 や負の値〈取得の失敗〉から守る）。 */
    static final float MIN_DEVICE_PIXEL_RATIO = 0.25f;

    /**
     * OS の拡大率とズーム（%）からデバイスピクセル比を求める（M6f-7G-1 でエンジンの内部の {@code LayoutMetrics.DeviceViewport} から MOD へ
     * 移した。ビューへは {@code View#resize(w, h, dpr)} で渡す）。
     */
    static float devicePixelRatio(float osContentScale, int zoomPercent) {
        float os = Float.isFinite(osContentScale) && osContentScale > 0 ? osContentScale : 1.0f;
        return Math.max(MIN_DEVICE_PIXEL_RATIO, os * Math.max(1, zoomPercent) / 100f);
    }

    /** 実ピクセルの長さ {@code devicePixels} を比 {@code ratio} で割った CSS px（1 以上）。 */
    static int cssLength(int devicePixels, float ratio) {
        float dpr = Float.isFinite(ratio) ? Math.max(MIN_DEVICE_PIXEL_RATIO, ratio) : 1.0f;
        return Math.max(1, Math.round(devicePixels / dpr));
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
