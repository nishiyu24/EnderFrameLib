package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** ブロックとアイテムの面のレンダラーの登録（1.21.1 の同じ名前の型の、26 での実装）。アイテムはまだ。 */
public final class SurfaceRegistration {
    private record BlockSurface<T extends BlockEntity & WebScreenBlockEntity>(Supplier<? extends BlockEntityType<T>> type) {
        void addTo(ClientRegistration.BlockRenderers renderers) { renderers.add(type.get(), EnderScreenRenderer::new); }
    }

    private final List<BlockSurface<?>> blocks = new CopyOnWriteArrayList<>();
    /** Minecraft が集め終わった（この後の登録は効かない）。 */
    private volatile boolean collected;

    /** クライアントの起動が 1 度呼ぶ。 */
    public void listen(ClientRegistration mod) {
        mod.blockRenderers(renderers -> {
            collected = true;
            for (BlockSurface<?> block : blocks) block.addTo(renderers);
        });
    }

    public <T extends BlockEntity & WebScreenBlockEntity> void block(Supplier<? extends BlockEntityType<T>> type) {
        checkOpen();
        blocks.add(new BlockSurface<>(type));
    }

    public void item(Supplier<? extends Item> item, ItemSurfaceSpec spec, @Nullable Identifier baseModel, Predicate<ItemDisplayContext> drawPage) {
        checkOpen();
    }

    private void checkOpen() {
        if (collected) throw new IllegalStateException("Minecraft has already collected its renderers. Call Surfaces.block and Surfaces.item from the constructor of your mod");
    }
}
