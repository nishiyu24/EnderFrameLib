package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.dom.ServerPage;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのセッションの、サーバーの UI（{@code UIState}）との同期: 届いたページと値を文書へ当てる・まだ届いていないページを頼む間隔・画面の大きさを
 * 誰が決めるか（M4-6b で {@link SessionContext} から分けた。EF8-2 で、サーバーは文書を持たず、ページの本文を送るようになった）。
 */
public final class ServerSync {
    /** ページを頼み直すまでの間隔（ミリ秒）。 */
    private static final double REQUEST_INTERVAL_MS = 2000;

    private final SessionContext session;
    /** 映しているサーバーの HTML（論理の側）。 */
    private final ServerPage page = new ServerPage();
    /** 最後に受け取った「開く」の番号（{@link ClientWebManager#closeUnused} が、見終わった知らせに添える）。 */
    private volatile int received;
    /** 最後にページを頼んだゲームの時刻（まだ頼んでいなければ、どの時刻からも十分に前）。 */
    private double requestedAt = Double.NEGATIVE_INFINITY;
    /**
     * GUI など、クライアントが画面の大きさを自分で決めているセッションか。そうでない（ブロック・アイテム・ホログラムの
     * ようにワールドに貼る）セッションは、サーバーが決めたページの大きさを使う。
     */
    private boolean explicitSize;
    /** 頼んだページを待ち始めた時刻（{@link WorkTimes#now}。待っていないか、測っていなければ 0）。 */
    private volatile long waitedFrom;
    /** 次に届くページは、今の文書との違いを当てるのではなく、新しい文書に映す（{@link #readAgain}）。{@code arrived} は、新しい文書を待っているページ。 */
    private boolean again;
    private @Nullable OpenUiS2CPacket arrived;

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

    /**
     * 「開く」が届いた（Minecraft のスレッド。論理の側が当てるのは後）。
     *
     * @param template 届いてすぐ読んだテンプレート（サーバーの HTML のページなら null）
     * @param from     届いた時刻（{@link System#nanoTime}）
     * @param read     {@code template} を読み終えた時刻
     */
    public void received(int sync, @Nullable String template, long from, long read) {
        received = sync;
        WorkTimes work = session.work();
        if (waitedFrom != 0) work.ended(WorkPart.SERVER, "", waitedFrom, from);
        waitedFrom = 0;
        work.asked(from);
        if (template != null) work.ended(WorkPart.FILE, template, from, read);
    }

    int lastReceived() {
        return received;
    }

    /** ページを頼む間隔を空ける。頼むべきなら true。 */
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

    /** 新しい文書の見張りが揃った（論理の側）。待っていたページを、空の文書を 1 フレームも見せずに映す。 */
    void documentReady() {
        OpenUiS2CPacket next = arrived;
        arrived = null;
        if (next != null) show(next, null);
    }

    /** ページを初めから作り直す（論理の側）。サーバーに頼み、届くまでは今のページのまま。 */
    void readAgain() {
        again = true;
        request();
    }

    /** サーバーに、ページを頼む。 */
    void request() {
        if (waitedFrom == 0) waitedFrom = session.work().start(WorkPart.SERVER);
        ServerLink.send(new RequestUiC2SPacket(session.sessionId()));
    }

    /**
     * 届いたページと値の全体を当てる（論理の側）。同じページをもう映していれば、文書はそのままで値だけを合わせる。
     *
     * @param template テンプレート（サーバーの HTML のページなら null）
     */
    public void show(OpenUiS2CPacket packet, @Nullable ClientTemplate template) {
        fit(packet);
        ReactiveStateStore store = session.stateStore();
        if (template != null) {
            if (!session.showsTemplate(template)) session.loadTemplate(template, 0, 0);
            ServerState.open(store, packet.initialState());
            store.applyToDom();
            return;
        }
        if (again) {
            again = false;
            arrived = packet;
            session.loadNothing();
            return;
        }
        session.files().servedByServer(packet.page().at());
        boolean changed = page.show(session.dom(), packet.page());
        ServerState.open(store, packet.initialState());
        store.applyToDom();
        if (!changed) return;
        if (session.scripts() != null) session.scripts().served(packet.page().html());
        session.documentLoaded();
        session.elements().loaded();
        applied();
    }

    /** 当てた本文の新しい節に、値と結び付きをコピーする。 */
    private void applied() {
        session.stateStore().reapply();
        session.bindings().rescan(session.dom().getDocumentElement());
        session.bindings().applyVariablesNow(session.env());
        session.view().requestFrame();
    }

    /** 今のページの本文を {@code from} から {@code to} に書き替えて、違う所だけを文書に当てる（開発のツール。EF13-9。論理の側）。ファイルには書かない。 */
    public void rewrite(String from, String to) {
        page.rewrite(session.dom(), from, to);
        applied();
    }

    /** サーバーが送ったページの本文（{@link #rewrite} の後なら、直した方。サーバーの HTML のページでなければ空。論理の側）。 */
    public String html() { return page.html(); }

    /** 文書はもう直してある: サーバーが同じ本文を送ってきたときに、もう一度当てないようにするだけ。 */
    public void rewritten(String from, String to) { page.keepUp(session.dom(), from, to); }

    /** サーバーが決めた大きさにする。画面が自分で決めた大きさは、面として開くときだけ替える。HUD はいつも窓に合わせる。 */
    private void fit(OpenUiS2CPacket packet) {
        int w = packet.width(), h = packet.height();
        if (packet.placement() == UiPlacement.HUD) markExplicitSize();
        if (w > 0 && h > 0 && (!explicitSize || packet.placement() == UiPlacement.SURFACE)) session.resize(w, h, session.devicePixelRatio());
    }
}
