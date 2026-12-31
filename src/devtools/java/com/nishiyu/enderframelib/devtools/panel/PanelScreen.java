package com.nishiyu.enderframelib.devtools.panel;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 画面を開かずにパネルを出したとき（世界の中）の、見えない画面: カーソルを自由にするだけで、ゲームは止めない。 */
final class PanelScreen extends Screen {
    private final Runnable closed;

    /** @param closed Esc で閉じた後に呼ぶ */
    PanelScreen(Runnable closed) {
        super(Component.translatable("enderframelib_devtools.panel.title"));
        this.closed = closed;
    }

    /** 何も描かない: 世界と HUD をそのまま見せる（パネルは、一番手前の層に描く）。 */
    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void onClose() {
        super.onClose();
        closed.run();
    }

    @Override public boolean isPauseScreen() { return false; }
}
