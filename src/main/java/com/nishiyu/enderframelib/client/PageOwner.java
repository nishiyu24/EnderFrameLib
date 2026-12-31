package com.nishiyu.enderframelib.client;

/** サーバーを通さずに開いたページの持ち主（EF12-4）。セッションは画面か HUD に出ている間だけあり、ページの値と操作の受け手は持ち主が持つ。 */
public interface PageOwner {
    /**
     * ページの操作のうち、サーバーへ送ると書いていないもの（{@code onclick="buy:3"}。論理の側から呼ぶ）。{@link #takesServerActions} なら、全て。
     *
     * @param eventName {@code onclick} など
     * @param value     イベントの値（操作に引数が書いてあれば、そちらが勝つ）
     */
    void action(String elementId, String eventName, String written, String value);

    /** サーバーへ送ると書いた操作（{@code onclick="server:buy:3"}）も、送らずに受けるか。 */
    boolean takesServerActions();

    /** ツールが自分のために開いたページか（DevTools のパネル）。ページの一覧にも、計測にも、数えない（EF13-12）。 */
    default boolean isTool() { return false; }

    /** 直されたファイルをページに出す直前（Minecraft のスレッド）。ページは、まだ前の姿。 */
    void beforeNewFiles();

    /** セッション {@code session} が閉じた（Minecraft のスレッド。画面を閉じた・ワールドを離れた・HUD を消した）。 */
    void closed(SessionContext session);
}
