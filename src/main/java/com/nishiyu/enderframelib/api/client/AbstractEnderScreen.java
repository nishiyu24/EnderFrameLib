package com.nishiyu.enderframelib.api.client;

import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A screen that shows a page. Give it the page with {@link #setHtmlResource} or {@link #buildInitialHtml}, and register the
 * actions of its buttons in {@link #registerWebActions}.
 *
 * <pre>{@code
 * public class MapScreen extends AbstractEnderScreen {
 *     public MapScreen() {
 *         super(Component.translatable("mymod.map"));
 *         setHtmlResource(ResourceLocation.fromNamespaceAndPath("mymod", "ui/map.html"));
 *     }
 *
 *     @Override protected void registerWebActions() {
 *         onAction("zoom_in", () -> state().set("zoom", ++zoom));     // <button onclick="zoom_in">
 *     }
 * }
 * }</pre>
 *
 * <p>The page stays while another screen covers this one and the player can come back. It is closed by {@link #onClose}, or a
 * few seconds after the player can no longer come back; {@link #closeWebUI} closes it at once.</p>
 */
@ApiStatus.AvailableSince("2.0")
public class AbstractEnderScreen extends Screen implements EnderScreen {
    /** The size of a page whose size is not given. */
    public static final int DEFAULT_WIDTH = 854, DEFAULT_HEIGHT = 480;

    private final ScreenSupport support;
    /** {@link #resize} から呼ばれた {@link #init()} の間だけ true。 */
    private boolean resizing;

    /** A page that fills the window, in a session of its own. */
    public AbstractEnderScreen(Component title) {
        this(title, "local_screen_" + UUID.randomUUID(), 0, 0);
    }

    /** A page that fills the window, in a session of its own, read from {@code htmlResource}. */
    public AbstractEnderScreen(Component title, ResourceLocation htmlResource) {
        this(title);
        setHtmlResource(htmlResource);
    }

    /** A page of {@value #DEFAULT_WIDTH}x{@value #DEFAULT_HEIGHT} CSS pixels. */
    public AbstractEnderScreen(Component title, String sessionId) {
        this(title, sessionId, DEFAULT_WIDTH, DEFAULT_HEIGHT);
    }

    /**
     * A page of a fixed size, scaled to fit the window.
     *
     * @param sessionId     the session to show. Screens with the same id show the same page
     * @param virtualWidth  the width in CSS pixels. When this or the height is 0 or less, the page fills the window
     * @param virtualHeight the height in CSS pixels
     */
    public AbstractEnderScreen(Component title, String sessionId, int virtualWidth, int virtualHeight) {
        super(title);
        this.support = ClientSupport.get().screen(new Hooks(), sessionId, virtualWidth, virtualHeight);
    }

    @ApiStatus.Internal
    @Override
    public final ScreenSupport support() {
        return support;
    }

    // ------------------------------------------------------------------ the page

    /** The HTML of the page, or {@code null} to use {@link #setHtmlResource} or the page that the server sends. */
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

    /** Places the page in the window. Called before every frame; override it to change the margin with the size. */
    protected void updateViewportTransform() {
        support.fit(this.width, this.height);
    }

    /** Converts a GUI position to CSS pixels on the page. */
    protected double toWebX(double mouseX) {
        return support.toWebX(mouseX);
    }

    protected double toWebY(double mouseY) {
        return support.toWebY(mouseY);
    }

    // ------------------------------------------------------------------ Minecraft

    @Override
    protected void init() {
        super.init();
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

    /** Draws what is behind the page: nothing when the page fills the window. */
    @Override
    public void renderBackground(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (!support.coversScreen()) super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
        support.beforeFrame();
        updateViewportTransform();
        double webX = toWebX(mouseX), webY = toWebY(mouseY);
        support.hover(webX, webY);
        support.draw(guiGraphics, this.font, webX, webY);
        support.drawTooltip(guiGraphics, this.font, mouseX, mouseY);
    }

    /** The narrator reads the focused element of the page, or the focused widget when the page has no focus. */
    @Override
    protected void updateNarratedWidget(@NotNull NarrationElementOutput output) {
        if (!support.narrate(output)) super.updateNarratedWidget(output);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return support.mousePressed(toWebX(mouseX), toWebY(mouseY), button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return support.mouseDragged(toWebX(mouseX), toWebY(mouseY)) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        support.mouseReleased(toWebX(mouseX), toWebY(mouseY), button);
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return support.mouseScrolled(toWebX(mouseX), toWebY(mouseY), scrollX, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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
        // 表示から外れただけではページを閉じない（別の画面から戻ることがある。戻らなければ少し後に閉じる。EF2-1）
        support.removed(() -> ScreenSupport.Comeback.UNKNOWN);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 実装から呼ばれる口（protected のメソッドへ渡す）。 */
    private final class Hooks implements ScreenHooks {
        @Override public Screen screen() { return AbstractEnderScreen.this; }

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
