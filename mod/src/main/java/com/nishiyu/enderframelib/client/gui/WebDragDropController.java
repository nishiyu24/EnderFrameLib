package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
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

    public void handleRelease(String sessionId, double webX, double webY, DropCallback onWebDrop) {
        if (!isDragging()) return;
        SessionContext session = ClientWebManager.getSession(sessionId);
        SceneHit hit = session != null ? session.view().hitTest(webX, webY) : null;
        if (hit != null) {
            String targetBaseId = hit.baseId();
            String dropAction = hit.layer().values().attr("ondrop", "");
            if (!targetBaseId.equals(draggingElementId) && onWebDrop != null) {
                onWebDrop.onDrop(draggingElementId, targetBaseId, dropAction);
            }
        }
        clear();
    }
}
