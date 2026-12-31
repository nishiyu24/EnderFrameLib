package com.nishiyu.enderframelib.client;

/** {@link WorkTimes} が測る仕事の種類。初めの 3 つは待つ時間で、ほかの仕事と重なりうる。 */
public enum WorkPart {
    /** サーバーに頼んだページが届くまで。 */
    SERVER,
    /** 論理の側に頼んだ仕事の番が来るまで。 */
    TURN,
    /** 画像が届くまで。 */
    IMAGE,
    /** ページの HTML・CSS・スクリプトのファイルを読む。 */
    FILE,
    /** 資源パックの画像を読んで、画素にする（ページを組むか描く途中で、初めて要ったとき）。 */
    PICTURE,
    /** ビューを作る。 */
    VIEW,
    /** 論理の側に頼まれた仕事 1 つ（入力・ページを結ぶ・値）。{@link #FRAME} とは重ならない。 */
    JOB,
    /** 論理の 1 フレーム。 */
    FRAME,
    /** ページのスクリプトと、初めのスクリプトの前に JavaScript を動かす用意（{@link #JOB} か {@link #FRAME} の中）。 */
    SCRIPT,
    /** 値を文書に入れる（{@link #JOB} か {@link #FRAME} の中）。 */
    VALUES,
    /** 絵を描き直す（描画のスレッド）。 */
    DRAW
}
