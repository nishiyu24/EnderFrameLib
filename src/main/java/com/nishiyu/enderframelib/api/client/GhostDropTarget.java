package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.FluidAmount;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.ApiStatus;

import java.util.function.BiConsumer;

/**
 * An element of a container screen that takes ingredients dragged from a recipe viewer
 * ({@link AbstractEnderContainerScreen#getGhostTargets}).
 *
 * @param elementId     the id of the element
 * @param screenBounds  its box in GUI coordinates
 * @param onDropHandler receives the element id and the ingredient
 */
@ApiStatus.AvailableSince("2.0")
public record GhostDropTarget(String elementId, Rect2i screenBounds, BiConsumer<String, Object> onDropHandler) {

    /** Drops an {@code ItemStack} or a {@link FluidAmount} on the element. */
    public void accept(Object ingredient) {
        onDropHandler.accept(elementId, ingredient);
    }
}
