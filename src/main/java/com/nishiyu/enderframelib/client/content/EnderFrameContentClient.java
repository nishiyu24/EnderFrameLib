package com.nishiyu.enderframelib.client.content;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.renderer.Surfaces;
import com.nishiyu.enderframelib.client.renderer.surface.ItemSurfaceSpec;
import com.nishiyu.enderframelib.content.BlankDisplayItem;
import com.nishiyu.enderframelib.content.EnderFrameContent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.bus.api.IEventBus;

/** {@link EnderFrameContent} のクライアント側: ディスプレイブロックの画面と、空アイテムの面を描く。 */
public final class EnderFrameContentClient {

    /** 空アイテムの面（512x384）。アイテム空間の中心に幅 0.8 で置く。 */
    private static final ItemSurfaceSpec BLANK_ITEM_SURFACE = ItemSurfaceSpec.centered(
            BlankDisplayItem.SURFACE_WIDTH, BlankDisplayItem.SURFACE_HEIGHT, 0.8f);

    private EnderFrameContentClient() {}

    public static void init(IEventBus modEventBus) {
        Surfaces.block(modEventBus, () -> EnderFrameContent.DISPLAY_BLOCK_ENTITY);
        // 面の下に敷く親モデル（サイトが無いとき・手に持っていないときはこれだけが見える）。
        // ページは手に持ったときだけ描く。スロット・地面・額縁では文字が読めないうえ、1 つごとに毎フレームページを描くと重い
        Surfaces.item(modEventBus, () -> EnderFrameContent.BLANK_ITEM, BLANK_ITEM_SURFACE,
                ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "item/blank_item_base"),
                context -> context.firstPerson()
                        || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                        || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }
}
