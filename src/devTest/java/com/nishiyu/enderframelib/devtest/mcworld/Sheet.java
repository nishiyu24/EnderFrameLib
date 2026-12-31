package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.host.View;
import java.util.concurrent.Executor;
import org.jetbrains.annotations.Nullable;

/** 遊びの中身を映すページ（{@code assets/mcworld/world.html}）1 枚。Minecraft の画面に開いたページと、ワールドに置いたモニターのページがある。{@link #execute} は、仕事を論理の側へ渡す。 */
interface Sheet extends Executor {
    /** ページのビュー（まだ無い・閉じた後は null）。DOM に触ってよいのは {@link #execute} の中だけ。 */
    @Nullable
    View view();

    /** ページの幅（画素。Minecraft のスレッド）。 */
    int width();

    /** ページの高さ（画素。Minecraft のスレッド）。 */
    int height();
}
