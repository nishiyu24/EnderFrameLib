package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.ElementInspector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import java.util.ArrayList;
import java.util.List;

public class WebDevTools {
    public static void renderInspector(
            GuiGraphics guiGraphics, Font font,
            int webX, int webY, int virtualWidth, int virtualHeight,
            String sessionId
    ) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null || session.view().scene() == null) return;
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 350f); // 面の上の飾りの奥行き: 選択欄 300 < ドラッグ 320 < DevTools 350

        String banner = " [F12] EnderFrame DevTools | [F5] Hot Reload | [Tab/Arrows] Focus | Viewport: "
                + virtualWidth + "x" + virtualHeight + " | Mouse: (" + webX + ", " + webY + ") ";
        guiGraphics.fill(0, 0, font.width(banner) + 8, 13, 0xDD11111B);
        guiGraphics.drawString(font, banner, 4, 2, 0xFFA6E3A1, false);

        HtmlNode domNode = ElementInspector.pick(session.view(), webX, webY);
        if (domNode != null && "html".equalsIgnoreCase(domNode.tag)) domNode = null;
        ElementInspector.Info info = domNode != null ? ElementInspector.inspect(session.view(), domNode) : null;

        if (info != null) {
            int x = Math.round(info.x()), y = Math.round(info.y());
            int w = Math.round(info.w()), h = Math.round(info.h());
            if (w > 0 && h > 0) {
                guiGraphics.renderOutline(x, y, w, h, 0xFF89B4FA);

                List<String> infoLines = new ArrayList<>();
                String tagLabel = "<" + domNode.tag + ">";
                String idLabel = !domNode.key().isEmpty() ? "#" + domNode.key() : "";
                String clsLabel = !domNode.getClasses().isEmpty() ? "." + String.join(".", domNode.getClasses()) : "";
                infoLines.add("§b" + tagLabel + " §e" + idLabel + "§a" + clsLabel);
                infoLines.add("§7Rect: §f" + w + "x" + h + " §7at (" + x + ", " + y + ")");
                if (domNode.attrs.containsKey("data-model")) infoLines.add("§ddata-model: §f" + domNode.attrs.get("data-model"));
                if (domNode.attrs.containsKey("data-bind")) infoLines.add("§ddata-bind: §f" + domNode.attrs.get("data-bind"));
                if (domNode.attrs.containsKey("data-slot")) infoLines.add("§6data-slot: §f#" + domNode.attrs.get("data-slot"));
                if (domNode.attrs.containsKey("onclick")) infoLines.add("§conclick: §f" + domNode.attrs.get("onclick"));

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
        }

        pose.popPose();
    }
}
