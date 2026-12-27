package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.ServerPage;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのセッションの、サーバーの UI（{@code UIState}）との同期: 届いた頁と値を文書へ当てる・まだ届いていない頁を頼む間隔・画面の大きさを
 * 誰が決めるか（M4-6b で {@link SessionContext} から分けた。EF8-2 で、サーバーは文書を持たず、頁の本文を送るようになった）。
 */
public final class ServerSync {
    /** 頁を頼み直すまでの間隔（ミリ秒）。 */
    private static final double REQUEST_INTERVAL_MS = 2000;
    /** 大きさを決めずに出した HUD（CSS px）。 */
    private static final int HUD_W = 1280, HUD_H = 720;

    private final SessionContext session;
    /** 映しているサーバーの HTML（論理の側）。 */
    private final ServerPage page = new ServerPage();
    /** 最後に受け取った「開く」の番号（{@link ClientWebManager#closeUnused} が、見終わった知らせに添える）。 */
    private volatile int received;
    /** 最後に頁を頼んだゲームの時刻（まだ頼んでいなければ、どの時刻からも十分に前）。 */
    private double requestedAt = Double.NEGATIVE_INFINITY;
    /**
     * GUI など、クライアントが画面の大きさを自分で決めているセッションか。そうでない（ブロック・アイテム・ホログラムの
     * ように世界に貼る）セッションは、サーバーが決めた頁の大きさを使う。
     */
    private boolean explicitSize;

    ServerSync(SessionContext session) {
        this.session = session;
    }

    /** 画面の大きさをクライアントが自分で決めているか。 */
    public boolean isExplicitSize() {
        return explicitSize;
    }

    public void markExplicitSize() {
        explicitSize = true;
    }

    /** 「開く」が届いた（Minecraft のスレッド。論理の側が当てるのは後）。 */
    public void received(int sync) {
        received = sync;
    }

    int lastReceived() {
        return received;
    }

    /** 頁を頼む間隔を空ける。頼むべきなら true。 */
    public boolean shouldRequestSync() {
        double now = session.nowMs();
        if (now - requestedAt <= REQUEST_INTERVAL_MS) return false;
        requestedAt = now;
        return true;
    }

    /** 文書が替わった（論理の側）。 */
    void documentReplaced() {
        page.forget();
    }

    /**
     * 届いた頁と値の全体を当てる（論理の側）。同じ頁をもう映していれば、文書はそのままで値だけを合わせる。
     *
     * @param template テンプレートの HTML（サーバーの HTML の頁なら null）
     */
    public void show(OpenUiS2CPacket packet, @Nullable String template) {
        fit(packet);
        ReactiveStateStore store = session.stateStore();
        if (template != null) {
            if (!session.showsTemplate(template)) {
                session.loadTemplate(template, 0, 0);
                store.markAllDirty(); // ストアは前の値を覚えたまま。値が同じでも、新しい文書に当て直す
            }
            ServerState.open(store, packet.initialState());
            store.applyToDom();
            return;
        }
        boolean changed = page.show(session.dom(), packet.page());
        ServerState.open(store, packet.initialState());
        store.applyToDom();
        if (!changed) return;
        session.documentLoaded();
        store.reapply();
        session.bindings().rescan(session.dom().getDocumentElement());
        session.bindings().applyVariablesNow(session.env());
        session.view().requestFrame();
    }

    /** サーバーが決めた大きさにする。画面が自分で決めた大きさは、面として開くときだけ替える。 */
    private void fit(OpenUiS2CPacket packet) {
        int w = packet.width(), h = packet.height();
        if (packet.placement() == UiPlacement.HUD && (w <= 0 || h <= 0)) {
            w = HUD_W;
            h = HUD_H;
        }
        if (w > 0 && h > 0 && (!explicitSize || packet.placement() == UiPlacement.SURFACE)) session.resize(w, h, session.devicePixelRatio());
    }
}
