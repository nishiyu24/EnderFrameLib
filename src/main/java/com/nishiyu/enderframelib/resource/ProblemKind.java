package com.nishiyu.enderframelib.resource;

/** ページのエラーの種類（{@link PageProblem}）。 */
public enum ProblemKind {
    /** ページそのものが無い。 */
    PAGE,
    /** ページが使う CSS かスクリプトのファイルが無い。 */
    FILE,
    /** ページが使う画像が無いか、読めない。 */
    IMAGE,
    /** ページのスクリプトが失敗した。 */
    SCRIPT,
    /** ページの受け手・タイマー・動作の、Java のコードが失敗した。 */
    CODE,
    /** ページに書いていない動作が届いた。 */
    ACTION,
    /** ページに渡す値を読めないか、送れない。 */
    VALUE,
    /** エンジンが読まずに捨てた CSS の宣言か規則（調べるのは DevTools）。 */
    CSS
}
