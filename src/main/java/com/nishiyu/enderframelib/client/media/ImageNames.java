package com.nishiyu.enderframelib.client.media;

import org.jetbrains.annotations.Nullable;

/** 頁に書いてある画像の名前の読み方。頁ごとに 1 つ。 */
@FunctionalInterface
public interface ImageNames {
    /** ここ（ゲームのフォルダーと資源パック）で引く名前。引かせないなら null。 */
    @Nullable String here(String src);

    /** ここに無いとき、サーバーに頼む名前。頼まないなら null。 */
    default @Nullable String atServer(String src) { return null; }

    /** サーバーに名乗る、この頁の ID。 */
    default String page() { return ""; }

    /** 画像 {@code src} は、どこにも無いか、絵として読めない。描くたびに呼ばれる。 */
    default void missing(String src) { }
}
