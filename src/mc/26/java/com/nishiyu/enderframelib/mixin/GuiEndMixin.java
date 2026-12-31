package com.nishiyu.enderframelib.mixin;

import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.loader.client.TopLayer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1 フレームの GUI の全てを集め終えたことを知らせる（{@link TopLayer}）。Minecraft は、最後に 1 度だけカーソルの形を決める。 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiEndMixin {
    @Inject(method = "applyCursor", at = @At("HEAD"))
    private void enderframelib$aboveEverything(Window window, CallbackInfo info) { TopLayer.collecting((GuiGraphicsExtractor) (Object) this); }
}
