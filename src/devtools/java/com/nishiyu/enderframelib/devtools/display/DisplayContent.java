package com.nishiyu.enderframelib.devtools.display;

import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.loader.Registration;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * ページを作る人が、ワールドの中でページを試すためのブロックとアイテム。
 *
 * <ul>
 *   <li>ディスプレイブロック: 並べて制御棒で右クリックすると、つながった面が 1 枚の画面になり、選んだサイトを映す。</li>
 *   <li>ディスプレイ制御棒: 右クリックで設定メニューを開く（ブロックへ: その画面／空中へ: フローティング画面と、
 *       オフハンドの空アイテム）。</li>
 *   <li>空アイテム: 制御棒でサイトを設定すると、手に持った面にそのサイトが映る。</li>
 * </ul>
 *
 * <p>どれもクリエイティブタブ「EnderFrame」から取り出す（レシピは無い）。描画の登録はクライアントの側の
 * {@code DisplaySurfaces}。</p>
 */
public final class DisplayContent {

    public static final ResourceLocation DISPLAY_BLOCK_ID = id("display_block");
    public static final ResourceLocation DISPLAY_ROD_ID = id("display_rod");
    public static final ResourceLocation BLANK_ITEM_ID = id("blank_item");
    public static final ResourceLocation TAB_ID = id("enderframe");

    // Block / Item のコンストラクタはレジストリに触るので、登録イベントの中で作る
    public static Block DISPLAY_BLOCK;
    public static BlockEntityType<DisplayBlockEntity> DISPLAY_BLOCK_ENTITY;
    public static BlockItem DISPLAY_BLOCK_ITEM;
    public static DisplayRodItem DISPLAY_ROD;
    public static BlankDisplayItem BLANK_ITEM;

    private DisplayContent() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DevTools.MODID, path);
    }

    public static void init(Registration mod) {
        mod.entries(Registries.BLOCK, add -> {
            DISPLAY_BLOCK = new EnderScreenBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_BLACK)
                            .strength(1.5f, 6.0f)
                            .sound(SoundType.GLASS)
                            .lightLevel(state -> 3),
                    () -> DISPLAY_BLOCK_ENTITY);
            add.accept(DISPLAY_BLOCK_ID, DISPLAY_BLOCK);
        });

        mod.entries(Registries.BLOCK_ENTITY_TYPE, add -> {
            DISPLAY_BLOCK_ENTITY = BlockEntityType.Builder.of(DisplayBlockEntity::new, DISPLAY_BLOCK).build(null);
            add.accept(DISPLAY_BLOCK_ID, DISPLAY_BLOCK_ENTITY);
        });

        mod.entries(Registries.ITEM, add -> {
            DISPLAY_BLOCK_ITEM = new BlockItem(DISPLAY_BLOCK, new Item.Properties());
            DISPLAY_ROD = new DisplayRodItem(new Item.Properties().stacksTo(1));
            BLANK_ITEM = new BlankDisplayItem(new Item.Properties());
            add.accept(DISPLAY_BLOCK_ID, DISPLAY_BLOCK_ITEM);
            add.accept(DISPLAY_ROD_ID, DISPLAY_ROD);
            add.accept(BLANK_ITEM_ID, BLANK_ITEM);
        });

        mod.creativeTab(TAB_ID, Component.translatable("itemGroup." + DevTools.MODID), () -> new ItemStack(DISPLAY_ROD), (params, output) -> {
            output.accept(DISPLAY_BLOCK_ITEM);
            output.accept(DISPLAY_ROD);
            output.accept(BLANK_ITEM);
        });
    }
}
