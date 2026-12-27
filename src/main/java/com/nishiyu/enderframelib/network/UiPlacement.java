package com.nishiyu.enderframelib.network;

import org.jetbrains.annotations.ApiStatus;

/** 「開く」パケットの頁を、クライアントがどこに出すか。 */
@ApiStatus.Internal
public enum UiPlacement {
    /** 中身だけを渡す（頼みへの答え・頁の差し替え）。どこに映すかは、もう映している側が決めている。 */
    CONTENT,
    /** GUI の画面として開く。 */
    SCREEN,
    /** HUD に出す。 */
    HUD,
    /** 世界の面として映す（サーバーが閉じるまで、クライアントは捨てない）。 */
    SURFACE
}
