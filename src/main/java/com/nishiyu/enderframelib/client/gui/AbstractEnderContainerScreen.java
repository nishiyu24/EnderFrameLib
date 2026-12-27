package com.nishiyu.enderframelib.client.gui;


import com.nishiyu.enderframelib.EnderFrameLib;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ReactiveStateStore; // ★これが必須です
import com.nishiyu.enderframelib.client.ScreenHold;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.function.Consumer;

public abstract class AbstractEnderContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> implements EnderScreenHost {
    /** レシピビューアに答える要素の外形（確定したフレームが変わるまで使い回す。Minecraft のスレッド）。 */
    final WebRecipeViewerBridge.BoxCache recipeBoxes = new WebRecipeViewerBridge.BoxCache();


    protected final String templateId;
    protected final String sessionId;
    public final ReactiveStateStore state;
    protected final EnderScreenDelegate uiSupport;

    protected int virtualWidth;
    protected int virtualHeight;
    protected boolean fullscreenResponsive;
    protected float viewportMarginRatio = 0.94f;
    protected float guiScaleFactor = 1.0f;
    protected float offsetX = 0.0f;
    protected float offsetY = 0.0f;
    protected String hoveredId = "";
    private boolean inScaledSuperRender = false;

    protected boolean isLocalHtmlSession = true;
    protected boolean devToolsEnabled = false;
    protected ResourceLocation htmlResourceLocation = null;

    private static final java.lang.reflect.Field SLOT_X_FIELD;
    private static final java.lang.reflect.Field SLOT_Y_FIELD;

