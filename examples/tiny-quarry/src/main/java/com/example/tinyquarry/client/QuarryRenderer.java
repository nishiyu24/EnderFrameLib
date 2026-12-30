package com.example.tinyquarry.client;

import com.example.tinyquarry.QuarryBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Draws the ore that floats and turns above the pedestal. */
public class QuarryRenderer implements BlockEntityRenderer<QuarryBlockEntity> {
    private final BlockRenderDispatcher blocks;

    public QuarryRenderer(BlockEntityRendererProvider.Context context) { this.blocks = context.getBlockRenderDispatcher(); }

    @Override
    public void render(QuarryBlockEntity quarry, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (quarry.getLevel() == null) return;
        float degrees = (quarry.getLevel().getGameTime() % 180 + partialTick) * 2;
        pose.pushPose();
        pose.translate(0.5, 0.78 + 0.04 * Mth.sin(degrees * Mth.DEG_TO_RAD * 2), 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
        pose.scale(0.45f, 0.45f, 0.45f);
        pose.translate(-0.5, -0.5, -0.5);
        blocks.renderSingleBlock(QuarryBlockEntity.oreOf(quarry.getBlockState()), pose, buffer, light, overlay, ModelData.EMPTY, null);
        pose.popPose();
    }
}
