package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.BlockScene;
import com.nishiyu.enderframelib.api.client.Canvas2DContext;
import com.nishiyu.enderframelib.api.client.GhostDropTarget;
import com.nishiyu.enderframelib.api.client.ScreenHooks;
import com.nishiyu.enderframelib.api.client.ScreenState;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.PageTool;
import com.nishiyu.enderframelib.client.PageZoom;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SizeWait;
import com.nishiyu.enderframelib.client.WebSceneContext;
import com.nishiyu.enderframelib.client.files.FileChooser;
import com.nishiyu.enderframelib.client.renderer.PageCanvas;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.resource.PackPages;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 画面 1 つのページ。公開の基底の型 2 つ（{@code AbstractEnderScreen}・{@code AbstractEnderContainerScreen}）は Minecraft の画面の口をここへ渡す
 * だけで、ページの読み込み・配置・入力・描画はここが受け持つ（EF8-4。以前は 2 つの型が同じ処理を別々に持ち、その欄を下流に見せていた）。
 * Minecraft のスレッドで使う。
 */
public final class ScreenPage implements ScreenSupport {
    private final ScreenHooks hooks;
    private final String sessionId;
    private final @Nullable String templateId;
    /** メニューのある画面か（窓との余白と、描くときの音の鳴らし方が違う）。 */
    private final boolean container;
    private final EnderScreenDelegate input;
    private final WebViewport viewport;
    /** ページを画面の大きさに合わせるか（大きさの決まったページは倍率で拡げて中央に置く）。 */
    private final boolean responsive;
    /** 画面の一部に置いたページか（{@link PagePart}。ページの大きさは、置く所と同じ）。 */
    private final boolean part;
    private float marginRatio;
    private @Nullable ResourceLocation htmlResource;
    /** 作り手が、プレイヤーの拡大・縮小を許したか（初めは許さない）。 */
    private boolean zoomable;
    /** 覚えられないページの拡大率（画面を閉じるまで）。 */
    private int ownZoom = PageZoom.NONE;
    private final ZoomLabel zoomLabel = new ZoomLabel();

    private final MenuSlots slots = new MenuSlots();
    private final SizeWait size = new SizeWait();
    private final PageNarration narration = new PageNarration();

    private ScreenPage(ScreenHooks hooks, String sessionId, @Nullable String templateId, boolean container, boolean part, int width, int height) {
        this.hooks = hooks;
        this.sessionId = sessionId;
        this.templateId = templateId;
        this.container = container;
        this.part = part;
        this.responsive = !part && responsive(width, height);
        this.viewport = responsive
                ? new WebViewport(AbstractEnderScreen.DEFAULT_WIDTH, AbstractEnderScreen.DEFAULT_HEIGHT)
                : new WebViewport(width, height);
        this.marginRatio = margin(width, height, container);
        openSession();
        this.input = new EnderScreenDelegate(sessionId, hooks::dropped);
    }

    private static boolean responsive(int width, int height) { return width <= 0 || height <= 0; }

    private static float margin(int width, int height, boolean container) { return responsive(width, height) && !container ? 1.0f : 0.94f; }

    /**
     * 今の窓でこの大きさの画面を開くと決まる、ページの大きさ（画面を作る前にセッションを作る側が聞く）。
     *
     * @param file 拡大・縮小を許したページのファイル（{@link PageFiles#at}）。許していないか、分からなければ null
     */
    public static PageSize firstSize(int width, int height, boolean container, @Nullable String file) {
        return WebViewport.sizeInWindow(width, height, responsive(width, height), margin(width, height, container), PageZoom.of(file, PageZoom.NONE));
    }

    /** この画面のセッション（無ければ、今の窓での大きさで作る）。 */
    private SessionContext openSession() {
        return ClientWebManager.getOrCreateSession(sessionId, () -> part ? WebViewport.partSize(width(), height())
                : WebViewport.sizeInWindow(width(), height(), responsive, marginRatio, zoom()));
    }

