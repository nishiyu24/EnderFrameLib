package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.gui.GuiGraphics;

/** GPU を詰まらせる重し（計測。{@code PerfMeter}）。 */
public final class GpuLoad {
    private GpuLoad() {}

    /** 窓いっぱいの、ほとんど透けた四角を {@code count} 枚重ねる。 */
    public static void draw(GuiGraphics g, int count) {
        g.flush();
        for (int i = 0; i < count; i++) g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x02000000);
        g.flush();
    }
}
