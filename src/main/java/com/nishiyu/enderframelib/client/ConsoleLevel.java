package com.nishiyu.enderframelib.client;

/** {@link PageConsole} の行の種類。 */
public enum ConsoleLevel {
    LOG, WARN,
    /** {@code console.error} と、スクリプトの失敗。 */
    ERROR,
    /** 開発ツールで打ったもの。 */
    TYPED,
    /** 打ったものの答え。 */
    ANSWER,
    /** ページを読み直した所。 */
    PAGE
}
