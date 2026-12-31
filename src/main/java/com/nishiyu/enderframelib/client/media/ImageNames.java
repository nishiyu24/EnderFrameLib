package com.nishiyu.enderframelib.client.media;

import java.util.function.Predicate;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/** ページに書いてある画像の名前の読み方。ページごとに 1 つ。 */
@FunctionalInterface
public interface ImageNames {
    /** ここ（ゲームのフォルダーと資源パック）で引く名前。引かせないなら null。 */
    @Nullable String here(String src);

    /** ここに無いとき、サーバーに頼む名前。頼まないなら null。 */
    default @Nullable String atServer(String src) { return null; }

    /** サーバーに名乗る、このページの ID。 */
    default String page() { return ""; }

    /** 画像 {@code src} は、どこにも無いか、絵として読めない。描くたびに呼ばれる。 */
    default void missing(String src) { }

    /** 資源パックの画像 {@code name} を {@code read} で読む（もう覚えている画像では呼ばない）。 */
    default <T> T reading(String name, Supplier<T> read) { return read.get(); }

    /** 画像 {@code src} を取り寄せていて、待っている。描くたびに呼ばれる。 */
    default void waits(String src) { }

    /** 取り寄せていた画像のどれかが、届いたか失敗した。{@code stillWaiting} は、画像をまだ待っているか。 */
    default void arrived(Predicate<String> stillWaiting) { }
}
