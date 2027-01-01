package com.nishiyu.enderframelib.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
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
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ServiceLoader;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * How this package reaches the client implementation without naming it. It is found on first use, so other mods can call
 * {@link Surfaces} and {@link ConfigScreens} from their constructor, whichever mod is constructed first.
 */
@ApiStatus.Internal
public interface ClientSupport {

    static ClientSupport get() {
        return Holder.INSTANCE;
    }

    /** The page of a screen without a menu. A width or height of 0 or less fills the window. */
    ScreenSupport screen(ScreenHooks hooks, String sessionId, int width, int height);

    /** The page of a screen with a menu, read from a client template when {@code templateId} is set. */
    ScreenSupport containerScreen(ScreenHooks hooks, String sessionId, @Nullable String templateId, int width, int height);

    /** The page of {@code widget}, on the screen of {@code hooks}. */
    PartSupport part(AbstractWidget widget, ScreenHooks hooks, String sessionId);

    Screen configScreen(@Nullable Screen parent, String modId);

    /** Opens {@code configScreen} from the mod list of the loader. */
    void offerConfigScreen(String modId);

    <T extends BlockEntity & WebScreenBlockEntity> void block(Supplier<? extends BlockEntityType<T>> type);

    void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel, Predicate<ItemDisplayContext> drawPage);

    void map(Predicate<ItemStack> predicate, ItemSurfaceSpec spec);

    boolean drawScreen(WebScreenBlockEntity screen, BlockPos pos, PoseStack poseStack, MultiBufferSource buffer, int packedLight);

    /** Whether the page of the screen looks big enough from {@code eye} to be drawn. */
    boolean seesScreen(WebScreenBlockEntity screen, BlockPos pos, Vec3 eye);

    boolean drawItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffer, int packedLight, ItemSurfaceSpec spec);

    boolean drawPage(String sessionId, float widthBlocks, PoseStack poseStack, MultiBufferSource buffer, int packedLight);

    void addItemSessionFinder(Function<ItemStack, @Nullable String> finder);

    void removeItemSessionFinder(Function<ItemStack, @Nullable String> finder);

    void addItemCondition(Predicate<ItemStack> condition);

    void removeItemCondition(Predicate<ItemStack> condition);

    void showTooltip(String id, Predicate<ItemStack> items, TooltipPage page);

    void removeTooltip(String id);

    void showHologram(String id, Hologram hologram);

    void removeHologram(String id);

    void clearHolograms();

    final class Holder {
        private static final ClientSupport INSTANCE = ServiceLoader.load(ClientSupport.class, ClientSupport.class.getClassLoader())
                .findFirst().orElseThrow(() -> new IllegalStateException("EnderFrameLib has no client implementation on its class path"));

        private Holder() {}
    }
}
