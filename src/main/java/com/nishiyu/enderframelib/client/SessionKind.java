package com.nishiyu.enderframelib.client;

/**
 * セッションの文書の種類（EF8-1）。文書を入れるとき（サーバーの文書は、待ち始めるとき）に決まり、替えるには文書を入れ直す。
 */
public enum SessionKind {
    /** 手元の HTML。文書も状態もクライアントが持つ。 */
    LOCAL,
    /** サーバーの文書の写し。届いた木と差分を当て、足りなければ同期を頼む。 */
    SERVER,
    /** 手元のテンプレートと、サーバーの状態（{@code UIState}）。操作はサーバーの状態へ送る。 */
    TEMPLATE
}
