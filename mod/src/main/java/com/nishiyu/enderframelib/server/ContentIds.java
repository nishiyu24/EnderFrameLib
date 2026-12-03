package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.resources.ResourceLocation;

/**
 * ゲーム内から使うブロックとアイテム（{@code content.EnderFrameContent} が登録する）の ID。サーバー側の処理（{@code /ef} の
 * コマンド・制御棒のメニュー）はこの ID で引き、{@code content} の型を知らない（MOD のパッケージの向きは
 * {@code server} → {@code server.display} → {@code content}。{@code ArchitectureHealthTest#modPackageCyclesDoNotGrow}）。
 */
public final class ContentIds {

    public static final ResourceLocation DISPLAY_BLOCK = id("display_block");
    public static final ResourceLocation DISPLAY_ROD = id("display_rod");
    public static final ResourceLocation BLANK_ITEM = id("blank_item");

    private ContentIds() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, path);
    }
}
