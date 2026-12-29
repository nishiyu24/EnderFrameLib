package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.BlockScene;
import com.nishiyu.enderframelib.api.client.Canvas2DContext;
import com.nishiyu.enderframelib.api.client.GhostDropTarget;
import com.nishiyu.enderframelib.api.client.ScreenHooks;
import com.nishiyu.enderframelib.api.client.ScreenState;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.WebSceneContext;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 画面 1 つの頁。公開の基底の型 2 つ（{@code AbstractEnderScreen}・{@code AbstractEnderContainerScreen}）は Minecraft の画面の口をここへ渡す
 * だけで、頁の読み込み・配置・入力・描画はここが受け持つ（EF8-4。以前は 2 つの型が同じ処理を別々に持ち、その欄を下流に見せていた）。
 * Minecraft のスレッドで使う。
 */
public final class ScreenPage implements ScreenSupport {
    private final ScreenHooks hooks;
    private final String sessionId;
    private final @Nullable String templateId;
    /** メニューのある画面か（値の店はセッションのもの。枠の下に別の絵が無いので音の鳴らし方も違う）。 */
    private final boolean container;
    private final ReactiveStateStore state;
    private final EnderScreenDelegate input;
    private final WebViewport viewport;
    /** 頁を画面の大きさに合わせるか（大きさの決まった頁は倍率で拡げて中央に置く）。 */
    private final boolean responsive;
    private float marginRatio;
    private @Nullable ResourceLocation htmlResource;

    private final MenuSlots slots = new MenuSlots();
    private final PageNarration narration = new PageNarration();

    /** DevTools のインスペクタを出しているか（開発者モードの F12）。 */
    private boolean inspecting;

    private ScreenPage(ScreenHooks hooks, String sessionId, @Nullable String templateId, boolean container,
                       ReactiveStateStore state, int width, int height) {
        this.hooks = hooks;
        this.sessionId = sessionId;
        this.templateId = templateId;
        this.container = container;
        this.state = state;
        this.responsive = responsive(width, height);
        this.viewport = responsive
                ? new WebViewport(AbstractEnderScreen.DEFAULT_WIDTH, AbstractEnderScreen.DEFAULT_HEIGHT)
                : new WebViewport(width, height);
        this.marginRatio = margin(width, height, container);
        openSession();
        this.input = new EnderScreenDelegate(sessionId, state, hooks::dropped);
    }

    private static boolean responsive(int width, int height) { return width <= 0 || height <= 0; }

    private static float margin(int width, int height, boolean container) { return responsive(width, height) && !container ? 1.0f : 0.94f; }

    /** 今の窓でこの大きさの画面を開くと決まる、頁の大きさ（画面を作る前にセッションを作る側が聞く）。 */
    public static PageSize firstSize(int width, int height, boolean container) {
        return WebViewport.sizeInWindow(width, height, responsive(width, height), margin(width, height, container));
    }

    /** この画面のセッション（無ければ、今の窓での大きさで作る）。 */
    private SessionContext openSession() {
        return ClientWebManager.getOrCreateSession(sessionId, () -> WebViewport.sizeInWindow(width(), height(), responsive, marginRatio));
    }

    public static ScreenPage screen(ScreenHooks hooks, String sessionId, int width, int height) {
        return new ScreenPage(hooks, sessionId, null, false, new ReactiveStateStore(sessionId), width, height);
    }

    public static ScreenPage container(ScreenHooks hooks, String sessionId, @Nullable String templateId, int width, int height) {
        return new ScreenPage(hooks, sessionId, templateId, true,
                ClientWebManager.getOrCreateSession(sessionId, () -> firstSize(width, height, true)).stateStore(), width, height);
    }

    private @Nullable SessionContext session() {
        return ClientWebManager.getSession(sessionId);
    }

    @Override public String sessionId() { return sessionId; }

    @Override public ScreenState state() { return state; }

    // ------------------------------------------------------------------ 配置

    @Override
    public void fit(int screenWidth, int screenHeight) {
        viewport.update(screenWidth, screenHeight, viewport.virtualWidth(), viewport.virtualHeight(), responsive, marginRatio, session());
    }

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

    // ------------------------------------------------------------------ 頁

    @Override public void setHtmlResource(@Nullable ResourceLocation location) { htmlResource = location; }

    @Override
    public void load(boolean force) {
        openSession().stillInUse(); // 最初の 1 フレームを描く前から、重い世界の画面より先に組む（EF3-10）
        input.bindScreen();
        input.clearHandlers();
        state.clearBindings();
        hooks.registerActions();
        hooks.layout();
        if (templateId != null && !templateId.isEmpty()) loadTemplate(templateId, force);
        else ClientWebManager.initOrBindSession(sessionId, hooks.html(), htmlResource, width(), height(), force);
        state.forceSync();
    }

