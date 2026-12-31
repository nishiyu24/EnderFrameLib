package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/**
 * 遊んでいないモニターの見た目: Minecraft のタイトル画面のロゴ。Minecraft の絵と文字だけで描き、ページを作らない（ページを作るのは、遊び始めるときが初めて）。
 * ロゴは、この Minecraft が持っている絵（リソースパックで替えていれば、その絵）。遊び始めるには、表のどこでも「使う」（{@link MonitorView}）。
 * 遊び始めた後は、ページの最初の絵ができるまでをつなぐ。
 */
final class Idle {
    /** 遊ぶのをやめた後の、右下の「画面を消す」の幅・高さと、隅からの余白（CSS px。{@code world.html} の {@code .menu} と同じ）。 */
    private static final int WIDE = 92, HIGH = 24, GAP = 10;

    private Idle() {}

    /** 外の人の照準が指す、モニターの表。 */
    record Aim(Monitor monitor, Spot at) {
        /** 遊ぶのをやめた後の、「画面を消す」の上か。 */
        boolean off() { return Idle.off(monitor.face(), at); }
    }

    /** ページの中の場所 {@code at} が、「画面を消す」の上か。 */
    static boolean off(Face f, Spot at) {
        double x = f.width() * f.pageUnits() - GAP - at.x() / (double) Face.DENSITY, y = f.height() * f.pageUnits() - GAP - at.y() / (double) Face.DENSITY;
        return x >= 0 && x <= WIDE && y >= 0 && y <= HIGH;
    }

    /** 照準がモニターの表を指していれば、その場所（手の届く範囲で、手前に何も無いとき）。 */
    @Nullable
    static Aim aim() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || InnerClient.busy() || !(mc.hitResult instanceof BlockHitResult h) || h.getType() != HitResult.Type.BLOCK) return null;
        if (!(mc.level.getBlockEntity(h.getBlockPos()) instanceof Monitor part) || h.getDirection() != part.getFacing()) return null;
        Monitor m = Monitor.at(mc.level, part.getScreenMasterPos());
        return m == null ? null : new Aim(m, m.face().at(h.getLocation()));
    }

    /** 今は遊び始められない理由（始められるなら空）。よいかどうかは、サーバーが決め直す。 */
    static String why(Monitor m) {
        if (m.page != null) return "用意しています…";
        if (!m.who().isEmpty() && !m.who().equals(Minecraft.getInstance().getUser().getName())) return m.who() + " が遊んでいます";
        MonitorView v = MonitorView.now();
        return v != null && !v.resting() ? "別のモニターで遊んでいます" : "";
    }

    /** {@code m} の表に描く（{@code pose} は左下のブロックの角）。 */
    static void draw(Monitor m, PoseStack pose, MultiBufferSource buffer) {
        Face f = m.face();
        float unit = 1f / f.pageUnits(), w = f.width() * f.pageUnits(), h = f.height() * f.pageUnits();
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-f.facing().toYRot()));
        pose.translate(-0.5, f.height() - 0.5, 0.501); // 見る人から見て左上
        pose.scale(unit, -unit, 1);
        box(pose, buffer, 0, 0, w, h, 0xFF101318);
        String why = why(m);
        float wide = Math.min(w * 0.8f, h * 0.5f * 256 / 51), tall = wide * 51 / 256, x = (w - wide) / 2, y = (h - tall) / 2, k = wide / 256;
        pose.translate(0, 0, 0.002);
        // 並べ方はタイトル画面と同じ（ロゴ 256×44 の下の縁に、「JAVA EDITION」128×14 が 7 だけ重なる）
        picture(pose, buffer, LogoRenderer.MINECRAFT_LOGO, x, y, wide, 44 * k, 44 / 64f);
        pose.translate(0, 0, 0.001);
        picture(pose, buffer, LogoRenderer.MINECRAFT_EDITION, x + 64 * k, y + 37 * k, 128 * k, 14 * k, 14 / 16f);
        if (!why.isEmpty()) text(pose, buffer, why, w / 2, h - y / 2, h * 0.1f, w * 0.9f, 0xFFE6E9EE); // ロゴの下
        pose.popPose();
    }

    private static void box(PoseStack pose, MultiBufferSource buffer, float x0, float y0, float x1, float y1, int argb) {
        var to = buffer.getBuffer(RenderType.textBackground());
        var at = pose.last().pose();
        to.addVertex(at, x0, y0, 0).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x0, y1, 0).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x1, y1, 0).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x1, y0, 0).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
    }

    /** 絵の上から {@code part}（割合）を貼る。 */
    private static void picture(PoseStack pose, MultiBufferSource buffer, ResourceLocation image, float x, float y, float w, float h, float part) {
        var to = buffer.getBuffer(RenderType.text(image));
        var at = pose.last().pose();
        to.addVertex(at, x, y, 0).setColor(-1).setUv(0, 0).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x, y + h, 0).setColor(-1).setUv(0, part).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x + w, y + h, 0).setColor(-1).setUv(1, part).setLight(LightTexture.FULL_BRIGHT);
        to.addVertex(at, x + w, y, 0).setColor(-1).setUv(1, 0).setLight(LightTexture.FULL_BRIGHT);
    }

    /** 真ん中が {@code (x, y)} の 1 行（{@code size} は字の高さ。幅が {@code max} を超えるなら縮める）。 */
    private static void text(PoseStack pose, MultiBufferSource buffer, String text, float x, float y, float size, float max, int argb) {
        Font font = Minecraft.getInstance().font;
        float k = Math.min(size / 9, max / font.width(text));
        pose.pushPose();
        pose.translate(x, y, 0.002);
        pose.scale(k, k, 1);
        font.drawInBatch(text, -font.width(text) / 2f, -4, argb, false, pose.last().pose(), buffer, Font.DisplayMode.POLYGON_OFFSET, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
