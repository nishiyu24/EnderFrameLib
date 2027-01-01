package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The page behind one screen, as the two base classes see it. The implementation is outside {@code api}, so nothing here
 * is for other mods. Positions named {@code webX} and {@code webY} are CSS pixels on the page.
 */
@ApiStatus.Internal
public interface ScreenSupport {

    /** Whether a screen that is no longer shown will be shown again. */
    enum Comeback {
        /** It will (the menu of a container is still open). The page waits for it. */
        EXPECTED,
        /** Not known. The page waits while the player can still go back to it, and a little longer. */
        UNKNOWN,
        /** It will not. The page is closed at once. */
        NEVER;

        /** For a screen with this menu: it comes back while its own menu is still open (another screen, like a recipe of JEI, covers it). */
        public static Comeback of(AbstractContainerMenu menu) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null) return NEVER;
            if (menu == mc.player.inventoryMenu) return UNKNOWN; // 持ち物のメニューは閉じることが無い
            return menu == mc.player.containerMenu ? EXPECTED : NEVER;
        }
    }

    String sessionId();

    ScreenState state();

    // ---- placement

    /** Places the page on a screen of this size (GUI units). */
    void fit(int screenWidth, int screenHeight);

    void setMarginRatio(float ratio);

    /** Lets the player zoom the page. Without this it keeps its size. A page on a part of a screen is never zoomed. */
    void allowZoom();

    /** Whether the page fills the window without a margin, so that nothing behind it can be seen. */
    boolean coversScreen();

    int width();

    int height();

    float scale();

    float offsetX();

    float offsetY();

    double toWebX(double mouseX);

    double toWebY(double mouseY);

    Rect2i toScreenRect(int webX, int webY, int webW, int webH);

    Rect2i bounds();

    // ---- the page

    void setHtmlResource(@Nullable ResourceLocation location);

    /** Reads the page, or shows the one that is already there unless {@code force} is set. */
    void load(boolean force);

    /** Changes only the size of a page that has been read. Returns false when there is none. */
    boolean resize();

    void onView(Consumer<Window> task);

    @Nullable DOMRect elementBounds(String id);

    @Nullable String inputValue(String id);

    void readInputValue(String id, Consumer<@Nullable String> receiver);

    Canvas2DContext canvas(String id);

    BlockScene scene(String id);

    void entityPose(String id, @Nullable EntityPose pose);

    void addControl(PageControl control);

    void removeControl(PageControl control);

    boolean chooseFile(FileChoice choice, Consumer<ChosenFile> receiver);

    void onAction(String action, Runnable handler);

    void onActionPrefix(String prefix, Consumer<String> handler);

    void sendServerAction(String action, @Nullable Object value);

    // ---- one frame

    /** Writes the values to the page before it is drawn, and asks the server for a page that has not arrived. */
    void beforeFrame();

    void hover(double webX, double webY);

    void draw(GuiGraphics graphics, Font font, double webX, double webY);

    /** Minecraft's tooltip for the picture of an item under the mouse ({@code <img src="item:…">} without a {@code title}). */
    void drawTooltip(GuiGraphics graphics, Font font, int mouseX, int mouseY);

    // ---- the narrator

    /** Gives the focused element of the page to the narrator. Returns false when there is none. */
    boolean narrate(NarrationElementOutput output);

    /** The {@code <title>} of the page, empty when it has none. Null until the page is there, and while the narrator is off. */
    @Nullable String pageTitle();

    // ---- input: each returns whether the page used it

    boolean mousePressed(double webX, double webY, int button);

    boolean mouseDragged(double webX, double webY);

    void mouseReleased(double webX, double webY, int button);

    boolean mouseScrolled(double webX, double webY, double scrollX, double scrollY);

    boolean keyPressed(int keyCode, int scanCode, int modifiers);

    boolean keyReleased(int keyCode, int modifiers);

    boolean charTyped(char codePoint, int modifiers);

    /** Whether the player is typing in a text field of the page. */
    boolean editing();

    /** Files dropped from the operating system at the mouse. */
    void dropFiles(List<Path> paths);

    /** The next release of the mouse is not a click: the screen used the press for a drag of its own. */
    void suppressNextClick();

    /** The mouse on the page, before it is rounded to GUI units. */
    double[] mouse();

    // ---- life

    void removed(Supplier<Comeback> comeback);

    void close();

    // ---- containers

    /** Moves the slots of the menu to the {@code data-slot} elements. */
    void placeSlots(AbstractContainerMenu menu);

    void moveSlot(Slot slot, int webX, int webY);

    /** Whether a GUI position is on the item of a slot. */
    boolean overSlot(Slot slot, double mouseX, double mouseY);

    /** Draws a slot in the size it has on the page. {@code draw} draws it at {@code slot.x} and {@code slot.y}, 16 by 16. */
    void drawSlot(GuiGraphics graphics, Slot slot, Runnable draw);

    /** Draws an item that is carried in the size of the items in the slots. {@code draw} draws it at {@code x} and {@code y}, 16 by 16. */
    void drawCarried(GuiGraphics graphics, int x, int y, Runnable draw);

    List<Rect2i> exclusionZones();

    List<GhostDropTarget> ghostTargets(BiConsumer<String, Object> onDrop);

    @Nullable Object ingredientAt(double webX, double webY);

    /** Writes a dropped ingredient to the page and tells the server. */
    void ghostDropped(String elementId, boolean fluid, String resourceId);
}
