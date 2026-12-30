package com.nishiyu.enderframelib.devtools.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.PageTool;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** F12 で出し入れする、カーソルの下の要素の案内（画面 1 つの分）。箱は描いたフレームから、名前と属性は {@link OpenPage} から読む。 */
final class InspectorOverlay implements PageTool.OnScreen {
    /** 調べた要素の箱（CSS px）と、カードに出す行。 */
    record Inspection(int x, int y, int w, int h, List<String> lines) {}

    /** カードに出す属性と、名前の色・値の前に付ける字。 */
    private record Shown(String attribute, String color, String mark) {}

    private static final List<Shown> SHOWN = List.of(new Shown("data-model", "§d", ""), new Shown("data-bind", "§d", ""), new Shown("data-slot", "§6", "#"), new Shown("onclick", "§c", ""));

    private final BooleanSupplier active;
    private boolean open;

    InspectorOverlay(BooleanSupplier active) { this.active = active; }

    boolean showing() { return open && active.getAsBoolean(); }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode != GLFW.GLFW_KEY_F12 || !active.getAsBoolean()) return false;
        open = !open;
        return true;
    }

    @Override
    public void draw(GuiGraphics guiGraphics, Font font, SessionContext session, int webX, int webY, int width, int height) {
        if (!showing()) return;
        RenderSystem.disableDepthTest();
        try {
            render(guiGraphics, font, webX, webY, width, height, inspect(session, webX, webY));
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

    /** 点の下の要素を調べる（描く側。要素が無い・{@code <html>}・大きさが 0・まだ文書を読めていないなら null）。 */
    static @Nullable Inspection inspect(SessionContext session, int webX, int webY) {
        var hit = session.input().hitAt(webX, webY).orElse(null);
        var rect = hit == null ? null : session.shownFrame().flatMap(f -> f.bounds(hit.element())).orElse(null);
        if (rect == null) return null;
        int x = (int) Math.round(rect.getX()), y = (int) Math.round(rect.getY());
        int w = (int) Math.round(rect.getWidth()), h = (int) Math.round(rect.getHeight());
        PageNode node = w <= 0 || h <= 0 ? null : new OpenPage(session).lately(hit.element());
        if (node == null || node.tag().equals("html")) return null;
        List<String> lines = new ArrayList<>();
        lines.add("§b<" + node.tag() + "> §e" + (node.id().isEmpty() ? "" : "#" + node.id()) + "§a" + (node.classes().isEmpty() ? "" : "." + String.join(".", node.classes())));
        lines.add("§7Rect: §f" + w + "x" + h + " §7at (" + x + ", " + y + ")");
        for (Shown each : SHOWN) {
            String value = node.attributes().get(each.attribute);
            if (value != null) lines.add(each.color + each.attribute + ": §f" + each.mark + value);
        }
        return new Inspection(x, y, w, h, List.copyOf(lines));
    }

    /** 帯と、調べた要素の枠とカード（{@code inspection} が null なら帯だけ）。 */
    private static void render(GuiGraphics guiGraphics, Font font, int webX, int webY, int width, int height, @Nullable Inspection inspection) {
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(0, 0, 350f); // 面の上の飾りの奥行き: 選択欄 300 < ドラッグ 320 < DevTools 350

        String reload = EnderFrameBuiltInConfig.CURRENT.developerMode ? " | [F5] Hot Reload" : ""; // F5 は本体のキーで、開発の起動でも設定が要る
        String banner = " [F12] EnderFrame DevTools" + reload + " | [Tab/Arrows] Focus | Viewport: " + width + "x" + height + " | Mouse: (" + webX + ", " + webY + ") ";
        guiGraphics.fill(0, 0, font.width(banner) + 8, 13, 0xDD11111B);
        guiGraphics.drawString(font, banner, 4, 2, 0xFFA6E3A1, false);

        if (inspection != null) {
            int x = inspection.x, y = inspection.y, h = inspection.h;
            guiGraphics.renderOutline(x, y, inspection.w, h, 0xFF89B4FA);
            int cardW = 0;
            for (String line : inspection.lines) cardW = Math.max(cardW, font.width(line) + 10);
            int cardH = inspection.lines.size() * 11 + 6;
            int cardX = Math.clamp(x, 4, Math.max(4, width - cardW - 4));
            int cardY = y - cardH - 4 >= 16 ? y - cardH - 4 : Math.min(height - cardH - 4, y + h + 4);
            guiGraphics.fill(cardX - 1, cardY - 1, cardX + cardW + 1, cardY + cardH + 1, 0xFF89B4FA);
            guiGraphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xEE181825);
            for (int i = 0; i < inspection.lines.size(); i++) guiGraphics.drawString(font, inspection.lines.get(i), cardX + 5, cardY + 4 + i * 11, 0xFFFFFFFF, false);
        }
        pose.popPose();
    }
}
