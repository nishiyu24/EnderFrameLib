package com.nishiyu.enderframelib.devtools.panel;

import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.gui.WebViewport;
import com.nishiyu.enderframelib.client.renderer.HostGraphics;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.SurfaceHitResolver;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.loader.client.FrameParts;
import com.nishiyu.enderframelib.devtools.loader.client.ModNames;
import com.nishiyu.enderframelib.devtools.page.KnownPage;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageReload;
import com.nishiyu.enderframelib.devtools.page.PageSources;
import com.nishiyu.enderframelib.devtools.time.FrameSections;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import com.nishiyu.enderframelib.devtools.window.WindowSide;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.server.EnderFrameDataPackManager;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/** パネルが使う、ゲームの窓と画面（試験は替える）。Minecraft のスレッドだけ。 */
class PanelWindow {
    /** ワールドのページを指せる距離（ブロック）。 */
    private static final double REACH = 64;

    /** DevTools のキーと印を出してよいか。 */
    boolean allowed() { return DevTools.active(); }

    @Nullable Screen screen() { return Minecraft.getInstance().screen; }

    /** 窓の全体の幅と高さ（画素）。 */
    int pixels() { return SharedWindow.of(window()).enderframelib$pixels(); }

    int tall() { return window().getHeight(); }

    /** カーソルの座標で、1 画素が GUI の何単位か（横と縦）。 */
    double across() { return (double) window().getGuiScaledWidth() / window().getWidth(); }

    double down() { return (double) window().getGuiScaledHeight() / window().getHeight(); }

    /** 描くときの、GUI の 1 単位の画素。 */
    double guiScale() { return window().getGuiScale(); }

    float density() { return WebViewport.windowDensity(); }

    double mouseX() { return Minecraft.getInstance().mouseHandler.xpos() * window().getGuiScaledWidth() / Math.max(1, window().getScreenWidth()); }

    double mouseY() { return Minecraft.getInstance().mouseHandler.ypos() * window().getGuiScaledHeight() / Math.max(1, window().getScreenHeight()); }

    private static Window window() { return Minecraft.getInstance().getWindow(); }

    /** 窓の右の側を、パネルに分けられるか。ページの絵を窓へ直にコピーするので、OpenGL で描いているときだけ。 */
    boolean divides() { return HostGraphics.openGl(); }

    /** 今、窓の右の側を使っている物（無ければ null）。 */
    @Nullable WindowSide side() { return SharedWindow.of(window()).enderframelib$side(); }

    /** 窓の右の側を {@code side} に分け（null なら窓の全体に戻し）、ゲームを、窓の大きさが変わったときと同じに組み直す。 */
    void divide(@Nullable WindowSide side) {
        Minecraft mc = Minecraft.getInstance();
        SharedWindow.of(window()).enderframelib$side(side);
        mc.resizeDisplay();
    }

    /** 次のフレームを描き始める前に行う。描いている途中でゲームを組み直すと、描く先が無くなる。 */
    void later(Runnable run) {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(run);
    }

    /** 画面の無い所で、パネルだけの画面を開く。 */
    void openAlone() { Minecraft.getInstance().setScreen(new PanelScreen()); }

    void closeAlone() { if (screen() instanceof PanelScreen alone) alone.onClose(); }

    // ------------------------------------------------------------------ ゲームの画面

    private final FrameParts parts = new FrameParts();
    private final ModNames mods = new ModNames();
    /** 前のフレームに描いた HUD の層と、今のフレームの分。 */
    private List<String> layers = List.of();
    private final List<String> drawing = new ArrayList<>();

    /** 見る対象にするゲームの画面（ツールの透明な画面は除く）。 */
    @Nullable Screen gameScreen() { return screen() instanceof PanelScreen ? null : screen(); }

    /** 前のフレームに描いた HUD の層。 */
    List<String> layers() { return layers; }

    /** クラスの MOD の ID（分からなければ空）。 */
    String modOf(Class<?> type) { return mods.of(type); }

    /** HUD の層と画面を描く時を聞く。{@code to} は、処理の始まりと終わりを受ける。 */
    void watch(FrameSections to) {
        parts.listen(new FrameParts.Listener() {
            @Override public void starts(String name) { to.push(name); }

            @Override public void ends() { to.pop(); }

            @Override public void layer(String name) { drawing.add(name); }
        });
    }

    void unwatch() {
        parts.stop();
        layers = List.of();
        drawing.clear();
    }

    /** フレームの始まり: 前のフレームで描いた層が揃った。 */
    void frameStarts() {
        if (!drawing.equals(layers)) layers = List.copyOf(drawing);
        drawing.clear();
    }

    /** 画面の部品を初めから作り直す。 */
    void rebuild() {
        Minecraft mc = Minecraft.getInstance();
        Screen screen = gameScreen();
        if (screen != null) screen.resize(mc, screen.width, screen.height);
    }

    void closeScreen() { if (gameScreen() != null) screen().onClose(); }

    /** カーソルの下の、ワールドに貼ったページの要素。 */
    @Nullable PageMarks.OnPage inWorld(double x, double y) {
        SurfaceHit hit = SurfaceHitResolver.underCursor(Minecraft.getInstance(), x, y, REACH);
        SessionContext session = hit == null ? null : ClientWebManager.getSession(hit.sessionId());
        if (session == null) return null;
        return session.input().hitAt(hit.pixelX(), hit.pixelY()).map(at -> new PageMarks.OnPage(session, at.element())).orElse(null);
    }

    // ------------------------------------------------------------------ ページへの操作

    /** ここから閉じられるページか: 今の画面か、HUD。ワールドに貼ったページは、置いた側が閉じる。 */
    boolean closes(SessionContext page) { return isScreen(page) || isHud(page); }

    boolean isScreen(SessionContext page) { return screen() instanceof EnderScreen shown && shown.getWebSessionId().equals(page.sessionId()); }

    boolean isHud(SessionContext page) { return HudList.shown().contains(page.sessionId()); }

    void close(SessionContext page) {
        if (isScreen(page)) screen().onClose();
        else if (isHud(page)) HudList.clear(page);
    }

    /** ページを初めから読み直す。全ては読み直せないなら、使う人に言うことの鍵。 */
    @Nullable String reload(SessionContext page) {
        return switch (PageReload.again(page)) {
            case WHOLE -> null;
            case FAR -> "enderframelib_devtools.panel.reload.far";
            case MADE -> "enderframelib_devtools.panel.reload.made";
        };
    }

    /** 入っている全てのページ。別の PC のサーバーのページは、名前が分からないので入らない。 */
    List<KnownPage> knownPages() {
        Minecraft mc = Minecraft.getInstance();
        return KnownPage.all(mc.getResourceManager(), McResourceText.folder(), mc.hasSingleplayerServer() ? EnderFrameDataPackManager.getAvailableShortIds() : List.of());
    }

    /** ページのファイルの、書いてよい場所（{@link PageSources}）。 */
    Map<String, @Nullable Path> sources(OpenPage page) { return PageSources.now(page); }

    /** ページを試しに開く。 */
    TrialPage tryPage(KnownPage page, TrialPage.Way way, Consumer<OwnPage.Action> acted) { return TrialPage.open(page, way, acted); }

    void copy(String text) { Minecraft.getInstance().keyboardHandler.setClipboard(text); }
}
