package com.nishiyu.enderframelib.client;

/** サーバーを通さずに開いた頁の持ち主（EF12-4）。セッションは画面か HUD に出ている間だけあり、頁の値と操作の受け手は持ち主が持つ。 */
public interface PageOwner {
    /**
     * 頁の操作のうち、サーバーへ送ると書いていないもの（{@code onclick="buy:3"}。論理の側から呼ぶ）。
     *
     * @param eventName {@code onclick} など
     * @param value     イベントの値（操作に引数が書いてあれば、そちらが勝つ）
     */
    void action(String elementId, String eventName, String written, String value);

    /** セッション {@code session} が閉じた（Minecraft のスレッド。画面を閉じた・ワールドを離れた・HUD を消した）。 */
    void closed(SessionContext session);
}