    public static ScreenPage screen(ScreenHooks hooks, String sessionId, int width, int height) {
        return new ScreenPage(hooks, sessionId, null, false, false, width, height);
    }

    public static ScreenPage container(ScreenHooks hooks, String sessionId, @Nullable String templateId, int width, int height) {
        return new ScreenPage(hooks, sessionId, templateId, true, false, width, height);
    }

    static ScreenPage part(ScreenHooks hooks, String sessionId, int width, int height) {
        return new ScreenPage(hooks, sessionId, null, false, true, width, height);
    }

    /** 画面の一部に置いたページとして、画面の開閉に従う。 */
    void follow(Supplier<Comeback> comeback) { input.followScreen(hooks.screen(), comeback, this::close); }

    @Nullable SessionContext session() {
        return ClientWebManager.getSession(sessionId);
    }

    @Override public String sessionId() { return sessionId; }

    @Override public ScreenState state() { return input.state(); }

    // ------------------------------------------------------------------ 配置

    @Override
    public void fit(int screenWidth, int screenHeight) {
        viewport.update(screenWidth, screenHeight, viewport.virtualWidth(), viewport.virtualHeight(), responsive, marginRatio, zoom(), session());
    }

    // ------------------------------------------------------------------ 拡大と縮小（EF14-4）

    /** 拡大率を覚える名前: ページのファイルか、ページを Java で作る画面の型。この MOD の共通の画面に出した、ファイルの無いページには無い。 */
    private @Nullable String zoomName() {
        SessionContext session = session();
        String file = session != null ? session.files().at() : null;
        if (file != null) return file;
        if (templateId != null && !templateId.isEmpty()) return PackPages.file(templateId);
        Class<?> type = hooks.screen().getClass();
        return type.getPackage() == ScreenPage.class.getPackage() ? null : type.getName();
    }

    @Override
    public void allowZoom() {
        if (part) return;
        zoomable = true;
        input.onZoom(this::zoom);
    }

    private int zoom() { return zoomable ? PageZoom.of(zoomName(), ownZoom) : PageZoom.NONE; }

    /** プレイヤーが {@code by} 目盛り動かした（0 なら元へ）。大きさは、次のフレームの {@link #fit} が替える。 */
    private void zoom(int by) {
        int percent = by == 0 ? PageZoom.NONE : PageZoom.moved(zoom(), by, responsive ? PageZoom.MOST : PageZoom.NONE);
        ownZoom = PageZoom.keep(zoomName(), percent) ? PageZoom.NONE : percent;
        zoomLabel.show(percent);
    }

    /** 画面の一部に置く。 */
    void place(int x, int y, int width, int height) { viewport.place(x, y, width, height, session()); }

    @Override public void setMarginRatio(float ratio) { marginRatio = Math.clamp(ratio, 0.1f, 1.0f); }

    @Override public boolean coversScreen() { return responsive && marginRatio >= 1.0f; }

    @Override public int width() { return viewport.virtualWidth(); }

    @Override public int height() { return viewport.virtualHeight(); }

    @Override public float scale() { return viewport.guiScaleFactor(); }

    @Override public float offsetX() { return viewport.offsetX(); }

    @Override public float offsetY() { return viewport.offsetY(); }

    @Override public double toWebX(double mouseX) { return viewport.toWebX(mouseX); }

    @Override public double toWebY(double mouseY) { return viewport.toWebY(mouseY); }

    @Override
    public Rect2i toScreenRect(int webX, int webY, int webW, int webH) {
        return viewport.toScreenRect(webX, webY, webW, webH);
    }

    @Override public Rect2i bounds() { return viewport.getViewportBounds(); }

    // ------------------------------------------------------------------ ページ

    @Override public void setHtmlResource(@Nullable ResourceLocation location) { htmlResource = location; }

