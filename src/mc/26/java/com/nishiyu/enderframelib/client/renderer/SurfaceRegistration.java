package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;
import java.util.function.Supplier;

/** ブロックとアイテムの面の描き手の登録（1.21.1 の同じ名前の型の、26 での実装）。アイテムはまだ。 */
public final class SurfaceRegistration {
    private SurfaceRegistration() {}

    public static <T extends BlockEntity & WebScreenBlockEntity> void block(IEventBus modEventBus, Supplier<? extends BlockEntityType<T>> type) {
        modEventBus.addListener(EntityRenderersEvent.RegisterRenderers.class,
                event -> event.registerBlockEntityRenderer(type.get(), EnderScreenRenderer::new));
    }

    public static void item(IEventBus modEventBus, Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable Identifier baseModel,
                            Predicate<ItemDisplayContext> drawPage) {}
}
