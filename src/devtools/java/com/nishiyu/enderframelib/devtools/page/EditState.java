package com.nishiyu.enderframelib.devtools.page;

import java.util.List;

/**
 * 書き替えの今（EF13-1）。
 *
 * @param undo    元に戻せるか
 * @param redo    やり直せるか
 * @param unsaved まだファイルに書いていないファイルの名前（Java が作った HTML なら {@code HTML}）
 * @param lost    ページかファイルが読み直されて、保存する前に外れた書き替えの数（次に書き替えるまで残る）
 */
public record EditState(boolean undo, boolean redo, List<String> unsaved, int lost) {
    public static final EditState NONE = new EditState(false, false, List.of(), 0);

    /** 見せることがあるか。 */
    public boolean any() { return undo || redo || !unsaved.isEmpty() || lost > 0; }
}