    static {
        java.lang.reflect.Field xField = null;
        java.lang.reflect.Field yField = null;
        try {
            for (java.lang.reflect.Field f : Slot.class.getDeclaredFields()) {
                if (f.getType() == int.class) {
                    if ("x".equals(f.getName()) || "xPos".equals(f.getName())) {
                        f.setAccessible(true);
                        xField = f;
                    } else if ("y".equals(f.getName()) || "yPos".equals(f.getName())) {
                        f.setAccessible(true);
                        yField = f;
                    }
                }
            }
        } catch (Throwable t) {
            com.mojang.logging.LogUtils.getLogger().warn("Failed to initialize Slot position reflection fields in AbstractEnderContainerScreen", t);
        }
        SLOT_X_FIELD = xField;
        SLOT_Y_FIELD = yField;
    }

    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title) {
        this(menu, playerInventory, title, "local_container_" + UUID.randomUUID(), 0, 0);
    }

    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String sessionId) {
        this(menu, playerInventory, title, sessionId, 0, 0);
    }

    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String sessionId, int virtualWidth, int virtualHeight) {
        this(menu, playerInventory, title, null, sessionId, virtualWidth, virtualHeight);
    }

    /**
     * Headless State / テンプレートベースの機械 UI 用コンストラクタ。
     *
     * @param menu            コンテナメニュー
     * @param playerInventory プレイヤーインベントリ
     * @param title           画面タイトル
     * @param templateId      テンプレート識別子（例: `"mymod:crusher"`）
     * @param instanceId      UI インスタンス識別子（ブロックなら {@code Ui.Template.blockInstanceId(level.dimension(), pos)}）
     */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String templateId, String instanceId) {
        this(menu, playerInventory, title, templateId, instanceId, 0, 0);
    }

    /**
     * Headless State / テンプレートベースの機械 UI 用コンストラクタ（仮想キャンバス寸法指定）。
     *
     * @param menu            コンテナメニュー
     * @param playerInventory プレイヤーインベントリ
     * @param title           画面タイトル
     * @param templateId      テンプレート識別子（例: `"mymod:crusher"`）
     * @param instanceId      UI インスタンス識別子（ブロックなら {@code Ui.Template.blockInstanceId(level.dimension(), pos)}）
     * @param virtualWidth    仮想キャンバス幅
     * @param virtualHeight   仮想キャンバス高さ
     */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, @Nullable String templateId, String instanceId, int virtualWidth, int virtualHeight) {
        super(menu, playerInventory, title);
        this.templateId = templateId;
        this.sessionId = instanceId;
        this.state = ClientWebManager.getOrCreateSession(instanceId).stateStore();
        this.uiSupport = new EnderScreenDelegate(instanceId, state, this::onWebDrop);
        if (virtualWidth <= 0 || virtualHeight <= 0) {
            this.fullscreenResponsive = true;
            this.virtualWidth = 854;
            this.virtualHeight = 480;
            this.imageWidth = 854;
            this.imageHeight = 480;
        } else {
            this.fullscreenResponsive = false;
            this.virtualWidth = virtualWidth;
            this.virtualHeight = virtualHeight;
            this.imageWidth = virtualWidth;
            this.imageHeight = virtualHeight;
        }
    }

    @Nullable
    public String getTemplateId() {
        return this.templateId;
    }

    @Override
    public String getWebSessionId() {
        return this.sessionId;
    }

    @Override
    public EnderScreenDelegate getUiDelegate() {
        return this.uiSupport;
    }

    @Override
    public Screen getWebScreen() {
        return this;
    }

    protected void setHtmlResource(ResourceLocation location) {
        this.htmlResourceLocation = location;
    }

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 10000;
        this.inventoryLabelY = 10000;

        if (resizing && resizeWebUI()) return;
        reloadWebUI(false);
    }

    /** {@link #resize} から呼ばれた {@link #init()} の間だけ true。 */
    private boolean resizing = false;

    /**
     * ウィンドウの大きさが変わると Minecraft は {@link #init()} を呼び直す。そのたびに文書を読み直すと、
     * つかんで広げている間は毎フレーム HTML の解析からやり直すうえ、スクロール・入力中の値・アニメーションも消える。
     * ここでは文書を保ったまま、ビューポートの大きさだけを変える。
     */
    @Override
    public void resize(@NotNull Minecraft minecraft, int width, int height) {
        resizing = true;
        try {
            super.resize(minecraft, width, height);
        } finally {
            resizing = false;
        }
    }

    /** 読み込み済みの文書があれば大きさだけを変えて true。無ければ false（通常の読み込みに任せる）。 */
    private boolean resizeWebUI() {
        if (ClientWebManager.getSession(this.sessionId) == null) return false;
        updateViewportTransform();
        boolean resized = this.uiSupport.resizeLoadedDocument(this.virtualWidth, this.virtualHeight);
        if (resized) syncVanillaSlotsToDom();
        return resized;
    }

    public void reloadWebUI() {
        reloadWebUI(true);
    }

    protected void reloadWebUI(boolean forceReload) {
        this.uiSupport.bindScreen();
        this.uiSupport.clearHandlers();
        this.state.clearBindings();
        registerWebActions();
        updateViewportTransform();

        if (this.templateId != null && !this.templateId.isEmpty()) {
            this.isLocalHtmlSession = true;
            SessionContext session = ClientWebManager.getOrCreateSession(this.sessionId);
            String templateId = this.templateId;
            int w = this.virtualWidth, h = this.virtualHeight;
            session.sync().setHeadlessState(true); // 閉じるときに、論理の側を待たずに見る（EF2-1）
            session.post(() -> { // 文書を組むのはセッションの論理のスレッド（M3f-9b）
                session.sync().setServerManaged(false);
                if (!forceReload && session.hasDocument()) return;
                com.nishiyu.enderframelib.client.template.ClientTemplate template = ClientTemplateManager.getTemplate(templateId);
                if (template != null) {
                    session.loadTemplate(template.html(), w, h);
                } else {
                    EnderFrameLib.LOGGER.warn("Template not found for templateId: {}", templateId);
                }
            });
        } else {
            this.isLocalHtmlSession = ClientWebManager.initOrBindSession(
                    this.sessionId,
                    buildInitialHtml(),
                    this.htmlResourceLocation,
                    this.virtualWidth,
                    this.virtualHeight,
                    forceReload
            );
        }
        this.state.forceSync();
        syncVanillaSlotsToDom();
    }

    protected String buildInitialHtml() {
        return null;
    }

    protected void registerWebActions() {}

    protected void onAction(String actionName, Runnable handler) {
        this.uiSupport.onAction(actionName, handler);
    }

    protected void onActionPrefix(String prefix, Consumer<String> payloadHandler) {
        this.uiSupport.onActionPrefix(prefix, payloadHandler);
    }

    public List<Rect2i> getWebExclusionZones() {
        return WebRecipeViewerBridge.getExclusionZones(this);
    }

    public List<WebRecipeViewerBridge.GhostDropTarget> getGhostTargets() {
        return WebRecipeViewerBridge.getGhostTargets(this);
    }

    public void acceptGhostIngredientDrop(String elementId, Object ingredient) {
        if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
            acceptGhostResource(elementId, false, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), ingredient);
        } else if (ingredient instanceof FluidStack fluidStack && !fluidStack.isEmpty()) {
            acceptGhostResource(elementId, true, BuiltInRegistries.FLUID.getKey(fluidStack.getFluid()).toString(), ingredient);
        }
    }

    /**
     * 名前 {@code resourceId} の品物（{@code fluid} なら液体）を的 {@code elementId} が受けた: 頁へ写し（品物は {@code data-ghost-item}・
     * {@code data-item}、液体は {@code data-fluid}、要素の {@code data-model} の状態）、サーバーへ {@code ghost_drop:<id>} を知らせ、
     * {@link #onWebGhostDrop} を呼ぶ。{@code ingredient} はレシピビューアが渡した元の品物（そのまま {@link #onWebGhostDrop} へ）。
     */
    protected void acceptGhostResource(String elementId, boolean fluid, String resourceId, Object ingredient) {
        if (resourceId == null || resourceId.isEmpty()) return;
        if (fluid) {
            setAttribute(elementId, "data-fluid", resourceId);
        } else {
            setAttribute(elementId, "data-ghost-item", resourceId);
            setAttribute(elementId, "data-item", resourceId);
        }
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.onLogic(() -> { // 要素の data-model は論理のスレッドで読む（M3f-9b）
            io.github.bulixengine.web.Element node = session.element(elementId);
            if (node != null && node.hasAttribute("data-model")) this.state.set(node.getAttribute("data-model").trim(), resourceId);
        });
        sendServerAction("ghost_drop:" + elementId, resourceId);
        onWebGhostDrop(elementId, ingredient, resourceId);
    }

    public Object getHoveredWebIngredient(double mouseX, double mouseY) {
        return WebRecipeViewerBridge.resolveIngredientAt(sessionId, toWebX(mouseX), toWebY(mouseY));
    }

    protected void onInputChanged(String elementId, String newText) {}
    protected void onWebAction(String action, io.github.bulixengine.host.ElementHandle clickedElement, int mouseButton) {}
    protected void onWebInputChanged(String elementId, String newText) {}
    protected void notifyInputChanged(String elementId, String newText) {
        onInputChanged(elementId, newText);
        onWebInputChanged(elementId, newText);
    }
    protected void onWebInputSubmitted(String elementId, String text) {}
    protected void onWebDrop(String draggedId, String dropTargetId, String dropAction) {}
    protected void onWebGhostDrop(String elementId, Object ingredient, String resourceId) {}

    /**
     * 頁を置く変換（原点 {@link #offsetX}・{@link #offsetY} と倍率 {@link #guiScaleFactor}）を決め、バニラのコンテナ画面の原点と大きさを
     * それに合わせる: 原点（{@code leftPos}・{@code topPos}）は頁の原点、大きさ（{@code imageWidth}・{@code imageHeight}）は枠の座標
     * （頁の CSS px）の頁の大きさ。品物の枠は {@link #render} が原点を中心に倍率を掛けて描き、押下は {@link #toSlotSpaceX} で同じ座標へ
     * 戻すので、頁・品物の枠・押下・画面の外の判定が同じ変換になる（M6f-7H-7。以前は原点を {@code (width - imageWidth) / 2} のまま
     * にし、頁を等倍で描いていたので、倍率が 1 でないと品物が頁の枠からずれ、押下も別の枠に当たった）。
     */
    protected void updateViewportTransform() {
        this.uiSupport.updateViewport(this.width, this.height, this.virtualWidth, this.virtualHeight, this.fullscreenResponsive, this.viewportMarginRatio);
        this.virtualWidth = this.uiSupport.getVirtualWidth();
        this.virtualHeight = this.uiSupport.getVirtualHeight();
        this.guiScaleFactor = this.uiSupport.getGuiScaleFactor();
        this.offsetX = this.uiSupport.getOffsetX();
        this.offsetY = this.uiSupport.getOffsetY();
        this.leftPos = Math.round(this.offsetX);
        this.topPos = Math.round(this.offsetY);
        this.imageWidth = this.virtualWidth;
        this.imageHeight = this.virtualHeight;
    }

    /** 頁を画面いっぱいに広げる（大きさを決めずに作った）画面か。大きさの決まった画面は頁を倍率で拡げて中央に置く。 */
    public boolean isFullscreenResponsive() {
        return this.fullscreenResponsive;
    }

    /** 論理のスレッドが最後に決めた、スロットの番号ごとの位置（{x, y}。見えない枠は null）。 */
    private volatile Map<Integer, int[]> slotPlacements = Map.of();

    /**
     * バニラのスロットを DOM の枠（{@code data-slot}）の位置へ置く。枠を探して位置を決めるのは論理のスレッド（DOM と箱を読む）で、ここ
     * （Minecraft のスレッド）は決まった位置をスロットへ書くだけ（すぐ答えられなければ前に決めた位置。M3f-9b）。
     */
    protected void syncVanillaSlotsToDom() {
        if (this.menu == null || this.menu.slots.isEmpty()) return;
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        int count = this.menu.slots.size();
        Map<Integer, int[]> placements = session.answer(() -> slotPlacements = slotPlacements(session, count), () -> slotPlacements);
        for (Map.Entry<Integer, int[]> entry : placements.entrySet()) {
            Slot slot = this.menu.slots.get(entry.getKey());
            int[] at = entry.getValue();
            if (at != null) setSlotPosition(slot, at[0], at[1]);
            else setSlotPosition(slot, -10000, -10000);
        }
    }

    /** 枠の位置を決める（論理のスレッド。番号が {@code count} の外の枠は無視する）。 */
    private Map<Integer, int[]> slotPlacements(SessionContext session, int count) {
        if (!session.hasDocument()) return Map.of();
        Map<Integer, io.github.bulixengine.web.Element> slotNodes = slotElements(session.dom());
        Map<Integer, int[]> out = new HashMap<>();
        for (Map.Entry<Integer, io.github.bulixengine.web.Element> entry : slotNodes.entrySet()) {
            int slotIdx = entry.getKey();
            if (slotIdx < 0 || slotIdx >= count) continue;
            io.github.bulixengine.web.Element node = entry.getValue();
            io.github.bulixengine.web.DOMRect anchor = node.getBoundingClientRect();
            if (anchor != null && anchor.getWidth() > 0 && anchor.getHeight() > 0 && isNodeVisibleInDom(node)) {
                out.put(slotIdx, new int[]{(int) Math.round(anchor.getX() + (anchor.getWidth() - 16.0) / 2.0),
                        (int) Math.round(anchor.getY() + (anchor.getHeight() - 16.0) / 2.0)});
            } else {
                out.put(slotIdx, null);
            }
        }
        return out;
    }

    /** 枠の番号 → 要素（{@code data-slot}、または {@code <slot>} の {@code index}・{@code id}。後に出たものが勝つ。公開の DOM。M6f-7E）。 */
    private static Map<Integer, io.github.bulixengine.web.Element> slotElements(io.github.bulixengine.web.Document doc) {
        Map<Integer, io.github.bulixengine.web.Element> out = new HashMap<>();
        io.github.bulixengine.web.NodeList found = doc.querySelectorAll("[data-slot], slot");
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (!(found.item(i) instanceof io.github.bulixengine.web.Element el)) continue;
            String slotAttr = el.getAttribute("data-slot");
            if (slotAttr == null && "slot".equals(el.getLocalName())) {
                slotAttr = el.hasAttribute("index") ? el.getAttribute("index") : el.getAttribute("id");
            }
            if (slotAttr == null) continue;
            try {
                out.put(Integer.parseInt(slotAttr.trim()), el);
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private static boolean isNodeVisibleInDom(io.github.bulixengine.web.Element node) {
        for (io.github.bulixengine.web.Element cur = node; cur != null; cur = cur.getParentElement()) {
            if (cur.hasAttribute("hidden")) return false;
            io.github.bulixengine.web.Element parent = cur.getParentElement();
            if (parent != null && "details".equals(parent.getLocalName()) && !parent.hasAttribute("open") && !"summary".equals(cur.getLocalName())) {
                return false;
            }
            String style = cur.hasAttribute("style") ? cur.getAttribute("style") : "";
            if (style.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT).contains("display:none")) return false;
        }
        return true;
    }

    private static void setSlotPosition(Slot slot, int x, int y) {
        if (slot == null) return;
        try {
            if (SLOT_X_FIELD != null) SLOT_X_FIELD.setInt(slot, x);
            if (SLOT_Y_FIELD != null) SLOT_Y_FIELD.setInt(slot, y);
        } catch (Throwable t) {
            // 失敗すると全スロットが黙って誤った位置に描かれるため warn で出す。
            EnderFrameLib.LOGGER.warn("Failed to set Slot position to ({}, {}); "
                    + "vanilla slots will render at their original positions", x, y, t);
        }
    }

    /** OS から窓へ落としたファイルを、今のマウスの位置で頁のドラッグ＆ドロップへ渡す（M6f-3G。GLFW は落とした時の知らせだけ）。 */
    @Override
    public void onFilesDrop(java.util.List<java.nio.file.Path> paths) {
        double[] at = this.uiSupport.mouseInWeb();
        this.uiSupport.dropFiles(at[0], at[1], paths);
    }

    protected double toWebX(double mouseX) {
        return this.uiSupport.toWebX(mouseX);
    }

    protected double toWebY(double mouseY) {
        return this.uiSupport.toWebY(mouseY);
    }

    protected double toSlotSpaceX(double mouseX) {
        return this.leftPos + toWebX(mouseX);
    }

    protected double toSlotSpaceY(double mouseY) {
        return this.topPos + toWebY(mouseY);
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (!inScaledSuperRender) {
            super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    protected void renderBg(@NotNull GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        // 描画の側（M4-6b）: ホバーは描く前の論理の側（render）で決めてある。ここはビューのフレームの値を読むだけ。
        // ここは倍率を掛けない姿勢で呼ばれる（render が先に呼ぶ renderBackground）ので、頁の原点へ移して倍率を掛ける
        double webX = toWebX(mouseX);
        double webY = toWebY(mouseY);

        var uiSession = ClientWebManager.getSession(sessionId);
        // 描くのはビューのフレームの値（SurfaceRenderer が組む。M3b-4c-2b-1）
        if (uiSession != null && uiSession.frame() != null && uiSession.frame().hasScene()) { // 確定したフレームがある（M3f-9b）
            PoseStack poseStack = guiGraphics.pose();
            poseStack.pushPose();
            poseStack.translate(this.offsetX, this.offsetY, 0);
            poseStack.scale(this.guiScaleFactor, this.guiScaleFactor, 1.0f);

            var bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
            SurfaceRenderer.drawView(sessionId, SurfaceStyle.gui(false), poseStack, bufferSource); // 頁の CSS px のまま（引き伸ばさない）
            bufferSource.endBatch();

            this.uiSupport.renderOverlays(guiGraphics, this.font, (int) webX, (int) webY, virtualWidth, virtualHeight, devToolsEnabled);

            poseStack.popPose();
        }
    }

    protected void renderDevToolsInspector(GuiGraphics guiGraphics, int webX, int webY) {
        this.uiSupport.renderDevToolsInspector(guiGraphics, this.font, webX, webY, virtualWidth, virtualHeight);
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY) {}

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.state.syncToDom();
        ClientWebManager.processRenderQueue();
        if (!isLocalHtmlSession) {
            ClientScreenInteractionManager.ensureSynced(sessionId);
        }
        updateViewportTransform();
        syncVanillaSlotsToDom();
        hoveredId = this.uiSupport.hoverAt(sessionId, toWebX(mouseX), toWebY(mouseY)); // 描く前の論理の側（M4-6b）

        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);

        int slotMouseX = (int) Math.round(toSlotSpaceX(mouseX));
        int slotMouseY = (int) Math.round(toSlotSpaceY(mouseY));

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(this.leftPos, this.topPos, 0);
        pose.scale(this.guiScaleFactor, this.guiScaleFactor, 1.0f);
        pose.translate(-this.leftPos, -this.topPos, 0);

        this.inScaledSuperRender = true;
        try {
            super.render(guiGraphics, slotMouseX, slotMouseY, partialTick);
        } finally {
            this.inScaledSuperRender = false;
            pose.popPose();
        }

        this.renderTooltip(guiGraphics, mouseX, mouseY);
    }

    /** 今の押下を品物の枠（バニラのコンテナ画面）へ渡しているか（押した点に枠があった。離すまで頁へ渡さない）。 */
    private boolean slotPress;

    /**
     * 画面の点 ({@code mouseX}, {@code mouseY}) にある品物の枠（無ければ null）。品物の枠は頁の上に描くので、そこの押下は頁より先に
     * 枠が受ける（M6f-7H-7。頁は全面を塗るので、頁へ先に渡すと押下は全て「描いた所の上」として頁が使い、品物を動かせなかった）。
     */
    protected @Nullable Slot slotAt(double mouseX, double mouseY) {
        double sx = toSlotSpaceX(mouseX), sy = toSlotSpaceY(mouseY);
        for (Slot slot : this.menu.slots) {
            if (slot.isActive() && isHovering(slot.x, slot.y, 16, 16, sx, sy)) return slot;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        slotPress = slotAt(mouseX, mouseY) != null;
        if (slotPress) return super.mouseClicked(toSlotSpaceX(mouseX), toSlotSpaceY(mouseY), button);
        if (this.uiSupport.handleMouseClicked(this, this.font, toWebX(mouseX), toWebY(mouseY), button, this::notifyInputChanged, this::onWebAction)) {
            return true;
        }
        return super.mouseClicked(toSlotSpaceX(mouseX), toSlotSpaceY(mouseY), button);
    }

    protected boolean dispatchRoutedAction(String action) {
        return this.uiSupport.dispatchRoutedAction(action);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!slotPress && this.uiSupport.handleMouseDragged(toWebX(mouseX), toWebY(mouseY), dragX, dragY, guiScaleFactor, this::notifyInputChanged)) {
            return true;
        }
        return super.mouseDragged(toSlotSpaceX(mouseX), toSlotSpaceY(mouseY), button, dragX / guiScaleFactor, dragY / guiScaleFactor);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (slotPress) slotPress = false; // 押下は枠が受けた: 頁は押されていない（離しも渡さない）
        else this.uiSupport.handleMouseReleased(toWebX(mouseX), toWebY(mouseY), button);
        return super.mouseReleased(toSlotSpaceX(mouseX), toSlotSpaceY(mouseY), button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.uiSupport.handleMouseScrolled(toWebX(mouseX), toWebY(mouseY), scrollX, scrollY)) {
            return true;
        }
        return super.mouseScrolled(toSlotSpaceX(mouseX), toSlotSpaceY(mouseY), scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_F12) {
            this.devToolsEnabled = !this.devToolsEnabled;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F5) {
            reloadWebUI(true);
            return true;
        }
        if (this.uiSupport.handleKeyPressed(this, this.font, keyCode, scanCode, modifiers, true, this::notifyInputChanged, this::onWebInputSubmitted, this::onWebAction)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (this.uiSupport.handleKeyReleased(keyCode, modifiers)) {
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (this.uiSupport.handleCharTyped(codePoint, modifiers, this::notifyInputChanged)) {
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        this.uiSupport.closeScreen(isLocalHtmlSession);
        super.onClose();
    }

    /** 表示から外れたこの画面がまた出るか: 自分のメニューがまだ開いていれば戻る（JEI のレシピなど、別の画面が上に出ただけ）。 */
    ScreenHold.Comeback comeback() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return ScreenHold.Comeback.NEVER;
        if (this.menu == mc.player.inventoryMenu) return ScreenHold.Comeback.UNKNOWN; // 持ち物のメニューは閉じることが無い
        return this.menu == mc.player.containerMenu ? ScreenHold.Comeback.EXPECTED : ScreenHold.Comeback.NEVER;
    }

    @Override
    public void removed() {
        // サーバーがコンテナを閉じたとき（ブロックの破壊など）は onClose を通らずここに来る。メニューが開いたままなら閉じない
        this.uiSupport.screenRemoved(this, this::comeback, () -> this.uiSupport.closeScreen(isLocalHtmlSession));
        this.state.clearBindings(); // 店はセッションのもので、画面より長く残る
        super.removed();
    }
}