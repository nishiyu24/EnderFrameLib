package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

/** 文書 1 つの、スクリプトの実行の場。ページの論理の側だけで使う。 */
public interface PageScriptRealm {

    /**
     * スクリプト 1 つを動かす。書き間違いと時間切れは {@link PageScriptHost#failed} に知らせ、投げない。
     *
     * @param file 知らせに出すファイルの名前
     * @param line {@code code} の 1 行目が、そのファイルの何行目か
     */
    void run(String code, String file, int line);

    /** 開発ツールで打ったコードを、大域で動かす。答えは {@link PageScriptHost#log} へ（{@link PageConsole#type}）。 */
    void type(String code, @Nullable Element chosen);
}
