package com.nishiyu.enderframelib.devtest.mcworld;

import org.jetbrains.annotations.Nullable;

/** 遊んでいる所（画面かモニター）のうち、試しのスクリプトが触る口。 */
interface Playing {
    /** 映しているワールド（まだ作れなければ null）。 */
    @Nullable WorldView view();

    /** 中のワールド（外のワールドのコピーなら null）。 */
    @Nullable InnerClient client();

    /** 本物のキーとマウスの代わりにスクリプトで動かす。 */
    void script(Body.Keys keys);
}
