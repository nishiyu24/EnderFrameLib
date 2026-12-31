package com.nishiyu.enderframelib.mixin;

import com.nishiyu.enderframelib.client.gui.PageTyping;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ページの欄に打つキーを、誰よりも先にページへ渡す（1.21.1 の同じ名前の差し込みの、26 での形。押したときと、くり返しのときだけ通る所に差し込む）。 */
@Mixin(value = KeyboardHandler.class, priority = 500)
public abstract class KeyboardHandlerMixin {

    @Inject(method = "keyPress", cancellable = true, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;afterKeyboardAction()V"))
    private void enderframelib$typeIntoThePage(long window, int action, KeyEvent event, CallbackInfo info) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen != null && PageTyping.take(new KeyPress(screen, event))) info.cancel();
    }
}
