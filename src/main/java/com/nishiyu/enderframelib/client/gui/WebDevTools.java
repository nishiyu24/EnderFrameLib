package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.SessionContext;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.bulixengine.web.Element;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * F12 の DevTools のインスペクタ。点の下の要素と箱は描いたフレームから、要素の名前と属性は、論理の側が文書から写した答えから読む（EF3-11）。
 */
public class WebDevTools {
    /** 調べた要素の箱（CSS px）と、カードに出す行。 */
    public record Inspection(int x, int y, int w, int h, List<String> lines) {}

    /** 点の下の要素を調べる（描く側。要素が無い・{@code <html>}・大きさが 0・まだ文書を読めていないなら null）。 */
    public static @Nullable Inspection inspect(SessionContext session, int webX, int webY) {
        var hit = session.input().hitAt(webX, webY).orElse(null);
        if (hit == null) return null;
        var rect = session.shownFrame().flatMap(f -> f.bounds(hit.element())).orElse(null);
        if (rect == null) return null;
        int x = (int) Math.round(rect.getX()), y = (int) Math.round(rect.getY());
        int w = (int) Math.round(rect.getWidth()), h = (int) Math.round(rect.getHeight());
        if (w <= 0 || h <= 0) return null;
        List<String> about = session.answerOrLast(List.of("inspect", hit.element()), () -> describe(session.view().elements().resolve(hit.element()).orElse(null)));
        if (about == null || about.isEmpty()) return null;
        List<String> lines = new ArrayList<>(about);
        lines.add(1, "§7Rect: §f" + w + "x" + h + " §7at (" + x + ", " + y + ")");
        return new Inspection(x, y, w, h, List.copyOf(lines));
    }

    /** 要素の名前と、MOD の属性（論理の側。見せない要素なら空）。 */
    private static List<String> describe(@Nullable Element el) {
        if (el == null || "html".equalsIgnoreCase(el.getLocalName())) return List.of();
        List<String> lines = new ArrayList<>();
        String idLabel = !el.getId().isEmpty() ? "#" + el.getId() : "";
        String cls = el.getClassName() != null ? el.getClassName().trim() : "";
        String clsLabel = !cls.isEmpty() ? "." + String.join(".", cls.split("\\s+")) : "";
        lines.add("§b<" + el.getLocalName() + "> §e" + idLabel + "§a" + clsLabel);
        if (el.hasAttribute("data-model")) lines.add("§ddata-model: §f" + el.getAttribute("data-model"));
        if (el.hasAttribute("data-bind")) lines.add("§ddata-bind: §f" + el.getAttribute("data-bind"));
        if (el.hasAttribute("data-slot")) lines.add("§6data-slot: §f#" + el.getAttribute("data-slot"));
        if (el.hasAttribute("onclick")) lines.add("§conclick: §f" + el.getAttribute("onclick"));
        return lines;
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
