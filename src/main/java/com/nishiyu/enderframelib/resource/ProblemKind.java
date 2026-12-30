package com.nishiyu.enderframelib.resource;

/** 頁の間違いの種類（{@link PageProblem}）。 */
public enum ProblemKind {
    /** 頁そのものが無い。 */
    PAGE,
    /** 頁が使う CSS かスクリプトのファイルが無い。 */
    FILE,
    /** 頁が使う画像が無いか、読めない。 */
    IMAGE,
    /** 頁のスクリプトが失敗した。 */
    SCRIPT,
    /** 頁の受け手・タイマー・動作の、Java のコードが失敗した。 */
    CODE,
    /** 頁に書いていない動作が届いた。 */
    ACTION,
    /** 頁に渡す値を読めないか、送れない。 */
    VALUE,
    /** エンジンが読まずに捨てた CSS の宣言か規則（調べるのは DevTools）。 */
    CSS
}
