package com.nishiyu.enderframelib.devtools.page;

import java.util.Locale;

/**
 * CSS の本文に書いてある宣言 1 つ（EF13-1）。場所は、本文の初めからの字の数。
 *
 * @param name      名前（小文字。{@code --x} は書いたまま）
 * @param value     書いた値（{@code !important} も。コメントと改行は空白 1 つ）
 * @param line      初めの字の行（本文の初めが 1）
 * @param from      名前の初め
 * @param valueFrom 値の初め
 * @param to        値の終わり
 * @param end       {@code ;} の次（書いていなければ {@link #to}）
 */
public record CssDeclaration(String name, String value, int line, int from, int valueFrom, int to, int end) {

    static String name(String written) { return written.startsWith("--") ? written : written.toLowerCase(Locale.ROOT); }

    public boolean important() { return value.matches("(?is).*!\\s*important"); }

    /** {@code !important} を除いた値（空白の数は比べない）。 */
    String plain() { return plain(value.replaceFirst("(?is)\\s*!\\s*important$", "")); }

    static String plain(String value) { return value.replaceAll("\\s+", " ").strip(); }
}
