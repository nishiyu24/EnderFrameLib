package com.nishiyu.enderframelib.devtools.page;

/**
 * 頁の CSS の本文の、どれか。中の宣言を書き替えても替わらない。
 *
 * @param written 頁に書いてあるファイルの名前（{@link Kind#FILE} だけ）
 * @param index   頁の HTML の、CSS の書いてある所の番号（{@link Kind#PAGE} なら、文書の {@code <style>} の番号。ファイルに見つからない {@code style="…"} は −1）
 */
record SheetId(Kind kind, String written, int index) {
    enum Kind {
        /** CSS のファイル。 */
        FILE,
        /** 頁の HTML のファイルの {@code <style>}。 */
        STYLE,
        /** {@code style="…"}。 */
        ATTRIBUTE,
        /** HTML のファイルがここに無い頁の {@code <style>}。 */
        PAGE
    }
}
