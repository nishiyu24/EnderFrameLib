package com.nishiyu.enderframelib.devtools.page;

/**
 * ページの CSS の本文の、どれか。中の宣言を書き替えても替わらない。
 *
 * @param written ページに書いてあるファイルの名前（{@link Kind#FILE} だけ）
 * @param index   ページの HTML の、CSS の書いてある所の番号（{@link Kind#PAGE} なら、文書の {@code <style>} の番号。ファイルに見つからない {@code style="…"} は −1）
 */
record SheetId(Kind kind, String written, int index) {
    enum Kind {
        /** CSS のファイル。 */
        FILE,
        /** ページの HTML のファイルの {@code <style>}。 */
        STYLE,
        /** {@code style="…"}。 */
        ATTRIBUTE,
        /** HTML のファイルがここに無いページの {@code <style>}。 */
        PAGE
    }
}
