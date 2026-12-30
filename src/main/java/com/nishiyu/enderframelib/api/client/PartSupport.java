package com.nishiyu.enderframelib.api.client;

import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.ApiStatus;

/**
 * The page behind one {@link EnderPageWidget}, as the widget sees it: what differs from a page that is the whole screen. The implementation is
 * outside {@code api}, so nothing here is for other mods. Positions are GUI units.
 */
@ApiStatus.Internal
public interface PartSupport {
    ScreenSupport page();

    /** Draws one frame where the widget is now. The first call reads the page, and so does a call after the page was closed. */
    void draw(GuiGraphics graphics, int mouseX, int mouseY);

    /** Whether the page has something at this position, or holds a mouse button that was pressed on it. */
    boolean covers(double x, double y);

    boolean mousePressed(double x, double y, int button);

    /** Does nothing for a button that was not pressed on the page, or whose release the page has seen. */
    boolean mouseReleased(double x, double y, int button);

    /** The Tab key moves inside the page, and is not used when it would leave the page. */
    boolean keyPressed(int keyCode, int scanCode, int modifiers);

    /** Whether the Tab key can stop in the page. */
    boolean focusable();

    /** The screen gave the widget the focus or took it away. */
    void focusChanged(boolean before, boolean now);
}
