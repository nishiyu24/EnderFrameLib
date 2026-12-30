package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.display.BlankDisplayItem;
import com.nishiyu.enderframelib.devtools.display.DisplayContent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

/** {@link DisplayContent} のクライアント側: ディスプレイブロックの画面と、空アイテムの面を描く。 */
public final class DisplaySurfaces {

    /** 空アイテムの面（512x384）。アイテム空間の中心に幅 0.8 で置く。 */
    private static final ItemSurfaceSpec BLANK_ITEM_SURFACE = ItemSurfaceSpec.centered(
            BlankDisplayItem.SURFACE_WIDTH, BlankDisplayItem.SURFACE_HEIGHT, 0.8f);

    private DisplaySurfaces() {}

    public static void init() {
        Surfaces.block(() -> DisplayContent.DISPLAY_BLOCK_ENTITY);
        // 面の下に敷く親モデル（サイトが無いとき・手に持っていないときはこれだけが見える）。
        // ページは手に持ったときだけ描く。スロット・地面・額縁では文字が読めないうえ、1 つごとに毎フレームページを描くと重い
        Surfaces.item(() -> DisplayContent.BLANK_ITEM, BLANK_ITEM_SURFACE,
                ResourceLocation.fromNamespaceAndPath(DevTools.MODID, "item/blank_item_base"),
                context -> context.firstPerson()
                        || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                        || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }
}
