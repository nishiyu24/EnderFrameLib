package com.nishiyu.enderframelib.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** ページのコンテナの画面で、光る枠と手に持ったアイテムをページの倍率で描き、枠を同じ所で当てる（EF7-4）。ほかの画面には何もしない。 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {
    @Shadow protected @Nullable Slot hoveredSlot;

    @ModifyReturnValue(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z", at = @At("RETURN"))
    private boolean enderframelib$overTheSlotOnThePage(boolean original, Slot slot, double x, double y) {
        return (Object) this instanceof AbstractEnderContainerScreen<?> screen ? screen.support().overSlot(slot, x, y) : original;
    }

    @WrapMethod(method = {"extractSlotHighlightBack", "extractSlotHighlightFront"})
    private void enderframelib$highlightOnThePage(GuiGraphicsExtractor graphics, Operation<Void> original) {
        if (hoveredSlot != null && (Object) this instanceof AbstractEnderContainerScreen<?> screen) {
            screen.support().drawSlot(graphics, hoveredSlot, () -> original.call(graphics));
        } else {
            original.call(graphics);
        }
    }

    @WrapMethod(method = "extractFloatingItem")
    private void enderframelib$carriedAsLargeAsInTheSlots(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, @Nullable String text, Operation<Void> original) {
        if ((Object) this instanceof AbstractEnderContainerScreen<?> screen) {
            screen.support().drawCarried(graphics, x, y, () -> original.call(graphics, stack, x, y, text));
        } else {
            original.call(graphics, stack, x, y, text);
        }
    }
}
