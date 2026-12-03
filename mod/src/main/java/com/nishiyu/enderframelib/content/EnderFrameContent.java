package com.nishiyu.enderframelib.content;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.server.ContentIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * 本番ビルドでも登録する、ゲーム内から使うためのブロックとアイテム。
 *
 * <ul>
 *   <li>ディスプレイブロック: 並べて制御棒で右クリックすると、つながった面が 1 枚の画面になり、選んだサイトを映す。</li>
 *   <li>ディスプレイ制御棒: 右クリックで設定メニューを開く（ブロックへ: その画面／空中へ: フローティング画面と、
 *       オフハンドの空アイテム）。</li>
 *   <li>空アイテム: 制御棒でサイトを設定すると、手に持った面にそのサイトが映る。</li>
 * </ul>
 *
 * <p>どれもクリエイティブタブ「EnderFrame」から取り出す（レシピは無い）。描画の登録はクライアント側の
 * {@code EnderFrameContentClient}。</p>
 */
public final class EnderFrameContent {

    public static final ResourceLocation DISPLAY_BLOCK_ID = ContentIds.DISPLAY_BLOCK;
    public static final ResourceLocation DISPLAY_ROD_ID = ContentIds.DISPLAY_ROD;
    public static final ResourceLocation BLANK_ITEM_ID = ContentIds.BLANK_ITEM;
    public static final ResourceLocation TAB_ID = id("enderframe");

    // Block / Item のコンストラクタはレジストリに触るので、登録イベントの中で作る
    public static Block DISPLAY_BLOCK;
    public static BlockEntityType<DisplayBlockEntity> DISPLAY_BLOCK_ENTITY;
    public static BlockItem DISPLAY_BLOCK_ITEM;
    public static DisplayRodItem DISPLAY_ROD;
    public static BlankDisplayItem BLANK_ITEM;

    private EnderFrameContent() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, path);
    }

    public static void init(IEventBus modEventBus) {
        modEventBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.BLOCK, helper -> {
                DISPLAY_BLOCK = new EnderScreenBlock(
                        BlockBehaviour.Properties.of()
                                .mapColor(MapColor.COLOR_BLACK)
                                .strength(1.5f, 6.0f)
                                .sound(SoundType.GLASS)
                                .lightLevel(state -> 3),
                        () -> DISPLAY_BLOCK_ENTITY);
                helper.register(DISPLAY_BLOCK_ID, DISPLAY_BLOCK);
            });

            event.register(Registries.BLOCK_ENTITY_TYPE, helper -> {
                DISPLAY_BLOCK_ENTITY = BlockEntityType.Builder.of(DisplayBlockEntity::new, DISPLAY_BLOCK).build(null);
                helper.register(DISPLAY_BLOCK_ID, DISPLAY_BLOCK_ENTITY);
            });

            event.register(Registries.ITEM, helper -> {
                DISPLAY_BLOCK_ITEM = new BlockItem(DISPLAY_BLOCK, new Item.Properties());
                DISPLAY_ROD = new DisplayRodItem(new Item.Properties().stacksTo(1));
                BLANK_ITEM = new BlankDisplayItem(new Item.Properties());
                helper.register(DISPLAY_BLOCK_ID, DISPLAY_BLOCK_ITEM);
                helper.register(DISPLAY_ROD_ID, DISPLAY_ROD);
                helper.register(BLANK_ITEM_ID, BLANK_ITEM);
            });

            event.register(Registries.CREATIVE_MODE_TAB, helper -> helper.register(TAB_ID, CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + EnderFrameLib.MODID))
                    .icon(() -> new ItemStack(DISPLAY_ROD))
                    .displayItems((params, output) -> {
                        output.accept(DISPLAY_BLOCK_ITEM);
                        output.accept(DISPLAY_ROD);
                        output.accept(BLANK_ITEM);
                    })
                    .build()));
        });
    }
}
