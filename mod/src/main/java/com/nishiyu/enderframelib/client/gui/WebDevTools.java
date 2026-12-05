package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.ElementInspector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.common.EngineView;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;

/**
 * F12 の DevTools のインスペクタ。点の下の要素を調べるのは論理のスレッド（{@link #inspect}。DOM と箱を読む）で、描画の側は調べた結果
 * （{@link Inspection}）を描くだけ（M3f-9b）。
 */
public class WebDevTools {
    /** 調べた要素の箱（CSS px）と、カードに出す行。 */
    public record Inspection(int x, int y, int w, int h, List<String> lines) {}

    /** 点の下の要素を調べる（論理のスレッド。要素が無い・{@code <html>}・大きさが 0 なら null）。 */
    public static Inspection inspect(EngineView view, int webX, int webY) {
        if (view == null || view.scene() == null) return null;
        HtmlNode domNode = ElementInspector.pick(view, webX, webY);
        if (domNode == null || "html".equalsIgnoreCase(domNode.tag)) return null;
        ElementInspector.Info info = ElementInspector.inspect(view, domNode);
        if (info == null) return null;
        int x = Math.round(info.x()), y = Math.round(info.y());
        int w = Math.round(info.w()), h = Math.round(info.h());
        if (w <= 0 || h <= 0) return null;
        List<String> infoLines = new ArrayList<>();
        String tagLabel = "<" + domNode.tag + ">";
        String idLabel = !domNode.key().isEmpty() ? "#" + domNode.key() : "";
        String clsLabel = !domNode.getClasses().isEmpty() ? "." + String.join(".", domNode.getClasses()) : "";
        infoLines.add("§b" + tagLabel + " §e" + idLabel + "§a" + clsLabel);
        infoLines.add("§7Rect: §f" + w + "x" + h + " §7at (" + x + ", " + y + ")");
        if (domNode.hasAttribute("data-model")) infoLines.add("§ddata-model: §f" + domNode.getAttribute("data-model"));
        if (domNode.hasAttribute("data-bind")) infoLines.add("§ddata-bind: §f" + domNode.getAttribute("data-bind"));
        if (domNode.hasAttribute("data-slot")) infoLines.add("§6data-slot: §f#" + domNode.getAttribute("data-slot"));
        if (domNode.hasAttribute("onclick")) infoLines.add("§conclick: §f" + domNode.getAttribute("onclick"));
        return new Inspection(x, y, w, h, List.copyOf(infoLines));
    }

    /** 帯と、調べた要素の枠とカードを描く（描画の側。{@code inspection} が null なら帯だけ）。 */
    public static void renderInspector(
            GuiGraphics guiGraphics, Font font,
            int webX, int webY, int virtualWidth, int virtualHeight,
            Inspection inspection
    ) {
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 350f); // 面の上の飾りの奥行き: 選択欄 300 < ドラッグ 320 < DevTools 350

        String banner = " [F12] EnderFrame DevTools | [F5] Hot Reload | [Tab/Arrows] Focus | Viewport: "
                + virtualWidth + "x" + virtualHeight + " | Mouse: (" + webX + ", " + webY + ") ";
        guiGraphics.fill(0, 0, font.width(banner) + 8, 13, 0xDD11111B);
        guiGraphics.drawString(font, banner, 4, 2, 0xFFA6E3A1, false);

        if (inspection != null) {
            int x = inspection.x(), y = inspection.y(), w = inspection.w(), h = inspection.h();
            guiGraphics.renderOutline(x, y, w, h, 0xFF89B4FA);
            List<String> infoLines = inspection.lines();
            int cardW = 0;
            for (String line : infoLines) cardW = Math.max(cardW, font.width(line) + 10);
            int cardH = infoLines.size() * 11 + 6;
            int cardX = Math.clamp(x, 4, Math.max(4, virtualWidth - cardW - 4));
            int cardY = (y - cardH - 4 >= 16) ? (y - cardH - 4) : Math.min(virtualHeight - cardH - 4, y + h + 4);

            guiGraphics.fill(cardX - 1, cardY - 1, cardX + cardW + 1, cardY + cardH + 1, 0xFF89B4FA);
            guiGraphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xEE181825);
            for (int i = 0; i < infoLines.size(); i++) {
                guiGraphics.drawString(font, infoLines.get(i), cardX + 5, cardY + 4 + i * 11, 0xFFFFFFFF, false);
            }
        }

        pose.popPose();
    }
}