    @Override
    public void load(boolean force) {
        openSession().stillInUse(); // 最初の 1 フレームを描く前から、重いワールドの画面より先に組む（EF3-10）
        input.bindScreen();
        hooks.registerActions();
        hooks.layout();
        if (templateId != null && !templateId.isEmpty()) loadTemplate(templateId, force);
        else ClientWebManager.initOrBindSession(sessionId, hooks.html(), htmlResource, width(), height(), force);
        input.state().forceSync();
    }

    /** ページをファイルから読み直す（開発者モードの F5 と、ファイルが変わったとき）。 */
    void readAgain() {
        SessionContext session = session();
        if (session != null) session.work().asked();
        ClientTemplateManager.clearCache();
        hooks.reload();
    }

    private void loadTemplate(String templateId, boolean force) {
        SessionContext session = openSession();
        int w = width(), h = height();
        session.setKind(SessionKind.TEMPLATE); // 閉じるときに、論理の側を待たずに見る（EF2-1）
        session.post(() -> { // 文書を組むのはセッションの論理のスレッド（M3f-9b）
            if (!force && session.hasDocument()) return;
            ClientTemplate template = session.readTemplate(templateId);
            session.missingTemplate(template == null ? templateId : null);
            if (template != null) session.loadTemplate(template, w, h);
        });
    }

    @Override
    public boolean resize() {
        if (session() == null) return false;
        hooks.layout();
        return input.resizeLoadedDocument(width(), height());
    }

    @Override
    public void onView(Consumer<Window> task) {
        SessionContext session = session();
        if (session != null) session.onLogic(() -> task.accept(session.view().window()));
    }

    @Override
    public @Nullable DOMRect elementBounds(String id) {
        SessionContext session = session();
        if (session == null) return null;
        return session.answerOrLast("bounds:" + id, () -> {
            Element el = session.element(id);
            return el != null ? el.getBoundingClientRect() : null;
        });
    }

    @Override public @Nullable String inputValue(String id) { return input.getInputValue(id); }

    @Override public void readInputValue(String id, Consumer<@Nullable String> receiver) { input.readInputValue(id, receiver); }

    /** 末尾の {@code _canvas} を除いた ID の要素へ描く口（呼んだときのセッションに結ぶ。閉じていれば何も描かない）。 */
    @Override
    public Canvas2DContext canvas(String id) {
        SessionContext session = session();
        String elementId = id != null && id.endsWith("_canvas") ? id.substring(0, id.length() - "_canvas".length()) : id;
        return new Canvas2DContext(
                task -> { if (session != null) session.onLogic(task); },
                () -> session != null ? session.element(elementId) : null);
    }

    @Override public BlockScene scene(String id) { return WebSceneContext.getOrCreate(sessionId, id); }

    @Override
    public void entityPose(String id, @Nullable EntityPose pose) {
        SessionContext session = session();
        if (session != null) session.stateStore().entityPose(id, pose);
    }

    @Override
    public void addControl(PageControl control) {
        SessionContext session = session();
        if (session != null) session.stateStore().addControl(control);
    }

    @Override
    public void removeControl(PageControl control) {
        SessionContext session = session();
        if (session != null) session.stateStore().removeControl(control);
    }

    @Override public boolean chooseFile(FileChoice choice, Consumer<ChosenFile> receiver) { return FileChooser.ask(session(), choice, receiver); }

    @Override public void onAction(String action, Runnable handler) { input.onAction(action, handler); }

    @Override public void onActionPrefix(String prefix, Consumer<String> handler) { input.onActionPrefix(prefix, handler); }

    @Override public void sendServerAction(String action, @Nullable Object value) { input.router().sendServerAction(action, value); }

    // ------------------------------------------------------------------ 1 フレーム

    /** 描く前の論理の側（M4-6b）: 画面の値を DOM へコピーし、変わっていれば組ませる。サーバーのページがまだ無ければ頼む。 */
    @Override
    public void beforeFrame() {
        input.state().syncToDom();
        SessionContext session = session();
        if (session != null) {
            session.stillInUse();
            session.seen();
            narration.frame(hooks.screen(), session);
        }
        input.ensureSynced();
    }

