package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.server.BlockScreens;
import dev.latvian.mods.kubejs.block.BlockBuilder;
import dev.latvian.mods.kubejs.block.entity.BlockEntityInfo;
import dev.latvian.mods.kubejs.registry.AdditionalObjectRegistry;
import dev.latvian.mods.kubejs.registry.BuilderBase;
import dev.latvian.mods.kubejs.typings.Info;
import dev.latvian.mods.rhino.util.ReturnsSelf;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * スクリプトが登録する、画面のブロック（EF12-5）。{@code startup_scripts} の {@code event.create('mypack:screen', 'enderframelib:screen')} が作る。
 * ブロックエンティティとレンダラーは、ブロックと一緒にここで登録するので、スクリプトは書かなくてよい。
 */
@ReturnsSelf
public final class ScreenBlockBuilder extends BlockBuilder {
    static final ResourceLocation TYPE = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "screen");

    private int pixelsPerBlock = 384;
    /** Minecraft がブロックエンティティの種類を登録した後に入る。 */
    private BlockEntityType<ScreenEntity> entityType;

    ScreenBlockBuilder(ResourceLocation id) {
        super(id);
        baseTexture = "minecraft:block/black_concrete"; // 絵を用意しなくても使える
    }

    @Info("How many pixels of the page fit on one block, 16 to 1024. 384 without this.")
    public ScreenBlockBuilder pixelsPerBlock(int pixels) {
        if (pixels < 16 || pixels > 1024) throw new IllegalArgumentException("a block has 16 to 1024 pixels, not " + pixels);
        pixelsPerBlock = pixels;
        return this;
    }

    @Override
    public BlockBuilder blockEntity(Consumer<BlockEntityInfo> callback) {
        throw new IllegalArgumentException("the screen block " + id + " has a block entity already, the one with the page");
    }

    @Override public Block createObject() { return new EnderScreenBlock(createProperties(), () -> entityType); }

    @Override
    public void createAdditionalObjects(AdditionalObjectRegistry registry) {
        super.createAdditionalObjects(registry);
        registry.add(Registries.BLOCK_ENTITY_TYPE, new EntityTypeBuilder());
        if (Loader.client()) Surfaces.block(() -> entityType);
    }

    private final class EntityTypeBuilder extends BuilderBase<BlockEntityType<?>> {
        EntityTypeBuilder() { super(ScreenBlockBuilder.this.id); }

        @Override
        public BlockEntityType<?> createObject() {
            entityType = BlockEntityType.Builder.of((pos, state) -> new ScreenEntity(ScreenBlockBuilder.this, pos, state), ScreenBlockBuilder.this.get()).build(null);
            return entityType;
        }
    }

    /** スクリプトのブロックの画面。ページは、画面の形が決まるたびに読み込む。 */
    static final class ScreenEntity extends EnderScreenBlockEntity {
        private final int pixelsPerBlock;

        private ScreenEntity(ScreenBlockBuilder block, BlockPos pos, BlockState state) {
            super(block.entityType, pos, state);
            pixelsPerBlock = block.pixelsPerBlock;
        }

        @Override public int getPixelsPerBlock() { return pixelsPerBlock; }

        @Override
        protected void onScreenFormed(int width, int height) {
            if (getDatapackUiId() != null) BlockScreens.ensurePage(this);
        }
    }
}
