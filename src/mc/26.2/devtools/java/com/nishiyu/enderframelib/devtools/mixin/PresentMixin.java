package com.nishiyu.enderframelib.devtools.mixin;

import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1 フレームの終わりに、ゲームの絵を窓へコピーしたことを知らせる（{@link SharedWindow#presented}）。 */
@Mixin(Minecraft.class)
public abstract class PresentMixin {
    @Shadow
    @Final
    private Window window;

    @Inject(method = "renderFrame", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"))
    private void enderframelib$presented(boolean inGame, CallbackInfo info) { SharedWindow.presented(window); }
}
