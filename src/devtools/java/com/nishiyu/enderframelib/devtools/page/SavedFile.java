package com.nishiyu.enderframelib.devtools.page;

/**
 * 保存しようとしたファイル 1 つ（EF13-1）。
 *
 * @param at   ファイルの名前
 * @param said どうなったか（言語の鍵。{@code %s} はファイルの名前）
 * @param done 書いたか
 */
public record SavedFile(String at, String said, boolean done) {}