    @Override
    public void hover(double webX, double webY) {
        if (underTool(webX, webY)) input.hoverAt(-1, -1); // ページの外
        else input.hoverAt(webX, webY);
    }

    private boolean underTool(double webX, double webY) { return PageTool.get().covers(offsetX() + webX * scale(), offsetY() + webY * scale()); }

    /** 描画の側（M4-6b）: ビューが確定したフレームの値を面として描き（ページの CSS px のまま）、ツールに知らせる。 */
    @Override
    public void draw(GuiGraphics graphics, Font font, double webX, double webY) {
        SessionContext session = session();
        if (session == null || session.frame() == null || !session.frame().hasScene() || waiting(session)) return;
        PageCanvas canvas = PageCanvas.gui(graphics);
        canvas.push(offsetX(), offsetY(), scale());
        SurfaceRenderer.drawView(sessionId, SurfaceStyle.gui(!container), canvas);
        canvas.flush();
        canvas.pop();
        zoomLabel.draw(graphics, font, bounds());
        PageTool.get().drawn(session, offsetX(), offsetY(), scale());
    }

    @Override
    public void drawTooltip(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        SessionContext session = session();
        if (session == null || waiting(session) || PageTool.get().covers(mouseX, mouseY)) return;
        ItemStack stack = WebRecipeViewerBridge.pictureAt(session, toWebX(mouseX), toWebY(mouseY));
        if (!stack.isEmpty()) graphics.renderTooltip(font, stack, mouseX, mouseY);
    }

    /** 窓の大きさが変わり、その大きさで組んだフレームがまだ無い。大きさの決まったページは、組み直さずに倍率だけが変わる。 */
    private boolean waiting(SessionContext session) { return (responsive || part) && size.waits(session, width(), height()); }

    @Override public boolean narrate(NarrationElementOutput output) { return narration.narrate(output); }

    @Override public @Nullable String pageTitle() { return narration.title(); }

    // ------------------------------------------------------------------ 入力

    @Override
    public boolean mousePressed(double webX, double webY, int button) {
        narration.used();
        return input.handleMouseClicked(webX, webY, button, hooks::inputChanged, hooks::action);
    }

    @Override public boolean mouseDragged(double webX, double webY) { return input.handleMouseDragged(webX, webY, hooks::inputChanged); }

    @Override public void mouseReleased(double webX, double webY, int button) { input.handleMouseReleased(webX, webY, button); }

