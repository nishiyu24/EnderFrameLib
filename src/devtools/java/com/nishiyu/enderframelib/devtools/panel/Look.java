package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** パネルで見ている物（EF13-16）: ページ 1 枚か、ゲームの画面。Minecraft のスレッドだけ。 */
interface Look {
    /** 読み直す最短の間隔（ミリ秒）。使う人が木を触ったときは、すぐ読む。 */
    int EVERY_MS = 300;

    /** 欄での印（ページなら、セッションの ID）。 */
    String id();

    /** 木と、選んだ物の中身を読む（要素のタブを出している間、毎フレーム）。 */
    void read(long time);

    Branches<?> tree();

    /** 木の行を押した。 */
    void press(Outline.Row<?> row, boolean fold);

    /** 木の行の上にポインターがある（行の外なら null）。 */
    void over(@Nullable Object at);

    /** 選んだ物と、ポインターを当てている物。 */
    @Nullable PageMarks.Spot chosen();

    @Nullable PageMarks.Spot pointed();

    /** 選んだ物の中身（{@code panel.html} の {@code details} の行）。{@code part} はタブの名前。 */
    List<Map<String, String>> details(String part);

    /** 選んだ物のボックスの図（無ければ null）。 */
    @Nullable Map<String, String> box();

    /** 見るのをやめる（別の物を見る・パネルを閉じた）。見ていた物に、何も残さない。 */
    void rest();
}
