package com.nishiyu.enderframelib.loader.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 画面を描く段の知らせ。26 では、アイテムの枠のある画面の分を、Minecraft ではなく画面が出す。 */
public final class ScreenLayers {
    private ScreenLayers() {}

    /** ほかの MOD が画面の上に描く段（JEI の一覧など）。マウスは窓の座標。 */
    public static void foreground(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        NeoForge.EVENT_BUS.post(new ScreenEvent.Render.Foreground(screen, graphics, mouseX, mouseY, partialTick));
    }
}
