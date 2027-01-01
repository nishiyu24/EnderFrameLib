package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import io.github.bulixengine.web.Window;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * What every screen, and every part of a screen, that shows a page can do. Extend {@link AbstractEnderScreen},
 * {@link AbstractEnderContainerScreen} for a screen with a menu, or {@link EnderPageWidget} for a page on a part of another
 * screen; do not implement this interface.
 *
 * <p>The page runs on its own logic thread. Every method here is called on the Minecraft thread; the ones that change
 * the page hand the change over, in the order they were called. They do nothing while the page is closed, or when there
 * is no element with the given id.</p>
 */
@ApiStatus.AvailableSince("2.0")
@ApiStatus.NonExtendable
public interface EnderScreen {

    /** The connection to the implementation. */
    @ApiStatus.Internal
    ScreenSupport support();

    /** The id of the session that shows the page. */
    default String getWebSessionId() {
        return support().sessionId();
    }

    /** The values that the page shows with {@code data-bind}, {@code data-model}, {@code data-if} and {@code data-for}. */
    default ScreenState state() {
        return support().state();
    }

    // ------------------------------------------------------------------ actions

    /** Sends an action without a value to the server. */
    default void sendServerAction(String actionName) {
        sendServerAction(actionName, "");
    }

    /** Sends an action to the server, as {@code onclick="server:name"} does. */
    default void sendServerAction(String actionName, @Nullable Object value) {
        support().sendServerAction(actionName, value);
    }

    // ------------------------------------------------------------------ where the page is

    /** The width of the page in CSS pixels. */
    default int getVirtualWidth() {
        return support().width();
    }

    /** The height of the page in CSS pixels. */
    default int getVirtualHeight() {
        return support().height();
    }

    /** How many GUI units one CSS pixel covers. */
    default float getGuiScaleFactor() {
        return support().scale();
    }

    /** The area of the page in GUI coordinates. */
    default Rect2i getWebViewportBounds() {
        return support().bounds();
    }

    /** Converts a rectangle on the page (CSS pixels) to GUI coordinates. */
    default Rect2i toScreenRect(int webX, int webY, int webW, int webH) {
        return support().toScreenRect(webX, webY, webW, webH);
    }

    /**
     * The box of an element in CSS pixels, as it is in the last frame of the page. A change to the page counts from the next frame.
     *
     * @return the box, or {@code null} when there is no such element or the page has not been read yet
     */
    default @Nullable DOMRect elementBounds(String id) {
        return support().elementBounds(id);
    }

    // ------------------------------------------------------------------ the DOM

    /** Runs {@code task} with the window of the page on the page's logic thread, where the DOM may be read and changed. */
    default void onView(Consumer<Window> task) {
        support().onView(task);
    }

    /** Replaces the text of an element. */
    default void setElementText(String id, @Nullable String text) {
        onElement(id, el -> el.setTextContent(text));
    }

    /** Replaces the content of an element with {@code html}. Do not pass text from players: it is read as HTML. */
    default void setInnerHtml(String id, String html) {
        onElement(id, el -> el.setInnerHTML(html));
    }

    /** Sets one CSS property in the {@code style} of an element. */
    default void setStyle(String id, String property, String value) {
        onElement(id, el -> el.getStyle().setProperty(property, value));
    }

    default void setAttribute(String id, String attribute, String value) {
        onElement(id, el -> el.setAttribute(attribute, value));
    }

    default void addClass(String id, String cls) {
        onElement(id, el -> el.getClassList().add(cls));
    }

    default void removeClass(String id, String cls) {
        onElement(id, el -> el.getClassList().remove(cls));
    }

    /** Adds the class when {@code enable} is true, removes it otherwise. */
    default void toggleClass(String id, String cls, boolean enable) {
        if (enable) addClass(id, cls);
        else removeClass(id, cls);
    }

    // ------------------------------------------------------------------ fields

    /** Sets the value of an {@code <input>}, {@code <textarea>} or {@code <select>}. */
    default void setInputValue(String id, @Nullable String value) {
        String text = value != null ? value : "";
        onElement(id, el -> setFieldValue(el, text));
    }

