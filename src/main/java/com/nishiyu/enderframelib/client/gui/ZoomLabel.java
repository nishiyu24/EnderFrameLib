package com.nishiyu.enderframelib.client.gui;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;

/** 拡大率を変えたとき、今の値（{@code 125%}）をページの右上に少しの間だけ出す（EF14-4）。 */
final class ZoomLabel {
    private static final long SHOWN_MS = 1200;
    private static final int GROUND = 0xD0101418, TEXT = 0xFFFFFFFF, PAD = 4;

    private String text = "";
    private long until;

    void show(int percent) {
        text = percent + "%";
        until = Util.getMillis() + SHOWN_MS;
    }

    void draw(GuiGraphics graphics, Font font, Rect2i page) {
        if (Util.getMillis() >= until) return;
        int right = Math.min(page.getX() + page.getWidth(), graphics.guiWidth()) - PAD, top = page.getY() + PAD, left = right - font.width(text) - 2 * PAD;
        graphics.fill(left, top, right, top + font.lineHeight + 2 * PAD - 1, GROUND);
        graphics.drawString(font, text, left + PAD, top + PAD, TEXT, false);
    }
}
