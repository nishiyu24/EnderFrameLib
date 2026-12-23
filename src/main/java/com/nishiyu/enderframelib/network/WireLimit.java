package com.nishiyu.enderframelib.network;

import org.jetbrains.annotations.ApiStatus;

/**
 * 1 つのパケットの NBT（{@link WireTags}）に入れてよい量。
 *
 * @param bytes 書いた後のバイト数（圧縮の前）
 * @param tags  タグの数（小さなタグを大量に並べて受け手のメモリを使い切らせない）
 * @param depth 入れ子の深さ（要素 1 段は表と一覧の 2 段になる。文書の入れ子の上限 512 段が収まる）
 */
@ApiStatus.Internal
public record WireLimit(int bytes, int tags, int depth) {
    /** サーバー → クライアント。圧縮が効かない中身でも、Minecraft の 1 パケットの上限（圧縮後 2,097,152 バイト）に収まる。 */
    public static final WireLimit TO_CLIENT = new WireLimit(2_000_000, 500_000, 1_100);
    /** クライアント → サーバー（操作 1 つの値）。 */
    public static final WireLimit TO_SERVER = new WireLimit(131_072, 1_024, 32);
}
