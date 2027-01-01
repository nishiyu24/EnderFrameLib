package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.server.BlockScreens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** 試験で使う画面のブロック。本体はブロックを持たないので（EF13-11）、画面を使うほかの MOD と同じく、公開のひな形から作る。 */
public final class TestScreens {
    private static final ResourceLocation SCREEN_ID = ResourceLocation.fromNamespaceAndPath(GameTestMod.MODID, "screen");

    // Block のコンストラクタはレジストリに触るので、登録の中で作る
    public static Block SCREEN;
    private static BlockEntityType<Screen> type;

    private TestScreens() {}

    static void register(Registration mod) {
        mod.entries(Registries.BLOCK, add -> {
            SCREEN = new EnderScreenBlock(BlockBehaviour.Properties.of(), () -> type);
            add.accept(SCREEN_ID, SCREEN);
        });
        mod.entries(Registries.BLOCK_ENTITY_TYPE, add -> {
            type = BlockEntityType.Builder.of(Screen::new, SCREEN).build(null);
            add.accept(SCREEN_ID, type);
        });
        mod.entries(Registries.ITEM, add -> add.accept(SCREEN_ID, new BlockItem(SCREEN, new Item.Properties())));
    }

    /** {@code origin} を左下にして、{@code width}×{@code height} の画面を置く。ページはまだ映さない。 */
    static EnderScreenBlockEntity place(ServerLevel level, BlockPos origin, Direction facing, int width, int height) {
        return BlockScreens.place(level, SCREEN, origin, facing, width, height);
    }

    static class Screen extends EnderScreenBlockEntity {
        Screen(BlockPos pos, BlockState state) { super(type, pos, state); }

        @Override public int getPixelsPerBlock() { return 384; }

        @Override
        protected void onScreenFormed(int width, int height) {
            if (getDatapackUiId() != null) BlockScreens.ensurePage(this);
        }
    }
}
