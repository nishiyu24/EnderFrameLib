package com.nishiyu.enderframelib.resource;

import org.jetbrains.annotations.Nullable;

/**
 * ページの本文と、その出どころ（EF10-4）。本文が無ければ {@link #NONE}。
 *
 * @param at 読んだファイルの名前（{@code ns:ui/shop.html}。ページの中の相対の名前は、ここから見る。{@link PageNames}）。ファイルでなければ null
 */
public record SourcedText(String text, PageOrigin origin, @Nullable String at) {
    public static final SourcedText NONE = new SourcedText("", PageOrigin.SERVER, null);

    /** 手元の本文（無ければ {@link #NONE}）。 */
    public static SourcedText own(@Nullable String text) { return own(text, null); }

    /** 手元のファイル {@code at} の本文（無ければ {@link #NONE}）。 */
    public static SourcedText own(@Nullable String text, @Nullable String at) {
        return text == null || text.isEmpty() ? NONE : new SourcedText(text, PageOrigin.OWN, at);
    }

    /** Java が渡した本文。MOD が自分で書いたのか、サーバーから受け取ったのかは分からない。 */
    public static SourcedText unknown(@Nullable String text) {
        return text == null || text.isEmpty() ? NONE : new SourcedText(text, PageOrigin.SERVER, null);
    }

    public boolean isEmpty() { return text.isEmpty(); }
}
