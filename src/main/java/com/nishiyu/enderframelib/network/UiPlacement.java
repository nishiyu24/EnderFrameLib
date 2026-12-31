package com.nishiyu.enderframelib.network;


/** 「開く」パケットのページを、クライアントがどこに出すか。 */
public enum UiPlacement {
    /** 中身だけを渡す（頼みへの答え・ページの差し替え）。どこに映すかは、もう映している側が決めている。 */
    CONTENT,
    /** GUI の画面として開く。 */
    SCREEN,
    /** HUD に出す。 */
    HUD,
    /** ワールドの面として映す（サーバーが閉じるまで、クライアントは捨てない）。 */
    SURFACE
}
