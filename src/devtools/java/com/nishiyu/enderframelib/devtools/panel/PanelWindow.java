package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.gui.PageParts;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.client.gui.WebViewport;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.SurfaceHitResolver;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.server.PageWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/** パネルが使う、ゲームの窓と画面（試験は替える）。Minecraft のスレッドだけ。 */
class PanelWindow {
    /** 世界の頁を指せる距離（ブロック）。 */
    private static final double REACH = 64;

    /** DevTools のキーと印を出してよいか。 */
    boolean allowed() { return DevTools.active(); }

    @Nullable Screen screen() { return Minecraft.getInstance().screen; }

    /** 今の画面に頁があるか（頁の画面か、頁の部品を置いた画面）。 */
    boolean hasPage() {
        Screen screen = screen();
        return screen instanceof EnderScreen || !PageParts.on(screen).isEmpty();
    }

    int width() { return Minecraft.getInstance().getWindow().getGuiScaledWidth(); }

    int height() { return Minecraft.getInstance().getWindow().getGuiScaledHeight(); }

    double guiScale() { return Minecraft.getInstance().getWindow().getGuiScale(); }

    float density() { return WebViewport.windowDensity(); }

    double mouseX() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.xpos() * width() / Math.max(1, mc.getWindow().getScreenWidth());
    }

    double mouseY() {
        Minecraft mc = Minecraft.getInstance();
        return mc.mouseHandler.ypos() * height() / Math.max(1, mc.getWindow().getScreenHeight());
    }

    /** 画面の無い所で、パネルだけの画面を開く。 */
    void openAlone(Runnable closed) { Minecraft.getInstance().setScreen(new PanelScreen(closed)); }

    void closeAlone() { if (screen() instanceof PanelScreen alone) alone.onClose(); }

    /** カーソルの下の、世界に貼った頁の要素。 */
    @Nullable PageMarks.Spot inWorld(double x, double y) {
        SurfaceHit hit = SurfaceHitResolver.underCursor(Minecraft.getInstance(), x, y, REACH);
        SessionContext session = hit == null ? null : ClientWebManager.getSession(hit.sessionId());
        if (session == null) return null;
        return session.input().hitAt(hit.pixelX(), hit.pixelY()).map(at -> new PageMarks.Spot(session, at.element())).orElse(null);
    }

    // ------------------------------------------------------------------ 頁への操作

    /** ここから閉じられる頁か: 今の画面か、HUD。世界に貼った頁は、置いた側が閉じる。 */
    boolean closes(SessionContext page) { return isScreen(page) || isHud(page); }

    boolean isScreen(SessionContext page) { return screen() instanceof EnderScreen shown && shown.getWebSessionId().equals(page.sessionId()); }

    boolean isHud(SessionContext page) { return HudList.shown().contains(page.sessionId()); }

    void close(SessionContext page) {
        if (isScreen(page)) screen().onClose();
        else if (isHud(page)) HudList.clear(page);
    }

    /** 頁を初めから読み直す。全ては読み直せないなら、使う人に言うことの鍵。 */
    @Nullable String reload(SessionContext page) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        boolean fromServer = page.kind() == SessionKind.SERVER;
        if (fromServer && server != null) PageWatch.readAll(server);
        PageRefresh.again(page, screen());
        if (fromServer) return server == null ? "enderframelib_devtools.panel.reload.far" : null;
        return page.kind() == SessionKind.LOCAL && !isScreen(page) ? "enderframelib_devtools.panel.reload.made" : null;
    }

    void copy(String text) { Minecraft.getInstance().keyboardHandler.setClipboard(text); }
}
