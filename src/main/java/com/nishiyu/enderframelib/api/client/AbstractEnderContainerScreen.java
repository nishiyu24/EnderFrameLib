package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.FluidAmount;
import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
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
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A screen with a menu that shows a page. The page works as in {@link AbstractEnderScreen}. The slots of the menu are placed
 * on the elements with {@code data-slot="<index>"}; a slot without a visible element is hidden.
 *
 * <p>As in every Minecraft screen, {@code leftPos}, {@code topPos}, {@code imageWidth}, {@code imageHeight}, the position of a slot, and
 * what {@link #renderLabels} draws are in GUI units, so item lists and inventory mods find the page and its slots. The items are drawn
 * at the scale of the page.</p>
 *
 * <p>For a machine, use the constructor with a template id: the page is a client template, and the values come from the
 * {@code UIState} the server keeps for the block.</p>
 *
 * <p>The page stays while the menu is open, also when another screen (a recipe viewer) covers this one, and is closed with the
 * menu.</p>
 */
@ApiStatus.AvailableSince("2.0")
public abstract class AbstractEnderContainerScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> implements EnderScreen {
    private final @Nullable String templateId;
    private final ScreenSupport support;
    /** {@link #resize} から呼ばれた {@link #init()} の間だけ true。 */
    private boolean resizing;
    /** この枚の背景とページを、もう描いたか（{@link #drawPage}）。 */
    private boolean pageDrawn;
    /** 今の押下をアイテムの枠（バニラのコンテナ画面）へ渡しているか（押した点に枠があった。離すまでページへ渡さない）。 */
    private boolean slotPress;

    /** A page that fills the window, in a session of its own. */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title) {
        this(menu, playerInventory, title, "local_container_" + UUID.randomUUID(), 0, 0);
    }

    /** A page that fills the window, in the session {@code sessionId}. */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String sessionId) {
        this(menu, playerInventory, title, sessionId, 0, 0);
    }

    /** A page of a fixed size in CSS pixels, scaled to fit the window. It fills the window when a size is 0 or less. */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String sessionId, int virtualWidth, int virtualHeight) {
        this(menu, playerInventory, title, null, sessionId, virtualWidth, virtualHeight);
    }

    /**
     * A client template that fills the window.
     *
     * @param templateId the template, such as {@code "mymod:crusher"}
     * @param instanceId the id of the {@code UIState}. For a block, {@code Ui.Template.blockInstanceId(level.dimension(), pos)}
     */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, String templateId, String instanceId) {
        this(menu, playerInventory, title, templateId, instanceId, 0, 0);
    }

    /**
     * A client template of a fixed size.
     *
     * @param templateId    the template, such as {@code "mymod:crusher"}, or {@code null} for a page of this screen
     * @param instanceId    the id of the {@code UIState}. For a block, {@code Ui.Template.blockInstanceId(level.dimension(), pos)}
     * @param virtualWidth  the width in CSS pixels. When this or the height is 0 or less, the page fills the window
     * @param virtualHeight the height in CSS pixels
     */
    public AbstractEnderContainerScreen(T menu, Inventory playerInventory, Component title, @Nullable String templateId, String instanceId, int virtualWidth, int virtualHeight) {
        super(menu, playerInventory, title);
        this.templateId = templateId;
        this.support = ClientSupport.get().containerScreen(new Hooks(), instanceId, templateId, virtualWidth, virtualHeight);
    }

    @ApiStatus.Internal
    @Override
    public final ScreenSupport support() {
        return support;
    }

    /** The client template this screen shows, or {@code null}. */
    public @Nullable String getTemplateId() {
        return templateId;
    }

    // ------------------------------------------------------------------ the page

    /** The HTML of the page, or {@code null} to use {@link #setHtmlResource} or the page that the server sends. Not used with a template. */
    protected @Nullable String buildInitialHtml() {
        return null;
    }

    /** Reads the page from the resource packs. A page that is already shown changes with {@link #reloadWebUI}. */
    protected final void setHtmlResource(@Nullable ResourceLocation location) {
        support.setHtmlResource(location);
    }

    /** Reads the page again. Typed text and scroll positions are lost. The F5 key calls it when the player has turned on Developer Mode. */
    public void reloadWebUI() {
        support.load(true);
    }

    /** Closes the page without changing the screen. Call it in {@link #removed} when the screen is never shown again. */
    protected final void closeWebUI() {
        support.close();
    }

    // ------------------------------------------------------------------ actions and events

    /** Registers actions with {@link #onAction}, and values with {@link #state}. Called each time the page is read. */
    protected void registerWebActions() {}

    /** Runs {@code handler} for {@code onclick="actionName"}. */
    protected final void onAction(String actionName, Runnable handler) {
        support.onAction(actionName, handler);
    }

    /** Runs {@code handler} for every action that starts with {@code prefix}, with the rest of the action. */
    protected final void onActionPrefix(String prefix, Consumer<String> handler) {
        support.onActionPrefix(prefix, handler);
    }

    /** An action was clicked. Called for the actions of {@link #onAction} too. */
    protected void onWebAction(String action, ElementHandle clickedElement, int mouseButton) {}

    /** The player changed the value of a field. */
    protected void onWebInputChanged(String elementId, String newText) {}

    /** The player pressed Enter in a field. */
    protected void onWebInputSubmitted(String elementId, String text) {}

    /** The player dropped a {@code draggable} element on another. {@code dropAction} is the {@code ondrop} of the target. */
    protected void onWebDrop(String draggedId, String dropTargetId, String dropAction) {}

    // ------------------------------------------------------------------ recipe viewers. JEI is connected by the library; a plugin for another viewer calls these

    /** The areas a recipe viewer must keep free, in GUI coordinates: {@code <aside>}, open dialogs, {@code data-jei-exclude="true"}, or the page. */
    public List<Rect2i> getWebExclusionZones() {
        return support.exclusionZones();
    }

    /** The elements that take a dragged ingredient: those with {@code data-ghost-slot="true"}, {@code data-dropzone} or {@code data-ghost-item}, and an id. */
    public List<GhostDropTarget> getGhostTargets() {
        return support.ghostTargets(this::acceptGhostIngredientDrop);
    }

    /** The {@code ItemStack} or {@link FluidAmount} that the element under the mouse shows, or {@code null}. */
    public @Nullable Object getHoveredWebIngredient(double mouseX, double mouseY) {
        return support.ingredientAt(toWebX(mouseX), toWebY(mouseY));
    }

    /** Drops an {@code ItemStack} or a {@link FluidAmount} on the element. Other ingredients are ignored. */
    public void acceptGhostIngredientDrop(String elementId, Object ingredient) {
        if (ingredient instanceof ItemStack stack && !stack.isEmpty()) {
            acceptGhostResource(elementId, false, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), ingredient);
        } else if (ingredient instanceof FluidAmount fluid && !fluid.isEmpty()) {
            acceptGhostResource(elementId, true, BuiltInRegistries.FLUID.getKey(fluid.fluid()).toString(), ingredient);
        }
    }

    /**
     * Writes the ingredient to the element ({@code data-ghost-item} and {@code data-item}, or {@code data-fluid}) and to the value
     * of its {@code data-model}, sends the action {@code ghost_drop} to the server, and calls {@link #onWebGhostDrop}.
     *
     * @param resourceId the id of the item or fluid
     * @param ingredient the {@code ItemStack} or {@link FluidAmount}, passed on as it is
     */
    protected void acceptGhostResource(String elementId, boolean fluid, String resourceId, @Nullable Object ingredient) {
        if (resourceId == null || resourceId.isEmpty()) return;
        support.ghostDropped(elementId, fluid, resourceId);
        onWebGhostDrop(elementId, ingredient, resourceId);
    }

    /** An ingredient was dropped on an element. */
    protected void onWebGhostDrop(String elementId, @Nullable Object ingredient, String resourceId) {}

    // ------------------------------------------------------------------ where the page is

    /** How much of the window the page uses at most, from 0.1 to 1. Takes effect with {@link #updateViewportTransform}. */
    protected final void setViewportMarginRatio(float ratio) {
        support.setMarginRatio(ratio);
    }

    /**
     * Lets the player zoom the page with Ctrl and the wheel, and go back with Ctrl+0. Without this the page keeps its size.
     * Call it in the constructor. Players can turn the zoom off for all pages in the settings.
     */
    protected final void allowZoom() {
        support.allowZoom();
    }

    /** Places the page and the slots in the window. Called before every frame; override it to change the margin with the size. */
    protected void updateViewportTransform() {
        support.fit(this.width, this.height);
        Rect2i page = support.bounds(); // ほかの MOD は、この 4 つの欄を直に読む（EF7-4）
        this.leftPos = page.getX();
        this.topPos = page.getY();
        this.imageWidth = page.getWidth();
        this.imageHeight = page.getHeight();
    }

    /** Converts a GUI position to CSS pixels on the page. */
    protected double toWebX(double mouseX) {
        return support.toWebX(mouseX);
    }

    protected double toWebY(double mouseY) {
        return support.toWebY(mouseY);
    }

    /**
     * Puts the slots of the menu on the page: each one in the middle of the element whose {@code data-slot} is its index, or out of
     * sight when that element is hidden or a scroll box cuts the item. Follows the page as it is on the screen, so a change of the
     * document counts from the next frame. Called in every frame, after the page is drawn and before the items are. Override it
     * to place slots yourself, usually after {@code super.placeSlots()}, with {@link #moveSlot}.
     */
    protected void placeSlots() {
        support.placeSlots(this.menu);
    }

    /** Moves a slot. The position is that of the 16x16 item, in CSS pixels on the page. {@code slot.x} and {@code slot.y} become the same place in GUI units. */
    protected final void moveSlot(Slot slot, int webX, int webY) {
        support.moveSlot(slot, webX, webY);
    }

    /**
     * The slot at a GUI position, or {@code null}. Slots are drawn on top of the page, so they take a press before the page does.
     * Override it to answer {@code null} where the page should be asked first, for example under a dialog.
     */
    protected @Nullable Slot slotAt(double mouseX, double mouseY) {
        for (Slot slot : this.menu.slots) {
            if (slot.isActive() && support.overSlot(slot, mouseX, mouseY)) return slot;
        }
        return null;
    }

    // ------------------------------------------------------------------ Minecraft

    @Override
    protected void init() {
        super.init();
        this.titleLabelX = 10000;
        this.inventoryLabelY = 10000;
        // 大きさが変わっただけなら文書を保つ（読み直すと、つかんで広げている間は毎フレーム解析し、打った文字とスクロールも消える）
        if (!resizing || !support.resize()) support.load(false);
    }

    @Override
    public void resize(@NotNull Minecraft minecraft, int width, int height) {
        resizing = true;
        try {
            super.resize(minecraft, width, height);
        } finally {
            resizing = false;
        }
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        drawPage(guiGraphics, mouseX, mouseY, partialTick);
    }

    /**
     * 画面の背景とページを、1 枚に 1 回だけ描く。Minecraft 26 は render の前の段で背景を頼み、その後にほかの MOD が背景の上へ描くので、ページも
     * その段で描く。1.21.1 は render の中で頼むので、render が先に描き、二度目は何もしない。
     */
    private void drawPage(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (pageDrawn) return;
        pageDrawn = true;
        support.beforeFrame();
        updateViewportTransform();
        support.hover(toWebX(mouseX), toWebY(mouseY));
        super.renderBackground(guiGraphics, mouseX, mouseY, partialTick); // ページを描く（renderBg）
        placeSlots(); // アイテムは、今描いたページの枠に合わせる
    }

    @Override
    protected void renderBg(@NotNull GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        support.draw(guiGraphics, this.font, toWebX(mouseX), toWebY(mouseY));
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY) {}

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        drawPage(guiGraphics, mouseX, mouseY, partialTick);
        try {
            super.render(guiGraphics, mouseX, mouseY, partialTick);
        } finally {
            this.pageDrawn = false;
        }
        this.renderTooltip(guiGraphics, mouseX, mouseY);
        if (hoveredSlot == null && menu.getCarried().isEmpty()) support.drawTooltip(guiGraphics, this.font, mouseX, mouseY);
    }

    /** 枠のアイテムだけを、ページの倍率で描く。画面の全体に倍率を掛けると、ほかの MOD がこの画面に描く物までずれる（EF7-4）。 */
    @Override
    protected void renderSlot(@NotNull GuiGraphics guiGraphics, @NotNull Slot slot) {
        support.drawSlot(guiGraphics, slot, () -> super.renderSlot(guiGraphics, slot));
    }

    /** The narrator reads the focused element of the page, or the focused widget when the page has no focus. */
    @Override
    protected void updateNarratedWidget(@NotNull NarrationElementOutput output) {
        if (!support.narrate(output)) super.updateNarratedWidget(output);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        slotPress = slotAt(mouseX, mouseY) != null;
        return !slotPress && support.mousePressed(toWebX(mouseX), toWebY(mouseY), button)
                || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return !slotPress && support.mouseDragged(toWebX(mouseX), toWebY(mouseY))
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (slotPress) slotPress = false; // 押下は枠が受けた: ページは押されていない（離しも渡さない）
        else support.mouseReleased(toWebX(mouseX), toWebY(mouseY), button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return support.mouseScrolled(toWebX(mouseX), toWebY(mouseY), scrollX, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** With Developer Mode on, F5 reads the page again. The DevTools mod, if installed, takes F12. Override it to keep a key from the page. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return support.keyPressed(keyCode, scanCode, modifiers) || super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return support.keyReleased(keyCode, modifiers) || super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return support.charTyped(codePoint, modifiers) || super.charTyped(codePoint, modifiers);
    }

    @Override
    public void onFilesDrop(@NotNull List<Path> paths) {
        support.dropFiles(paths);
    }

    @Override
    public void onClose() {
        support.close();
        super.onClose();
    }

    @Override
    public void removed() {
        // サーバーがコンテナを閉じたとき（ブロックの破壊など）は onClose を通らずここに来る。メニューが開いたままならページは閉じない（EF2-1）
        support.removed(this::comeback);
        super.removed();
    }

    /** 表示から外れたこの画面がまた出るか。 */
    ScreenSupport.Comeback comeback() { return ScreenSupport.Comeback.of(this.menu); }

    /** 実装から呼ばれる口（protected のメソッドへ渡す）。 */
    private final class Hooks implements ScreenHooks {
        @Override public Screen screen() { return AbstractEnderContainerScreen.this; }

        @Override public @Nullable String html() { return buildInitialHtml(); }

        @Override public void registerActions() { registerWebActions(); }

        @Override public void layout() { updateViewportTransform(); }

        @Override public void reload() { reloadWebUI(); }

        @Override public void action(String action, ElementHandle clicked, int mouseButton) { onWebAction(action, clicked, mouseButton); }

        @Override public void inputChanged(String elementId, String text) { onWebInputChanged(elementId, text); }

        @Override public void inputSubmitted(String elementId, String text) { onWebInputSubmitted(elementId, text); }

        @Override public void dropped(String draggedId, String targetId, String action) { onWebDrop(draggedId, targetId, action); }
    }
}
