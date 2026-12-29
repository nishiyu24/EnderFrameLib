package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.WebSceneContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import java.util.Map;

/** 場面（{@code <mc-scene>}）のブロックを Minecraft で描く。 */
final class SceneDrawing {
    private SceneDrawing() {}

    /**
     * 箱（左上が原点の {@code w × h} CSS px）へ、ブロックの構造を描く。描く先は要素の描き手のテクスチャ
     * （{@code McContent}。M6f-7F）で、箱の外は描かれない。不透明度と角丸はコアが貼るときに掛ける。
     */
    static void draw(WebSceneContext.Shown scene, PoseStack poseStack, MultiBufferSource buffer, float w, float h) {
        Map<BlockPos, BlockState> blocks = scene.blocks();
        int maxVisibleY = scene.maxVisibleY();
        if (blocks.isEmpty()) return;

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int visibleCount = 0;
        for (BlockPos pos : blocks.keySet()) {
            if (pos.getY() > maxVisibleY) continue;
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minY = Math.min(minY, pos.getY()); maxY = Math.max(maxY, pos.getY());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
            visibleCount++;
        }
        if (visibleCount == 0) return;

        float sizeX = (maxX - minX + 1), sizeY = (maxY - minY + 1), sizeZ = (maxZ - minZ + 1);
        float maxSpan = Math.max(2.0f, Math.max(sizeX, Math.max(sizeY, sizeZ)));
        float centerX = minX + sizeX * 0.5f, centerY = minY + sizeY * 0.5f, centerZ = minZ + sizeZ * 0.5f;
        float baseScale = (Math.min(w, h) * 0.52f / maxSpan) * scene.zoom();

        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher blockRenderer = mc.getBlockRenderer();
        Font font = mc.font;
        poseStack.pushPose();
        try {
            poseStack.translate(w * 0.5f + scene.panX(), h * 0.5f + scene.panY(), 100f);
            poseStack.scale(baseScale, -baseScale, baseScale);
            poseStack.mulPose(Axis.XP.rotationDegrees(scene.pitch()));
            poseStack.mulPose(Axis.YP.rotationDegrees(scene.yaw()));
            poseStack.translate(-centerX, -centerY, -centerZ);

            for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
                BlockPos pos = entry.getKey();
                if (pos.getY() > maxVisibleY) continue;
                BlockState state = entry.getValue();
                if (state.getRenderShape() == RenderShape.INVISIBLE) continue;
                poseStack.pushPose();
                poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
                try {
                    blockRenderer.renderSingleBlock(state, poseStack, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                            ModelData.EMPTY, null);
                } catch (Exception ignored) {
                    // 描けないブロック（特殊なモデルなど）は飛ばす
                }
                poseStack.popPose();
            }

            if (!scene.highlights().isEmpty()) {
                VertexConsumer lineBuilder = buffer.getBuffer(RenderType.gui());
                for (Map.Entry<BlockPos, Integer> hl : scene.highlights().entrySet()) {
                    if (hl.getKey().getY() > maxVisibleY) continue;
                    drawHighlightBox(poseStack, lineBuilder, hl.getKey(), hl.getValue(), 1f);
                }
            }

            for (Map.Entry<BlockPos, String> lbl : scene.labels().entrySet()) {
                BlockPos pos = lbl.getKey();
                String text = lbl.getValue();
                if (pos.getY() > maxVisibleY || text == null || text.isEmpty()) continue;
                poseStack.pushPose();
                poseStack.translate(pos.getX() + 0.5f, pos.getY() + 1.25f, pos.getZ() + 0.5f);
                poseStack.mulPose(Axis.YP.rotationDegrees(-scene.yaw()));
                poseStack.mulPose(Axis.XP.rotationDegrees(-scene.pitch()));
                poseStack.scale(0.025f, -0.025f, 0.025f);
                font.drawInBatch(text, -font.width(text) / 2.0f, 0, 0xFFFFFFFF, true, poseStack.last().pose(), buffer,
                        Font.DisplayMode.NORMAL, 0x88000000, LightTexture.FULL_BRIGHT);
                poseStack.popPose();
            }
            if (buffer instanceof MultiBufferSource.BufferSource bs) bs.endBatch();
        } finally {
            poseStack.popPose();
        }
    }

    private static void drawHighlightBox(PoseStack poseStack, VertexConsumer builder, BlockPos pos, int color, float opacity) {
        float a = ((color >>> 24) & 0xFF) / 255.0f * opacity;
        if (a <= 0.01f) a = 0.45f * opacity;
        float r = ((color >>> 16) & 0xFF) / 255.0f;
        float g = ((color >>> 8) & 0xFF) / 255.0f;
        float b = (color & 0xFF) / 255.0f;

        float minX = pos.getX() - 0.02f, minY = pos.getY() - 0.02f, minZ = pos.getZ() - 0.02f;
        float maxX = pos.getX() + 1.02f, maxY = pos.getY() + 1.02f, maxZ = pos.getZ() + 1.02f;
        Matrix4f m = poseStack.last().pose();

        builder.addVertex(m, minX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, minZ).setColor(r, g, b, a);

        builder.addVertex(m, minX, minY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, maxZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, minY, maxZ).setColor(r, g, b, a);

        builder.addVertex(m, maxX, minY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, maxX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, maxY, minZ).setColor(r, g, b, a);
        builder.addVertex(m, minX, minY, minZ).setColor(r, g, b, a);
    }
}
