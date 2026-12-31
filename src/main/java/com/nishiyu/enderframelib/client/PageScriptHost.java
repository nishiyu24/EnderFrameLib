package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;
import java.util.List;

/** 実行の場が、ページに聞くことと知らせること。 */
public interface PageScriptHost {
    /** 開発ツールで打ったコードの、ファイルの名前の代わり。 */
    String TYPED = "console";

    /** 今もスクリプトを動かしてよいページか。スクリプト・受け手・タイマーを呼ぶたびに聞く。 */
    boolean allowed();

    void failed(String message, String file, int line);

    /**
     * {@code console.log} など。
     *
     * @param elements 値の中にあった要素
     * @param line     呼んだ所（分からなければ、{@code file} が空か、0）
     */
    void log(ConsoleLevel level, String text, List<Element> elements, String file, int line);

    /** {@code console.clear}。 */
    void clearLog();

    /** {@code localStorage}。 */
    KeptValues storage();

    /** スクリプトが動いた時間を知らせる所。 */
    WorkTimes work();
}
