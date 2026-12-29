package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** 今映っているものの写し。 */
public final class Picture {
    private Picture() {}

    /** 描画のスレッドで撮る（使い終わったら閉じる）。 */
    public static NativeImage take() { return Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget()); }

    /** 画素の色（下の位から赤・緑・青・不透明度）。 */
    public static int abgr(NativeImage image, int x, int y) { return image.getPixelRGBA(x, y); }
}
