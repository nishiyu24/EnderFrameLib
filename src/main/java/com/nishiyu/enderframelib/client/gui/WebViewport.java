package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;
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
                       boolean fullscreenResponsive, float marginRatio, int zoomPercent, SessionContext session) {
        Fit fit = fit(screenW, screenH, currentVirtualW, currentVirtualH, fullscreenResponsive, marginRatio, zoomPercent);
        boolean resize = fullscreenResponsive && (currentVirtualW != fit.width() || currentVirtualH != fit.height());
        use(fit, resize, session);
        // 窓いっぱいのページのはみ出しは、右と下へ寄せる
        this.offsetX = Math.max(0, Math.round((screenW - virtualWidth * this.guiScaleFactor) / 2.0f));
        this.offsetY = Math.max(0, Math.round((screenH - virtualHeight * this.guiScaleFactor) / 2.0f));
    }

    /** 画面の一部に、GUI の 1 単位を 1 CSS px にして置く（EF8-7）。ページの大きさは、置く所と同じ。 */
    void place(int x, int y, int w, int h, @Nullable SessionContext session) {
        use(new Fit(w, h, 1f), w != virtualWidth || h != virtualHeight, session);
        this.offsetX = x;
        this.offsetY = y;
    }

    private void use(Fit fit, boolean resize, @Nullable SessionContext session) {
        if (session != null) {
            // 1 CSS px が実際に何ピクセルで描かれるか（@media (resolution) の値）と大きさを、変わったときだけビューへ渡す（M6f-7C。
            // ビューの resize は描画の側で、同じ値なら何もしない）
            if (resize) session.requestResize(fit.width(), fit.height(), fit.dpr());
            else session.resize(session.width(), session.height(), fit.dpr());
        }
        this.virtualWidth = fit.width();
        this.virtualHeight = fit.height();
        this.guiScaleFactor = fit.scale();
    }

    /** {@link #place} が決める大きさ（ビューを作る前に聞く）。 */
    static PageSize partSize(int w, int h) { return PageSize.of(w, h, new Fit(w, h, 1f).dpr()); }

    /** 窓に置いたページの大きさ（CSS px）と、GUI の単位への倍率。 */
    record Fit(int width, int height, float scale) {
        float dpr() { return (float) (scale * guiScale()); }
    }

    /**
     * @param zoomPercent プレイヤーがこのページに決めた拡大率（{@link com.nishiyu.enderframelib.client.PageZoom}）。窓に合わせるページは、ブラウザと同じく中身を組み直す。
     *                    大きさの決まったページは、全体を縮める（窓に合わせてもう広げてあるので、大きくはしない）
     */
    private static Fit fit(int screenW, int screenH, int virtualW, int virtualH, boolean fullscreenResponsive, float marginRatio, int zoomPercent) {
        if (fullscreenResponsive) {
            float ratio = Math.max(MIN_DEVICE_PIXEL_RATIO, windowDensity() * zoomPercent / 100f);
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return fill(screenW, screenH, screenW, screenH, 1, ratio, marginRatio);
            return fill(screenW, screenH, mc.getWindow().getWidth(), mc.getWindow().getHeight(), guiScale(), ratio, marginRatio);
        }
        float scaleX = (screenW * marginRatio) / Math.max(1, virtualW);
        float scaleY = (screenH * marginRatio) / Math.max(1, virtualH);
        float scale = Math.min(scaleX, scaleY) * Math.min(100, zoomPercent) / 100f;
        return new Fit(virtualW, virtualH, Math.abs(scale - 1) < 1e-4f ? 1f : scale); // 等倍のつもりのページを、丸めの誤差でぼかさない
    }

    /**
     * 画面いっぱいのページ（余白を残すなら {@code marginRatio} 倍）。ブラウザと同じく、CSS px = 実ピクセル ÷ デバイスピクセル比（OS の拡大率 × ズーム）。
     *
     * @param screenW 置く所の幅（GUI の単位）。Minecraft が切り上げた値なので、実ピクセルは窓の幅 {@code windowW} を超えない
     */
    static Fit fill(int screenW, int screenH, int windowW, int windowH, double guiScale, float ratio, float marginRatio) {
        int width = (int) Math.min(Math.round(screenW * guiScale), windowW), height = (int) Math.min(Math.round(screenH * guiScale), windowH);
        return new Fit(cssLength(Math.round(width * marginRatio), ratio), cssLength(Math.round(height * marginRatio), ratio), (float) (ratio / guiScale));
    }

    /** 今の窓に置くと {@link #update} が決める大きさ（ビューを作る前に聞く。窓が無ければ、渡した大きさのまま）。 */
    static PageSize sizeInWindow(int virtualW, int virtualH, boolean fullscreenResponsive, float marginRatio, int zoomPercent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return PageSize.of(virtualW, virtualH, 1f);
        Fit fit = fit(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), virtualW, virtualH, fullscreenResponsive, marginRatio, zoomPercent);
        return PageSize.of(fit.width(), fit.height(), fit.dpr());
    }

    /** 窓いっぱいに出すページの 1 CSS px が、何画素か。 */
    public static float windowDensity() { return devicePixelRatio(osContentScale(), EnderFrameBuiltInConfig.CURRENT.uiZoomPercent); }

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

    /** 実ピクセルの長さ {@code devicePixels} を覆う CSS px（1 以上）。端数は切り上げる。足りないと、窓の端にゲームの画面が見える。 */
    public static int cssLength(int devicePixels, float ratio) {
        float dpr = Float.isFinite(ratio) ? Math.max(MIN_DEVICE_PIXEL_RATIO, ratio) : 1.0f;
        return Math.max(1, (int) Math.ceil(devicePixels / (double) dpr - 1e-3)); // 引く分は、float の比（1.1 など）の誤差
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
