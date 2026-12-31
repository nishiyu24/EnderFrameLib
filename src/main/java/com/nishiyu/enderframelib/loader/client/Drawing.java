package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 1.21.1 の描画で、ローダーに頼むこと（26 では使わない）。 */
public final class Drawing {
    /** アイテムの絵。姿勢には、アイテムのモデルの display の変換が掛かっている。 */
    public interface ItemPainter {
        void paint(ItemStack stack, ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers, int light, int overlay);
    }

    /** 液体の、動かない面の絵と色。 */
    public record FluidLook(ResourceLocation still, int tint) {}

    private Drawing() {}

    /** GUI を描く奥行きの、奥の端（NeoForge は、画面を重ねる分だけ Minecraft より奥へ伸ばす）。 */
    public static float guiFarPlane() { return ClientHooks.getGuiFarPlane(); }

    /** 絵の無い液体なら null。 */
    public static @Nullable FluidLook fluid(Fluid fluid) {
        IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid);
        ResourceLocation still = look.getStillTexture();
        return still == null ? null : new FluidLook(still, look.getTintColor());
    }

    // ------------------------------------------------------------------ アイテム

    /** どのアイテム・ブロックにも付いていないが、描くときに使うモデル。 */
    public static void extraModels(ClientRegistration mod, Supplier<List<ResourceLocation>> models) {
        mod.bus().addListener((ModelEvent.RegisterAdditional event) -> models.get().forEach(id -> event.register(ModelResourceLocation.standalone(id))));
    }

    /** {@link #extraModels} で足したモデルを、アイテムのモデルとして描く。 */
    public static void paintExtraModel(ResourceLocation id, ItemStack stack, int light, int overlay, PoseStack poses, VertexConsumer to) {
        Minecraft mc = Minecraft.getInstance();
        mc.getItemRenderer().renderModelLists(mc.getModelManager().getModel(ModelResourceLocation.standalone(id)), stack, light, overlay, poses, to);
    }

    /** モデルが {@code builtin/entity} のアイテムのレンダラーを、Minecraft が集める。 */
    public static void itemPainters(ClientRegistration mod, Consumer<BiConsumer<Item, ItemPainter>> fill) {
        mod.bus().addListener((RegisterClientExtensionsEvent event) -> fill.accept((item, painter) -> event.registerItem(new Painted(painter), item)));
    }

    private static final class Painted implements IClientItemExtensions {
        private final ItemPainter painter;
        private BlockEntityWithoutLevelRenderer renderer;

        Painted(ItemPainter painter) { this.painter = painter; }

        @Override
        public @NotNull BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) {
                Minecraft mc = Minecraft.getInstance();
                renderer = new BlockEntityWithoutLevelRenderer(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels()) {
                    @Override
                    public void renderByItem(@NotNull ItemStack stack, @NotNull ItemDisplayContext context, @NotNull PoseStack poses, @NotNull MultiBufferSource buffers, int light, int overlay) {
                        painter.paint(stack, context, poses, buffers, light, overlay);
                    }
                };
            }
            return renderer;
        }
    }
}
