package com.nishiyu.enderframelib.api.client;

import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** What the implementation calls on a screen: the {@code protected} methods of the two base classes, on the Minecraft thread. */
@ApiStatus.Internal
public interface ScreenHooks {
    Screen screen();

    /** {@code buildInitialHtml} */
    @Nullable String html();

    /** {@code registerWebActions} */
    void registerActions();

    /** {@code updateViewportTransform} */
    void layout();

    /** {@code reloadWebUI} */
    void reload();

    /** {@code onWebAction} */
    void action(String action, ElementHandle clicked, int mouseButton);

    /** {@code onWebInputChanged} */
    void inputChanged(String elementId, String text);

    /** {@code onWebInputSubmitted} */
    void inputSubmitted(String elementId, String text);

    /** {@code onWebDrop} */
    void dropped(String draggedId, String targetId, String action);
}
