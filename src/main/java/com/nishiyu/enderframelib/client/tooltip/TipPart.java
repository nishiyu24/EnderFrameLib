package com.nishiyu.enderframelib.client.tooltip;

import com.nishiyu.enderframelib.client.renderer.PageCanvas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import org.jetbrains.annotations.Nullable;

/**
 * Minecraft のツールチップの部品としてのページ。中に足すページはここで描き、丸ごとのページは {@link ItemTooltips} がツールチップの代わりに描く。ページを出せない
 * フレームでは、場所を取らない。
 */
final class TipPart implements ClientTooltipComponent {
    private final TipContent content;
    /** このフレームで描くページ（{@link ItemTooltips} が決める。出さなければ null）。 */
    @Nullable TipPage page;

    TipPart(TipContent content) { this.content = content; }

    TipContent content() { return content; }

    private boolean inside() { return page != null && !content.page().whole(); }

    @Override
    public int getHeight() { return inside() ? page.height() : 0; }

    @Override
    public int getWidth(Font font) { return inside() ? page.width() : 0; }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
        if (inside()) page.draw(PageCanvas.gui(graphics), x, y);
    }

    /** 丸ごとのページを、画面と持っているアイテムより手前に描く（26 のツールチップは、画面を描き終えた後の番で描くので、奥行きは要らない）。 */
    void drawWhole(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0f, 0f, 400f); // Minecraft のツールチップと同じ
        page.draw(PageCanvas.gui(graphics), x, y);
        graphics.pose().popPose();
    }
}