    @Override
    public boolean mouseScrolled(double webX, double webY, double scrollX, double scrollY) {
        return input.handleMouseScrolled(webX, webY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        narration.used();
        if (keyCode == GLFW.GLFW_KEY_F5 && EnderFrameBuiltInConfig.CURRENT.developerMode) { // プレイヤーには効かせない: 打った文字と Java でつないだリスナーを消す（EF6-1）
            readAgain();
            return true;
        }
        return input.handleKeyPressed(keyCode, scanCode, modifiers, hooks::inputChanged, hooks::inputSubmitted, hooks::action, this::unusedEscape);
    }

    /** 遅れて分かった、ページが使わなかった Esc: 画面がまだ出ていれば、Minecraft と同じに閉じる。 */
    private void unusedEscape() {
        Screen screen = hooks.screen();
        Minecraft mc = Minecraft.getInstance();
        if ((mc == null || mc.screen == screen) && screen.shouldCloseOnEsc()) screen.onClose();
    }

    @Override public boolean keyReleased(int keyCode, int modifiers) { return input.handleKeyReleased(keyCode, modifiers); }

    @Override public boolean charTyped(char codePoint, int modifiers) { return input.handleCharTyped(codePoint, modifiers, hooks::inputChanged); }

    @Override public boolean editing() { return input.editing(); }

    /** OS から窓へ落としたファイルを、今のマウスの位置でページへ渡す（M6f-3G。GLFW は落としたことだけを知らせる）。 */
    @Override
    public void dropFiles(List<Path> paths) {
        double[] at = mouse();
        input.dropFiles(at[0], at[1], paths);
    }

    @Override public void suppressNextClick() { input.suppressNextClick(); }

    @Override
    public double[] mouse() {
        Minecraft mc = Minecraft.getInstance();
        var window = mc.getWindow();
        double guiX = mc.mouseHandler.xpos() * window.getGuiScaledWidth() / Math.max(1, window.getScreenWidth());
        double guiY = mc.mouseHandler.ypos() * window.getGuiScaledHeight() / Math.max(1, window.getScreenHeight());
        return new double[] {toWebX(guiX), toWebY(guiY)};
    }

    // ------------------------------------------------------------------ 開閉

    @Override
    public void removed(Supplier<Comeback> comeback) {
        slots.restore();
        input.screenRemoved(hooks.screen(), comeback, this::close);
    }

    @Override public void close() { input.closeScreen(); }

    // ------------------------------------------------------------------ コンテナ

    @Override
    public void placeSlots(AbstractContainerMenu menu) {
        SessionContext session = session();
        if (session != null) slots.place(session, menu, waiting(session), scale());
    }

    @Override public void moveSlot(Slot slot, int webX, int webY) { slots.move(slot, webX, webY, scale()); }

    @Override
    public boolean overSlot(Slot slot, double mouseX, double mouseY) { return slots.over(slot, toWebX(mouseX), toWebY(mouseY), scale()); }

    @Override
    public void drawSlot(GuiGraphics guiGraphics, Slot slot, Runnable draw) {
        float[] at = slots.at(slot, scale());
        scaled(guiGraphics, at[0] * scale(), at[1] * scale(), slot.x, slot.y, draw);
    }

    @Override
    public void drawCarried(GuiGraphics guiGraphics, int x, int y, Runnable draw) {
        float smaller = MenuSlots.ITEM * (1 - scale()) / 2; // 真ん中（マウスの所）を保つ
        scaled(guiGraphics, x + smaller, y + smaller, x, y, draw);
    }

    /** {@code draw} が {@code (fromX, fromY)} に描く物を、ページの倍率で {@code (toX, toY)} に描く。 */
    private void scaled(GuiGraphics guiGraphics, float toX, float toY, int fromX, int fromY, Runnable draw) {
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(toX, toY, 0);
        pose.scale(scale(), scale(), scale()); // 奥行きも同じだけ（違うと、立体のアイテムの明るさが変わる）
        pose.translate(-fromX, -fromY, 0);
        try {
            draw.run();
        } finally {
            pose.popPose();
        }
    }

    /** 大きさの決まったページは倍率を掛けて描くので、描いたページの全体も除く（枠の座標の幅だけではレシピビューアが右と下を覆う。M6f-7H-7）。 */
    @Override
    public List<Rect2i> exclusionZones() {
        List<Rect2i> zones = WebRecipeViewerBridge.exclusionZones(session(), viewport);
        if (zones.isEmpty() || !responsive) zones.add(bounds());
        return zones;
    }

    @Override
    public List<GhostDropTarget> ghostTargets(BiConsumer<String, Object> onDrop) {
        return WebRecipeViewerBridge.ghostTargets(session(), viewport, onDrop);
    }

    @Override public @Nullable Object ingredientAt(double webX, double webY) { return WebRecipeViewerBridge.resolveIngredientAt(sessionId, webX, webY); }

    @Override
    public void ghostDropped(String elementId, boolean fluid, String resourceId) {
        SessionContext session = session();
        if (session != null) session.onLogic(() -> { // DOM と data-model は論理のスレッドで（M3f-9b）
            Element el = session.element(elementId);
            if (el == null) return;
            if (fluid) {
                el.setAttribute("data-fluid", resourceId);
            } else {
                el.setAttribute("data-ghost-item", resourceId);
                el.setAttribute("data-item", resourceId);
            }
            session.stateStore().fieldChanged(el, resourceId);
        });
        input.router().sendServerAction("ghost_drop", resourceId, elementId, "ghost_drop");
    }
}
