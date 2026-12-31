package com.nishiyu.enderframelib.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** ページのコンテナの画面で、枠のアイテム・光る枠・手に持ったアイテムをページの倍率で描き、同じ所で当てる（EF7-4）。ほかの画面には何もしない。 */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {

    @ModifyReturnValue(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z", at = @At("RETURN"))
    private boolean enderframelib$overTheSlotOnThePage(boolean original, Slot slot, double x, double y) {
        return (Object) this instanceof AbstractEnderContainerScreen<?> screen ? screen.support().overSlot(slot, x, y) : original;
    }

    @WrapMethod(method = "renderSlotHighlight(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/inventory/Slot;IIF)V")
    private void enderframelib$highlightOnThePage(GuiGraphics graphics, Slot slot, int mouseX, int mouseY, float partialTick, Operation<Void> original) {
        if ((Object) this instanceof AbstractEnderContainerScreen<?> screen) {
            screen.support().drawSlot(graphics, slot, () -> original.call(graphics, slot, mouseX, mouseY, partialTick));
        } else {
            original.call(graphics, slot, mouseX, mouseY, partialTick);
        }
    }

    @WrapMethod(method = "renderFloatingItem")
    private void enderframelib$carriedAsLargeAsInTheSlots(GuiGraphics graphics, ItemStack stack, int x, int y, String text, Operation<Void> original) {
        if ((Object) this instanceof AbstractEnderContainerScreen<?> screen) {
            screen.support().drawCarried(graphics, x, y, () -> original.call(graphics, stack, x, y, text));
        } else {
            original.call(graphics, stack, x, y, text);
        }
    }
}
