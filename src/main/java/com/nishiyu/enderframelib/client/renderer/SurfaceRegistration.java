package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** ブロックとアイテムの面の描き手を Minecraft に登録する（公開の {@code Surfaces} の実装。描画はどれも {@link SurfaceRenderer} の 1 本）。 */
public final class SurfaceRegistration {

    private SurfaceRegistration() {}

    public static <T extends BlockEntity & WebScreenBlockEntity> void block(
            IEventBus modEventBus, Supplier<? extends BlockEntityType<T>> type) {
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerBlockEntityRenderer(type.get(), EnderScreenRenderer::new));
    }

    /** {@code builtin/entity} のモデルは JSON の要素を描かないので、下に敷く {@code baseModel} は BEWLR が自分で描く。 */
    public static void item(IEventBus modEventBus, Supplier<? extends Item> item, ItemSurfaceSpec spec,
                            @Nullable ResourceLocation baseModel, Predicate<ItemDisplayContext> drawPage) {
        if (baseModel != null) {
            modEventBus.addListener(ModelEvent.RegisterAdditional.class,
                    event -> event.register(ModelResourceLocation.standalone(baseModel)));
        }
        modEventBus.addListener(RegisterClientExtensionsEvent.class, event ->
                event.registerItem(new IClientItemExtensions() {
                    private BlockEntityWithoutLevelRenderer renderer;

                    @Override
                    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                        if (renderer == null) {
                            Minecraft mc = Minecraft.getInstance();
                            renderer = new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels()) {
                                @Override
                                public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                                                         MultiBufferSource buffer, int packedLight, int packedOverlay) {
                                    if (baseModel != null) {
                                        renderBase(baseModel, stack, poseStack, buffer, packedLight, packedOverlay);
                                    }
                                    if (drawPage.test(context)) {
                                        WebItemRendererHelper.renderSurface(stack, context, poseStack, buffer, packedLight, spec);
                                    }
                                }
                            };
                        }
                        return renderer;
                    }
                }, item.get()));
    }

    /** 親モデルを描く。この時点で display の変換は掛かっているので、さらに掛け直さず面だけを出す。 */
    private static void renderBase(ResourceLocation baseModel, ItemStack stack, PoseStack poseStack,
                                   MultiBufferSource buffer, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(ModelResourceLocation.standalone(baseModel));
        ItemRenderer itemRenderer = mc.getItemRenderer();
        var consumer = ItemRenderer.getFoilBufferDirect(buffer, ItemBlockRenderTypes.getRenderType(stack, true), true, stack.hasFoil());
        itemRenderer.renderModelLists(model, stack, light, overlay, poseStack, consumer);
        // 親モデルの手前の面に画面を重ねる（厚み 1/16 の半分より少し前）
        poseStack.translate(0, 0, 0.032f);
    }
}