    /** 頁をファイルから読み直す（開発者モードの F5 と、ファイルが変わったとき）。 */
    void readAgain() {
        ClientTemplateManager.clearCache();
        hooks.reload();
    }

    private void loadTemplate(String templateId, boolean force) {
        SessionContext session = openSession();
        int w = width(), h = height();
        session.setKind(SessionKind.TEMPLATE); // 閉じるときに、論理の側を待たずに見る（EF2-1）
        session.post(() -> { // 文書を組むのはセッションの論理のスレッド（M3f-9b）
            if (!force && session.hasDocument()) return;
            ClientTemplate template = ClientTemplateManager.getTemplate(templateId);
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

    @Override public void onAction(String action, Runnable handler) { input.onAction(action, handler); }

    @Override public void onActionPrefix(String prefix, Consumer<String> handler) { input.onActionPrefix(prefix, handler); }

    @Override public void sendServerAction(String action, @Nullable Object value) { input.router().sendServerAction(action, value); }

    // ------------------------------------------------------------------ 1 フレーム

    /** 描く前の論理の側（M4-6b）: 画面の値を DOM へ写し、変わっていれば組ませる。サーバーの頁がまだ無ければ頼む。 */
    @Override
    public void beforeFrame() {
        state.syncToDom();
        SessionContext session = session();
        if (session != null) {
            session.stillInUse();
            session.seen();
            narration.frame(hooks.screen(), session);
        }
        input.ensureSynced();
    }

    @Override public void hover(double webX, double webY) { input.hoverAt(webX, webY); }

    /** 描画の側（M4-6b）: ビューが確定したフレームの値を面として描き（頁の CSS px のまま）、インスペクタを重ねる。 */
    @Override
    public void draw(GuiGraphics graphics, Font font, double webX, double webY) {
        SessionContext session = session();
        if (session == null || session.frame() == null || !session.frame().hasScene()) return;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(offsetX(), offsetY(), 0);
        pose.scale(scale(), scale(), 1.0f);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        SurfaceRenderer.drawView(sessionId, SurfaceStyle.gui(!container), pose, buffers);
        buffers.endBatch();
        if (inspecting()) drawInspector(graphics, font, session, (int) webX, (int) webY);
        pose.popPose();
    }

    boolean inspecting() { return inspecting && EnderFrameBuiltInConfig.CURRENT.developerMode; }

    /** 点の下の要素を調べて重ねる。 */
    private void drawInspector(GuiGraphics graphics, Font font, SessionContext session, int webX, int webY) {
        RenderSystem.disableDepthTest();
        try {
            WebDevTools.renderInspector(graphics, font, webX, webY, width(), height(), WebDevTools.inspect(session, webX, webY));
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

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

    /** 頁を作る人のキー（EF6-1）。遊ぶ人には効かせない: F5 は、打った文字と Java でつないだリスナーを消す。 */
    private boolean developerKey(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_F5) readAgain();
        else if (keyCode == GLFW.GLFW_KEY_F12) inspecting = !inspecting;
        else return false;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        narration.used();
        if (EnderFrameBuiltInConfig.CURRENT.developerMode && developerKey(keyCode)) return true;
        return input.handleKeyPressed(keyCode, scanCode, modifiers, hooks::inputChanged, hooks::inputSubmitted, hooks::action);
    }

    @Override public boolean keyReleased(int keyCode, int modifiers) { return input.handleKeyReleased(keyCode, modifiers); }

    @Override public boolean charTyped(char codePoint, int modifiers) { return input.handleCharTyped(codePoint, modifiers, hooks::inputChanged); }

    @Override public boolean editing() { return input.editing(); }

    /** OS から窓へ落としたファイルを、今のマウスの位置で頁へ渡す（M6f-3G。GLFW は落としたことだけを知らせる）。 */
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
        input.screenRemoved(hooks.screen(), comeback, this::close);
        if (container) state.clearBindings(); // 店はセッションのもので、画面より長く残る
    }

    @Override public void close() { input.closeScreen(); }

    // ------------------------------------------------------------------ コンテナ

    @Override
    public void placeSlots(AbstractContainerMenu menu) {
        SessionContext session = session();
        if (session != null) slots.place(session, menu);
    }

    @Override public void moveSlot(Slot slot, int webX, int webY) { MenuSlots.move(slot, webX, webY); }

    /** 大きさの決まった頁は倍率を掛けて描くので、描いた頁の全体も除く（枠の座標の幅だけではレシピビューアが右と下を覆う。M6f-7H-7）。 */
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
            if (el.hasAttribute("data-model")) state.set(el.getAttribute("data-model").trim(), resourceId);
        });
        input.router().sendServerAction("ghost_drop", resourceId, elementId, "ghost_drop");
    }
}