    /** Same as {@link #setInputValue}, with Windows line breaks turned into {@code \n}. */
    default void setTextareaValue(String id, @Nullable String value) {
        setInputValue(id, value != null ? value.replace("\r\n", "\n") : "");
    }

    /**
     * The value of a field now, for display and quick checks. While the page is busy this is the last known
     * value, without input that is still queued; use {@link #readInputValue} before saving or sending.
     *
     * @return the value, {@code ""} for an empty field, or {@code null} when there is nothing to read
     *         (no such element, the page has not loaded yet, or the session is closed)
     */
    default @Nullable String getInputValue(String id) {
        return support().inputValue(id);
    }

    /** Same as {@link #getInputValue}. */
    default @Nullable String getTextareaValue(String id) {
        return getInputValue(id);
    }

    /**
     * Reads a field after all input and changes requested so far have been applied, and passes the value to
     * {@code receiver} on the Minecraft thread. It is called exactly once, usually not before this method
     * returns, with {@code null} when there is no such element or the session was closed first.
     */
    default void readInputValue(String id, Consumer<@Nullable String> receiver) {
        support().readInputValue(id, receiver);
    }

    /** Sets the value of a field and moves the keyboard focus to it. */
    default void focusWebInput(String id, @Nullable String value) {
        String text = value != null ? value : "";
        onElement(id, el -> {
            setFieldValue(el, text);
            el.focus();
        });
    }

    /** Takes the keyboard focus away from the page. */
    default void unfocusWebInput() {
        onView(window -> {
            Element active = window.getDocument().getActiveElement();
            if (active != null) active.blur();
        });
    }

    // ------------------------------------------------------------------ drawing

    /** Draws on the {@code <canvas>} with this id. */
    default Canvas2DContext getCanvas(String canvasId) {
        return support().canvas(canvasId);
    }

    /** The blocks shown by the {@code <mc-scene>} with this id. */
    default BlockScene getScene(String sceneId) {
        return support().scene(sceneId);
    }

    /**
     * Sets where the creature in the {@code <mc-entity>} with this id looks, how big it is and whether it moves. {@code null} lets it
     * turn again. It is kept when the screen is closed and shown again.
     */
    default void setEntityPose(String id, @Nullable EntityPose pose) {
        support().entityPose(id, pose);
    }

    /**
     * Lets elements of the page be moved, open a menu, show a tooltip or pick a colour. One kind of control for the same elements is
     * replaced. Call it in {@code init()} or later; it is kept when the screen is closed and shown again.
     */
    default void addControl(PageControl control) {
        support().addControl(control);
    }

    /** Takes away what {@link #addControl} added for the same kind and the same elements. */
    default void removeControl(PageControl control) {
        support().removeControl(control);
    }

    /**
     * Lets the player choose a file of this computer in a screen of its own, and passes its name and what is in it to {@code receiver}, on the
     * Minecraft thread and after this page is shown again. Nothing is called when the player does not choose one.
     *
     * <p>Only a page that is a file of a mod, of a resource pack of the player or of the {@code enderframelib} folder can ask. The page never
     * sees which files there are, or where they are.</p>
     *
     * @return {@code false} when this page cannot ask: it came from the server, or from HTML written in Java
     */
    default boolean chooseFile(FileChoice choice, Consumer<ChosenFile> receiver) {
        return support().chooseFile(choice, receiver);
    }

    private void onElement(String id, Consumer<Element> task) {
        onView(window -> {
            Document document = window.getDocument();
            Element el = id == null || id.isEmpty() ? null : document.getElementById(id);
            if (el != null) task.accept(el);
        });
    }

    private static void setFieldValue(Element el, String value) {
        if (el instanceof HTMLInputElement input) input.setValue(value);
        else if (el instanceof HTMLTextAreaElement area) area.setValue(value);
        else if (el instanceof HTMLSelectElement select) select.setValue(value);
        else el.setAttribute("value", value);
    }
}
