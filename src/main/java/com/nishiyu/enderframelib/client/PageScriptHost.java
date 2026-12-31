package com.nishiyu.enderframelib.client;

/** 実行の場が、頁に聞くことと知らせること。 */
public interface PageScriptHost {

    /** 今もスクリプトを動かしてよい頁か。スクリプト・受け手・タイマーを呼ぶたびに聞く。 */
    boolean allowed();

    void failed(String message, String file, int line);

    /** {@code console.log} など。 */
    void log(String text);

    /** {@code localStorage}。 */
    KeptValues storage();

    /** スクリプトが動いた時間を知らせる所。 */
    WorkTimes work();
}
