package com.nishiyu.enderframelib.client;

/**
 * セッションを借りる側（{@link SessionUse}）。サーバーのページを映すワールドの面は、返す合図が無いので、ここに入れずに描いた時刻で見る。
 */
public enum SessionUser {
    /** GUI の画面（{@link ScreenHold}）。 */
    SCREEN,
    /** 表示中の HUD。 */
    HUD,
    /** サーバーが面として開いたテンプレート（面が無くなると、サーバーがセッションを捨てさせる）。 */
    SURFACE
}
