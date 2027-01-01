package com.nishiyu.enderframelib.api.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Shows pages in the world, on blocks, items, maps and as holograms, and in the tooltips of items. Call it on the client only, and
 * {@link #block} and {@link #item} from the constructor of your mod.
 *
 * <pre>{@code
 * Surfaces.block(() -> SCREEN_ENTITY);
 * Surfaces.item(() -> TABLET, ItemSurfaceSpec.centered(320, 240, 0.8f));
 * Surfaces.item(() -> PAPER, spec, paperModel);                         // on top of a model
 * Surfaces.map(stack -> stack.is(Items.FILLED_MAP), ItemSurfaceSpec.onTexture(320, 240, 128, 128, 8, 16, 112));
 * Surfaces.tooltip("mymod:tools", ItemStack::isDamageableItem, TooltipPage.whole("mymod:tool_tip"));
 * Surfaces.hologram("lobby", Hologram.at(sessionId, new Vec3(x, y, z), 2f, 1.5f).asBillboard());
 * }</pre>
 */
@ApiStatus.AvailableSince("2.0")
public final class Surfaces {

    private Surfaces() {}

    /**
     * Draws the screens of a block entity that implements {@link WebScreenBlockEntity}. Aiming and clicking work without
     * further setup. To draw more than the page, register an {@link EnderScreenRenderer} of your own instead.
     *
     * @param type the block entity type, asked for when Minecraft collects its renderers
     * @throws IllegalStateException after Minecraft has collected its renderers
     */
    public static <T extends BlockEntity & WebScreenBlockEntity> void block(Supplier<? extends BlockEntityType<T>> type) {
        ClientSupport.get().block(type);
    }

    /**
     * Draws a page on an item. The session is the one that {@link #addItemSessionFinder} names, or else the
     * {@code SessionId} in the {@code CustomData} of the stack. The item needs a {@code builtin/entity} model.
     *
     * @param item the item, asked for when Minecraft collects its renderers
     * @throws IllegalStateException after Minecraft has collected its renderers
     */
    public static void item(Supplier<? extends Item> item, ItemSurfaceSpec spec) {
        item(item, spec, null);
    }

    /**
     * Like {@link #item(Supplier, ItemSurfaceSpec)}, with a model under the page (paper, a map). The position
     * comes from the {@code display} of the parent item's model file.
     *
     * @param baseModel the location of the model (below {@code models/}, without extension), or {@code null} for none
     */
    public static void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel) {
        item(item, spec, baseModel, context -> true);
    }

    /**
     * Like {@link #item(Supplier, ItemSurfaceSpec, ResourceLocation)}, but draws the page only where
     * {@code drawPage} allows it, and only the model elsewhere. Leaving out places where the text cannot be read, such as
     * inventory slots and items on the ground, saves drawing.
     *
     * @param drawPage where to draw the page. If it throws, only the model is drawn, and the exception is logged once
     */
    public static void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable ResourceLocation baseModel,
                            Predicate<ItemDisplayContext> drawPage) {
        ClientSupport.get().item(item, spec, baseModel, drawPage);
    }

    /**
     * Draws a page over an open {@code filled_map} in first person. Item frames and third person are not covered. The
     * coordinates are those of the 128x128 map texture: pass 128 as the texture size to {@link ItemSurfaceSpec#onTexture}.
     *
     * @param predicate the maps to draw on. The session is found as for {@link #item}. If it throws, it does not fit the map, and the
     *                  exception is logged once
     */
    public static void map(Predicate<ItemStack> predicate, ItemSurfaceSpec spec) {
        ClientSupport.get().map(predicate, spec);
    }

    // ------------------------------------------------------------------ from your own renderer

    /**
     * Draws the page of an item from your own item renderer ({@code BlockEntityWithoutLevelRenderer#renderByItem}), for an item that
     * draws more than a model and a page. {@link #item} needs no renderer of your own. The session is found as for {@link #item}.
     *
     * @param poseStack as the renderer receives it; it is left unchanged
     * @return whether something was drawn; {@code false} until the page has loaded or when a condition forbids it
     */
    public static boolean drawItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                   ItemSurfaceSpec spec) {
        return ClientSupport.get().drawItem(stack, context, poseStack, buffer, packedLight, spec);
    }

    /**
     * Draws a page as a flat surface from any renderer of the world, such as the renderer of an entity. The top left corner is the
     * origin of {@code poseStack}, x points right, y points up, and the page faces +z. Its height follows from the shape of the
     * page. A block entity with a screen has {@link EnderScreenRenderer}, which also takes aiming and clicking; this takes no input
     * and plays no sound.
     *
     * @param sessionId   the page. If the client does not have it yet, it is requested from the server
     * @param widthBlocks the width in blocks
     * @return whether something was drawn; {@code false} until the page has loaded
     */
    public static boolean drawPage(String sessionId, float widthBlocks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        return ClientSupport.get().drawPage(sessionId, widthBlocks, poseStack, buffer, packedLight);
    }

    // ------------------------------------------------------------------ what an item shows

    /**
     * Adds a way to find the session of an item, for mods that keep it in their own data component. Finders are asked in the
     * order they were added; the first answer that is not {@code null} is used. It is called for every item that is
     * drawn and for the item on the head of the player, in every frame, so it must be fast. A finder that throws is skipped for that item,
     * and the exception is logged once.
     */
    public static void addItemSessionFinder(Function<ItemStack, @Nullable String> finder) {
        ClientSupport.get().addItemSessionFinder(finder);
    }

    public static void removeItemSessionFinder(Function<ItemStack, @Nullable String> finder) {
        ClientSupport.get().removeItemSessionFinder(finder);
    }

    /**
     * Adds a condition for drawing pages on items (such as a router in range). A page is drawn while every condition is true. A
     * condition that throws is not true, and the exception is logged once.
     */
    public static void addItemCondition(Predicate<ItemStack> condition) {
        ClientSupport.get().addItemCondition(condition);
    }

    public static void removeItemCondition(Predicate<ItemStack> condition) {
        ClientSupport.get().removeItemCondition(condition);
    }

    // ------------------------------------------------------------------ tooltips

    /**
     * Shows a page in the tooltip of items, replacing the one with the same {@code id}. When several pages for the
     * {@linkplain TooltipPage#whole(String) whole} tooltip fit an item, the last one registered is shown, and none of the pages
     * {@linkplain TooltipPage#within(String) within} it.
     *
     * @param items the items. It is called for every frame that shows a tooltip, so it must be fast. Leave out items whose tooltip
     *              has a picture that the page would replace, such as bundles. If it throws, the page is not shown for the item, and the
     *              exception is logged once
     */
    public static void tooltip(String id, Predicate<ItemStack> items, TooltipPage page) {
        ClientSupport.get().showTooltip(id, items, page);
    }

    public static void removeTooltip(String id) {
        ClientSupport.get().removeTooltip(id);
    }

    // ------------------------------------------------------------------ holograms

    /**
     * Shows a page in the air, replacing the hologram with the same {@code id}. It stays in its dimension ({@link Hologram#in}), and is
     * gone when the player leaves the world.
     */
    public static void hologram(String id, Hologram hologram) {
        ClientSupport.get().showHologram(id, hologram);
    }

    public static void removeHologram(String id) {
        ClientSupport.get().removeHologram(id);
    }

    public static void clearHolograms() {
        ClientSupport.get().clearHolograms();
    }
}
