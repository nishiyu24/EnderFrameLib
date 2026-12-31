package com.nishiyu.enderframelib.devtools.panel;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 画面を開かずにパネルを出したとき（ワールドの中）の、見えない画面: カーソルを自由にするだけで、ゲームは止めない。閉じると遊ぶのに戻り、パネルは残る。 */
final class PanelScreen extends Screen {
    PanelScreen() { super(Component.translatable("enderframelib_devtools.panel.title")); }

    /** 何も描かない: ワールドと HUD をそのまま見せる（パネルは、一番手前の層に描く）。 */
    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}

    @Override public boolean isPauseScreen() { return false; }
}
