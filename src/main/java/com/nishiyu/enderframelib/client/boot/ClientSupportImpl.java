package com.nishiyu.enderframelib.client.boot;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.client.ClientSupport;
import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.client.PartSupport;
import com.nishiyu.enderframelib.api.client.ScreenHooks;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.gui.PagePart;
import com.nishiyu.enderframelib.client.gui.RecipeViewers;
import com.nishiyu.enderframelib.client.gui.ScreenPage;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.ItemSessions;
import com.nishiyu.enderframelib.client.renderer.SurfaceRegistration;
import com.nishiyu.enderframelib.client.renderer.WebItemRendererHelper;
import com.nishiyu.enderframelib.client.renderer.WorldPagePainter;
import com.nishiyu.enderframelib.client.tooltip.ItemTooltips;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** 公開の {@code api.client} が実装へ届く口（{@code META-INF/services} に載せる。EF8-4）。 */
public final class ClientSupportImpl implements ClientSupport {
    private final ItemTooltips tooltips = new ItemTooltips();
    private final SurfaceRegistration surfaces = new SurfaceRegistration();
    private final RecipeViewers viewers = new RecipeViewers();

    /** ほかの MOD が登録する、アイテムのツールチップのページ（受け手は、起動が登録する）。 */
    /** レシピの MOD の画面を開く口（それぞれの連携が、動き始めに置く。EF14-1）。 */
    public static RecipeViewers viewers() { return ((ClientSupportImpl) ClientSupport.get()).viewers; }

    static ItemTooltips tooltips() { return ((ClientSupportImpl) ClientSupport.get()).tooltips; }

    /** ほかの MOD が登録する、ブロックとアイテムの面（受け手は、起動が登録する）。 */
    static SurfaceRegistration surfaces() { return ((ClientSupportImpl) ClientSupport.get()).surfaces; }

    @Override
    public ScreenSupport screen(ScreenHooks hooks, String sessionId, int width, int height) {
        return ScreenPage.screen(hooks, sessionId, width, height);
    }

    @Override
    public ScreenSupport containerScreen(ScreenHooks hooks, String sessionId, @Nullable String templateId, int width, int height) {
        return ScreenPage.container(hooks, sessionId, templateId, width, height);
    }

    @Override
    public PartSupport part(AbstractWidget widget, ScreenHooks hooks, String sessionId) {
        return new PagePart(widget, hooks, sessionId);
    }

    @Override
    public Screen configScreen(@Nullable Screen parent, String modId) {
        return new EnderConfigScreen(parent, modId);
    }

    @Override
    public void offerConfigScreen(String modId) {
        com.nishiyu.enderframelib.loader.client.ClientRegistration.settingsScreen(modId, parent -> configScreen(parent, modId));
    }

    @Override
    public <T extends BlockEntity & WebScreenBlockEntity> void block(Supplier<? extends BlockEntityType<T>> type) { surfaces.block(type); }

    @Override
    public void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel, Predicate<ItemDisplayContext> drawPage) {
        surfaces.item(item, spec, baseModel, drawPage);
    }

    @Override
    public void map(Predicate<ItemStack> predicate, ItemSurfaceSpec spec) {
        WebItemRendererHelper.registerMapOverlay(predicate, spec);
    }

    @Override
    public boolean drawScreen(WebScreenBlockEntity screen, BlockPos pos, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return WorldPagePainter.drawScreen(screen, pos, poseStack, buffer, packedLight);
    }

    @Override
    public boolean seesScreen(WebScreenBlockEntity screen, BlockPos pos, Vec3 eye) {
        return WorldPagePainter.isSeen(screen, pos, eye);
    }

    @Override
    public boolean drawItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffer, int packedLight, ItemSurfaceSpec spec) {
        return WebItemRendererHelper.renderSurface(stack, context, poseStack, buffer, packedLight, spec);
    }

    @Override
    public boolean drawPage(String sessionId, float widthBlocks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return WorldPagePainter.drawPage(sessionId, widthBlocks, poseStack, buffer, packedLight);
    }

    @Override public void addItemSessionFinder(Function<ItemStack, @Nullable String> finder) { ItemSessions.addFinder(finder); }

    @Override public void removeItemSessionFinder(Function<ItemStack, @Nullable String> finder) { ItemSessions.removeFinder(finder); }

    @Override public void addItemCondition(Predicate<ItemStack> condition) { ItemSessions.addCondition(condition); }

    @Override public void removeItemCondition(Predicate<ItemStack> condition) { ItemSessions.removeCondition(condition); }

    @Override public void showTooltip(String id, Predicate<ItemStack> items, TooltipPage page) { tooltips.show(id, items, page); }

    @Override public void removeTooltip(String id) { tooltips.remove(id); }

    @Override public void showHologram(String id, Hologram hologram) { HologramRenderer.show(id, hologram); }

    @Override public void removeHologram(String id) { HologramRenderer.hide(id); }

    @Override public void clearHolograms() { HologramRenderer.clear(); }
}
