package com.nishiyu.enderframelib.devtools.time;

/** ページの時間を分ける段（EF13-5）。1 つの時刻には、いつも 1 つの段だけがある。 */
public enum PageStage {
    SERVER("waiting for the server"),
    TURN("waiting for the turn of the page"),
    FILE("reading files"),
    VIEW("making the view"),
    JOB("asked work"),
    HTML("reading HTML and CSS, other work of the page"),
    SCRIPT("scripts"),
    VALUES("putting values in"),
    STYLE("styles and boxes"),
    LAYOUT("layout"),
    PICTURE("building the picture"),
    DRAW("drawing (CPU)"),
    REST("waiting for the next frame, other");

    /** 英語の名前（AI のツールが使う。人には、{@link #key} の訳）。 */
    public final String english;

    PageStage(String english) { this.english = english; }

    /** 言語ファイルの鍵の終わりで、色の名前。 */
    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }
}
