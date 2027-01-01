package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import com.nishiyu.enderframelib.loader.client.Drawing;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * ブロックとアイテムの面のレンダラーを Minecraft に登録する（公開の {@code Surfaces} の実装。描画はどれも {@link SurfaceRenderer} の 1 本）。
 *
 * <p>ほかの MOD は起動の複数のスレッドから頼むので、ここに貯め、Minecraft がレンダラーを集めるときに、この MOD がまとめて渡す（EF10-2。以前は頼む
 * MOD のイベントバスを公開 API が受け取り、集め終わった後の登録は黙って効かなかった）。</p>
 */
public final class SurfaceRegistration {
    private record BlockSurface<T extends BlockEntity & WebScreenBlockEntity>(Supplier<? extends BlockEntityType<T>> type) {
        void addTo(ClientRegistration.BlockRenderers renderers) { renderers.add(type.get(), EnderScreenRenderer::new); }
    }

    record ItemSurface(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel, Predicate<ItemDisplayContext> drawPage) {
        void paint(ItemStack stack, ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
            if (baseModel != null) renderBase(baseModel, stack, poses, buffers, light, overlay);
            if (showsPage(context)) WebItemRendererHelper.renderSurface(stack, context, poses, buffers, light, spec);
        }

        /** {@code context} の場面で、ページを描くか。 */
        boolean showsPage(ItemDisplayContext context) { return ModCode.holds(drawPage, context, "the drawPage condition", "only the model is drawn"); }
    }

    private final List<BlockSurface<?>> blocks = new CopyOnWriteArrayList<>();
    private final List<ItemSurface> items = new CopyOnWriteArrayList<>();
    /** Minecraft が集め終わった（この後の登録は効かない）。 */
    private volatile boolean collected;

    /** クライアントの起動が 1 度呼ぶ。 */
    public void listen(ClientRegistration mod) {
        mod.blockRenderers(renderers -> {
            collected = true;
            for (BlockSurface<?> block : blocks) block.addTo(renderers);
        });
        Drawing.extraModels(mod, () -> items.stream().map(ItemSurface::baseModel).filter(Objects::nonNull).toList());
        Drawing.itemPainters(mod, painters -> {
            collected = true;
            for (ItemSurface item : items) painters.accept(item.item().get(), item::paint);
        });
    }

    public <T extends BlockEntity & WebScreenBlockEntity> void block(Supplier<? extends BlockEntityType<T>> type) {
        checkOpen();
        blocks.add(new BlockSurface<>(type));
    }

    /** {@code builtin/entity} のモデルは JSON の要素を描かないので、下に敷く {@code baseModel} は BEWLR が自分で描く。 */
    public void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel, Predicate<ItemDisplayContext> drawPage) {
        checkOpen();
        items.add(new ItemSurface(item, spec, baseModel, drawPage));
    }

    private void checkOpen() {
        if (collected) throw new IllegalStateException("Minecraft has already collected its renderers. Call Surfaces.block and Surfaces.item from the constructor of your mod");
    }

    /** 親モデルを描く。この時点で display の変換は掛かっているので、さらに掛け直さず面だけを出す。 */
    private static void renderBase(ResourceLocation baseModel, ItemStack stack, PoseStack poseStack,
                                   MultiBufferSource buffer, int light, int overlay) {
        var consumer = ItemRenderer.getFoilBufferDirect(buffer, ItemBlockRenderTypes.getRenderType(stack, true), true, stack.hasFoil());
        Drawing.paintExtraModel(baseModel, stack, light, overlay, poseStack, consumer);
        // 親モデルの手前の面に画面を重ねる（厚み 1/16 の半分より少し前）
        poseStack.translate(0, 0, 0.032f);
    }
}
