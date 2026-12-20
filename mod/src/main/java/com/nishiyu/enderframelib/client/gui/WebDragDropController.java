package com.nishiyu.enderframelib.client.gui;

import io.github.bulixengine.web.Element;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.SessionContext;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

public class WebDragDropController {
    public interface DropCallback {
        void onDrop(String draggedId, String dropTargetId, String dropAction);
    }

    private volatile String draggingElementId = "";
    private volatile String draggingLabel = "";

    public boolean isDragging() { return !draggingElementId.isEmpty(); }
    public String draggingElementId() { return draggingElementId; }

    public void startDrag(String elementId, String label) {
        this.draggingElementId = elementId != null ? elementId : "";
        this.draggingLabel = label != null ? label : "";
    }

    public void clear() {
        this.draggingElementId = "";
        this.draggingLabel = "";
    }

    public void renderGhost(GuiGraphics guiGraphics, Font font, int webX, int webY) {
        if (!isDragging()) return;
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 320f); // 選択欄のポップアップ（300）より手前
        int w = Math.max(60, font.width(draggingLabel) + 12);
        guiGraphics.fill(webX + 6, webY + 6, webX + 6 + w, webY + 24, 0xAA89B4FA);
        guiGraphics.drawString(font, draggingLabel, webX + 12, webY + 11, 0xFF11111B, false);
        pose.popPose();
    }

    /**
     * 画面の上で離した（Minecraft のスレッド）: 描いたフレームで点の下の要素を引き、論理の側でその要素の id と {@code ondrop} の動作名を
     * 読んで {@code onWebDrop} へ渡す（自分の上へ落としたなら渡さない）。
     */
    public void handleRelease(SessionContext session, double webX, double webY, DropCallback onWebDrop) {
        if (!isDragging()) return;
        String dragged = draggingElementId;
        clear();
        if (session == null || onWebDrop == null) return;
        var hit = session.input().hitAt(webX, webY).orElse(null);
        if (hit == null) return;
        session.onLogic(() -> {
            Element target = session.view().elements().resolve(hit.element()).orElse(null);
            while (target != null && target.getId().isEmpty()) target = target.getParentElement(); // id を持つ最も近い要素
            if (target == null || target.getId().equals(dragged)) return;
            String action = target.getAttribute("ondrop");
            onWebDrop.onDrop(dragged, target.getId(), action != null ? action : "");
        });
    }
}
