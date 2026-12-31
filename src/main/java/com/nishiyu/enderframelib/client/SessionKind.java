package com.nishiyu.enderframelib.client;

/**
 * セッションの文書の種類（EF8-1）。文書を入れるとき（サーバーのページは、待ち始めるとき）に決まり、替えるには文書を入れ直す。
 */
public enum SessionKind {
    /** 手元の HTML。文書も状態もクライアントが持つ。 */
    LOCAL,
    /** サーバーのページ。届いた HTML を読み、値と動作はサーバーの状態（{@code UIState}）とやり取りする。まだ無ければ頼む。 */
    SERVER,
    /** 手元のテンプレートと、サーバーの状態（{@code UIState}）。操作はサーバーの状態へ送る。{@link PageOwner} のあるページ（EF12-4）では、値も操作も手元の持ち主のもの。 */
    TEMPLATE
}
