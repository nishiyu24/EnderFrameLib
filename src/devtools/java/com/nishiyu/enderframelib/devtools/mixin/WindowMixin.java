package com.nishiyu.enderframelib.devtools.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import com.nishiyu.enderframelib.devtools.window.WindowSide;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 右の側を貸している間、窓の幅を聞かれたら、ゲームの分だけを答える（{@link SharedWindow}）。覚えている本当の幅には触らない: 触ると、全画面から戻ったときに
 * 窓そのものが縮む。
 */
@Mixin(Window.class)
public abstract class WindowMixin implements SharedWindow {
    @Shadow
    private int width;
    @Shadow
    private int framebufferWidth;
    @Unique
    private @Nullable WindowSide enderframelib$side;

    @Override public @Nullable WindowSide enderframelib$side() { return enderframelib$side; }

    @Override public void enderframelib$side(@Nullable WindowSide side) { enderframelib$side = side; }

    @Override public int enderframelib$pixels() { return framebufferWidth; }

    @Override public int enderframelib$units() { return width; }

    @ModifyExpressionValue(method = {"getWidth", "calculateScale", "setGuiScale"},
            at = @At(value = "FIELD", target = "Lcom/mojang/blaze3d/platform/Window;framebufferWidth:I", opcode = Opcodes.GETFIELD))
    private int enderframelib$gamePixels(int pixels) { return enderframelib$side == null ? pixels : enderframelib$side.gameWidth(pixels); }

    /** カーソルの場所は、この幅との比で GUI の座標になる。右の側のカーソルは、ゲームの幅を越えた座標になる。 */
    @ModifyExpressionValue(method = "getScreenWidth", at = @At(value = "FIELD", target = "Lcom/mojang/blaze3d/platform/Window;width:I", opcode = Opcodes.GETFIELD))
    private int enderframelib$gameUnits(int units) {
        return enderframelib$side == null || framebufferWidth <= 0 ? units : Math.max(1, (int) Math.round((double) units * enderframelib$side.gameWidth(framebufferWidth) / framebufferWidth));
    }

    /** 窓の大きさが変わったかは、本当の幅で比べる（新しい幅が、ゲームの分とちょうど同じことがある）。 */
    @ModifyExpressionValue(method = "onFramebufferResize", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I"))
    private int enderframelib$wholePixels(int game) { return framebufferWidth; }
}
