package com.nishiyu.enderframelib.api.client;

import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * A page on a part of a screen. Add it to a screen of your own with {@code addRenderableWidget}, or to a screen of Minecraft or of another mod
 * when that screen has made its own widgets:
 *
 * <pre>{@code
 * NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> {
 *     if (!(event.getScreen() instanceof InventoryScreen screen)) return;
 *     event.addListener(new EnderPageWidget(screen, "mymod:goals", screen.getGuiLeft() - 104, screen.getGuiTop(), 100, 120, GOALS) {
 *         @Override protected void registerWebActions() {
 *             onAction("next", () -> state().set("goal", goals.next()));     // <button onclick="next">
 *         }
 *     });
 * });
 * }</pre>
 *
 * <p>The page is as large as the widget, and one CSS pixel is one GUI unit. Where the page has no element, the mouse reaches what is behind it.
 * Nothing is drawn outside the widget, so the list of a {@code <select>} and the text of a {@code title} are cut off at its edge.</p>
 *
 * <p>Minecraft makes the widgets of a screen again when the window changes its size. A widget with the same session id shows the page that is
 * already there, with the typed text and the scroll position; so use a fixed id, and a different one for each widget on the screen. The page is
 * closed with the menu of the screen, or a few seconds after the player can no longer come back to the screen.</p>
 */
@ApiStatus.AvailableSince("2.0")
public class EnderPageWidget extends AbstractWidget implements EnderScreen {
    private final PartSupport part;

    /** A page whose HTML comes from {@link #buildInitialHtml} or {@link #setHtmlResource}. */
    public EnderPageWidget(Screen screen, String sessionId, int x, int y, int width, int height) {
        super(x, y, width, height, Component.empty());
        this.part = ClientSupport.get().part(this, new Hooks(screen), sessionId);
    }

    /** A page read from {@code htmlResource}. */
    public EnderPageWidget(Screen screen, String sessionId, int x, int y, int width, int height, ResourceLocation htmlResource) {
        this(screen, sessionId, x, y, width, height);
        setHtmlResource(htmlResource);
    }

    @ApiStatus.Internal
    @Override
    public final ScreenSupport support() {
        return part.page();
    }

    @ApiStatus.Internal
    public final PartSupport part() {
        return part;
    }

    // ------------------------------------------------------------------ the page

    /** The HTML of the page, or {@code null} to use {@link #setHtmlResource}. */
    protected @Nullable String buildInitialHtml() {
        return null;
    }

    /** Reads the page from the resource packs. A page that is already shown changes with {@link #reloadWebUI}. */
    protected final void setHtmlResource(@Nullable ResourceLocation location) {
        support().setHtmlResource(location);
    }

    /** Reads the page again. Typed text and scroll positions are lost. */
    public void reloadWebUI() {
        support().load(true);
    }

    /** Closes the page at once, for a widget that was taken off the screen. It is read again if the widget is drawn again. */
    public final void closeWebUI() {
        support().close();
    }

    // ------------------------------------------------------------------ actions and events

    /** Registers actions with {@link #onAction}, and values with {@link #state}. Called each time the page is read. */
    protected void registerWebActions() {}

    /** Runs {@code handler} for {@code onclick="actionName"}. */
    protected final void onAction(String actionName, Runnable handler) {
        support().onAction(actionName, handler);
    }

    /** Runs {@code handler} for every action that starts with {@code prefix}, with the rest of the action. */
    protected final void onActionPrefix(String prefix, Consumer<String> handler) {
        support().onActionPrefix(prefix, handler);
    }

    /** An action was clicked. Called for the actions of {@link #onAction} too. */
    protected void onWebAction(String action, ElementHandle clickedElement, int mouseButton) {}

    /** The player changed the value of a field. */
    protected void onWebInputChanged(String elementId, String newText) {}

    /** The player pressed Enter in a field. */
    protected void onWebInputSubmitted(String elementId, String text) {}

    /** The player dropped a {@code draggable} element on another. {@code dropAction} is the {@code ondrop} of the target. */
    protected void onWebDrop(String draggedId, String dropTargetId, String dropAction) {}

    // ------------------------------------------------------------------ Minecraft

    @Override
    protected void renderWidget(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        part.draw(guiGraphics, mouseX, mouseY);
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return super.isMouseOver(mouseX, mouseY) && part.covers(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return isMouseOver(mouseX, mouseY) && part.mousePressed(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return support().mouseDragged(support().toWebX(mouseX), support().toWebY(mouseY));
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return part.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return support().mouseScrolled(support().toWebX(mouseX), support().toWebY(mouseY), scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return part.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return support().keyReleased(keyCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return support().charTyped(codePoint, modifiers);
    }

    @Override
    public @Nullable ComponentPath nextFocusPath(@NotNull FocusNavigationEvent event) {
        ComponentPath path = super.nextFocusPath(event);
        return path != null && part.focusable() ? path : null;
    }

    @Override
    public void setFocused(boolean focused) {
        boolean before = isFocused();
        super.setFocused(focused);
        part.focusChanged(before, focused);
    }

    /** The narrator reads the focused element of the page. Without one, it reads the message of the widget or the {@code <title>} of the page. */
    @Override
    protected void updateWidgetNarration(@NotNull NarrationElementOutput output) {
        if (support().narrate(output)) return;
        String title = getMessage().getString().isEmpty() ? support().pageTitle() : getMessage().getString();
        if (title != null && !title.isEmpty()) output.add(NarratedElementType.TITLE, Component.literal(title));
    }

    /** 実装から呼ばれる口（protected のメソッドへ渡す）。 */
    private final class Hooks implements ScreenHooks {
        private final Screen screen;

        Hooks(Screen screen) { this.screen = screen; }

        @Override public Screen screen() { return screen; }

        @Override public @Nullable String html() { return buildInitialHtml(); }

        @Override public void registerActions() { registerWebActions(); }

        @Override public void layout() {} // 置く所は、描くたびに部品から読む（PagePart）

        @Override public void reload() { reloadWebUI(); }

        @Override public void action(String action, ElementHandle clicked, int mouseButton) { onWebAction(action, clicked, mouseButton); }

        @Override public void inputChanged(String elementId, String text) { onWebInputChanged(elementId, text); }

        @Override public void inputSubmitted(String elementId, String text) { onWebInputSubmitted(elementId, text); }

        @Override public void dropped(String draggedId, String targetId, String action) { onWebDrop(draggedId, targetId, action); }
    }
}
