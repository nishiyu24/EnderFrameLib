package com.nishiyu.enderframelib.devtest.mcworld;

import org.jetbrains.annotations.Nullable;

/** 遊んでいる所（画面かモニター）のうち、試しの台本が触る口。 */
interface Playing {
    /** 映している世界（まだ作れなければ null）。 */
    @Nullable WorldView view();

    /** 中の世界（外の世界の写しなら null）。 */
    @Nullable InnerClient client();

    /** 本物のキーとマウスの代わりに台本で動かす。 */
    void script(Body.Keys keys);
}
