package com.nishiyu.enderframelib.mixin;

import com.nishiyu.enderframelib.client.gui.PageTyping;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ページの欄に打つキーを、誰よりも先にページへ渡す（{@link PageTyping}）。EMI も同じ所でキーを取るので、先に差し込む（{@code priority}）。 */
@Mixin(value = KeyboardHandler.class, priority = 500)
public abstract class KeyboardHandlerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "keyPress", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;wrapScreenError(Ljava/lang/Runnable;Ljava/lang/String;Ljava/lang/String;)V"))
    private void enderframelib$typeIntoThePage(long window, int key, int scanCode, int action, int modifiers, CallbackInfo info) {
        Screen screen = minecraft.screen;
        if (screen != null && action != GLFW.GLFW_RELEASE && PageTyping.take(new KeyPress(screen, key, scanCode, modifiers))) info.cancel();
    }
}
