package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.content.McHostElements;
import io.github.bulixengine.common.Document;
import io.github.bulixengine.common.HostedViews;
import io.github.bulixengine.core.dom.DeclarativeBindings;
import io.github.bulixengine.core.dom.node.HtmlDocument;
import io.github.bulixengine.core.dom.node.HtmlNode;
import io.github.bulixengine.core.dom.node.Ownership;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 1つのWebセッション（GUI画面、コンテナ画面、ブロック面、HUD、アイテム等）に関するクライアント状態。
 *
 * <p>DOM・スタイル・レイアウト・スクロール・フォーカス・入力・描画は公開の {@link View}（{@link #view()}。PUBLIC_API_DESIGN の M6f-7C）が持つ。
 * ここは Minecraft 側にしかないもの（論理の側の直列の列、サーバー同期、HUD、キャンバス、リアクティブ状態、テンプレート変数の記録）を足す。
 * 公開の口がまだ無いもの（束縛・インラインの動作名・宣言した転送・書体・画像・ホストが描く中身・計測器）は 7D の橋
 * {@link HostedViews} のフックで渡す。</p>
 *
 * <p>論理の側（DOM・タイマー・入力の振り分け・組み立て）は全て {@link #post} の列の上で動く（決定 CE。共有の実行器の上でセッションごとに
 * 1 つずつ）。描画の側（Minecraft の描画スレッド）は確定したフレーム（{@link #frame}）と、ビューの描画（{@code render}・{@code texture}）だけを
 * 使う。</p>
 */
public final class SessionContext {

    /** 文書が大きさを決める前の既定の大きさ（CSS px）。 */
    static final int DEFAULT_W = 854, DEFAULT_H = 480;

    private final String sessionId;
    private final SessionLoop loop = new SessionLoop(ClientLogicThreads.executor());
    private final View view;
    private final SessionInput input;
    private final ReactiveStateStore stateStore;
    /** Minecraft のサーバーとの同期（所有・ヘッドレス・受けた木・画面の大きさ。M4-6b で分けた）。 */
    private final ServerSync sync = new ServerSync(this);
    private final Map<String, Canvas2DContext> canvases = new ConcurrentHashMap<>();
    private final Map<String, WebSceneContext> scenes = new ConcurrentHashMap<>();
    /** ゴーストの品物とエンティティの上に描く要素（論理の側。文書の変化だけで覚え直す）。 */
    private final MarkedElements ghosts = new MarkedElements(MarkedElements.GHOST_ITEM);
    private final MarkedElements mounts = new MarkedElements(MarkedElements.MOUNT_ENTITY);
    private final MarkedElements videoElements = new MarkedElements("src", "video[src]");
    private final LiveHostContent liveContent = new LiveHostContent();
    private long videosVersion = -1;
    private List<SessionFrame.Video> videos = List.of();
    private long mountsVersion = -1;
    private List<ElementHandle> mountHandles = List.of();

    /** HUD・追跡表示の設定（論理の側が文書を読んだときに結ぶ。Minecraft のスレッドは購読と照準のデータを集めるときに読む）。 */
    private volatile HudTemplateConfig hudConfig = null;
    /** HUD のテンプレートへ最後に写した照準のデータ（Minecraft のスレッドが集めて比べる。論理の側は文書を閉じたときに捨てる）。 */
    private volatile Map<String, String> lastHudData = null;
    private volatile TrackerEntry trackerEntry = null;

    /** テンプレート変数（{@code ClientLocalEnvProvider}）を最後に更新した時刻・使っている鍵・最後に書いた値（文書を捨てると消える）。 */
    private volatile long envLastUpdate = 0L;
    private volatile Set<String> envUsedKeys = null;
    private Map<String, String> envApplied = null;
    /** Minecraft のスレッドが最後に写したテンプレート変数の値（{@link #requestTick}。まだ無ければ null。M3f-9b）。 */
    private volatile Map<String, String> env = null;
    /** フレームの頼み（{@link #requestTick}）を列へ入れ済みか（1 つにまとめる）と、その時刻。 */
    private final AtomicBoolean tickQueued = new AtomicBoolean();
    private volatile long tickAt;
    /** ビューの時刻（最後にビューへ渡したゲームの時刻。ミリ秒）。 */
    private volatile long nowMs;
    /** ビューの細かさ（1 CSS px の画素数。最後に頼んだ値）。 */
    private volatile float dpr = 1f;
    /** ビューに最後に渡した細かさ（Minecraft のスレッドだけが読み書きする）。 */
    private float viewDpr = 1f;
    /** 利用者の API が登録した時計（番号 → 登録。{@link ClientScheduler}。セッションと共に消える）。 */
    final java.util.Map<Integer, ClientScheduler.Entry> apiTimers = new java.util.concurrent.ConcurrentHashMap<>();
    /** 論理の側が最後に確定したフレームと事実（描画の側が読む唯一の欄）。 */
    private volatile SessionFrame frame = SessionFrame.empty(DEFAULT_W, DEFAULT_H);

    public SessionContext(String sessionId) {
        this.sessionId = sessionId;
        // ストアを先に作る: ビューは作る途中で空の文書を入れ、その前の文書の片付け（{@link #onClose}）を呼ぶ
        this.stateStore = new ReactiveStateStore(sessionId);
        this.view = ClientViews.create(DEFAULT_W, DEFAULT_H, 1f,
                b -> b.extension(new McHostElements()).extension(HostedViews.extension(new Hooks())));
        this.input = new SessionInput(this);
    }

    /** このセッションの公開のビュー（大きさ・描画・入力・当たり・フレーム）。DOM は論理の側（{@link #post}）から触る。 */
    public View view() {
        return view;
    }

    public String sessionId() {
        return sessionId;
    }

    // ------------------------------------------------------------------
    // 論理の側の列
    // ------------------------------------------------------------------

    /** 論理の側で {@code task} を動かす（入れた順。Minecraft のスレッド・ネットワーク・API から DOM とビューを触る口）。 */
    public void post(Runnable task) {
        loop.post(() -> inView(task));
    }

    /** 論理の側で {@code task} を動かす: 論理の側の上からならそのまま、ほかのスレッドからなら入れて順に動かす。 */
    public void onLogic(Runnable task) {
        if (loop.onLogicThread()) task.run();
        else post(task);
    }

    /** 今のスレッドがこのセッションの論理の側か。 */
    public boolean onLogicThread() {
        return loop.onLogicThread();
    }

    /** 論理の側の答え（すぐ答えられなければ {@code fromFrame}。確定したフレームから答える）。 */
    public <T> T answer(Supplier<T> logic, Supplier<T> fromFrame) {
        if (loop.onLogicThread()) return logic.get();
        return loop.answer(() -> {
            Object[] out = new Object[1];
            boolean[] ran = new boolean[1];
            inView(() -> {
                out[0] = logic.get();
                ran[0] = true;
            });
            @SuppressWarnings("unchecked") T t = ran[0] ? (T) out[0] : fromFrame.get();
            return t;
        }, fromFrame);
    }

    /**
     * 入力 {@code e} をビューへ渡す（ホストのスレッドから）。論理の側が空いていればその場で処理して結果を返し、塞がっていれば列に入れて
     * {@code fromFrame}（確定したフレームからの答え）を返す。
     */
    public io.github.bulixengine.host.InputResult dispatch(io.github.bulixengine.host.HostInput e,
                                                           Supplier<io.github.bulixengine.host.InputResult> fromFrame) {
        if (loop.onLogicThread()) { // ビューの仕事の中から: 今の仕事の後に処理する
            view.input().dispatch(e);
            return fromFrame.get();
        }
        io.github.bulixengine.host.InputResult[] out = new io.github.bulixengine.host.InputResult[1];
        boolean ran = loop.answer(() -> {
            out[0] = view.input().dispatch(e).toCompletableFuture().getNow(null);
            return true;
        }, () -> false);
        if (!ran) {
            loop.post(() -> view.input().dispatch(e));
            return fromFrame.get();
        }
        return out[0] != null ? out[0] : fromFrame.get();
    }

    /** ビューの論理の側の仕事として {@code task} を動かす（ビューの文脈・文書のマイクロタスクの checkpoint。閉じたビューでは動かない）。 */
    private void inView(Runnable task) {
        view.post(w -> task.run()).whenComplete((v, e) -> {
            if (e != null && !(e instanceof java.util.concurrent.CancellationException)) {
                com.nishiyu.enderframelib.EnderFrameLib.LOGGER.error("[EnderFrameLib] session '{}' logic task failed", sessionId, e);
            }
        });
    }

    // ------------------------------------------------------------------
    // フレーム
    // ------------------------------------------------------------------

    /** 論理の側が最後に確定したフレームと事実（描画の側の口）。 */
    public SessionFrame frame() {
        return frame;
    }

    /** ビューの時刻（最後にビューへ渡したゲームの時刻）。 */
    public long nowMs() {
        return nowMs;
    }

    /**
     * 次のフレームを論理の側に頼む（Minecraft の描画の合図ごと。溜まった頼みは 1 回の {@link #tick} にまとめる）。{@code timestampMs} は
     * ゲームの時刻（{@code requestAnimationFrame} とタイマーの時刻）。
     */
    void requestTick(long timestampMs, Map<String, String> env) {
        applyPendingSize(); // 論理の仕事が頼んだ大きさ（フレームの始め。論理の外）
        tickAt = timestampMs;
        if (env != null) this.env = env;
        if (tickQueued.compareAndSet(false, true)) loop.post(this::tick);
    }

    /**
     * Minecraft のスレッドが今テンプレート変数を写して渡すべきか（文書が変数を使っていないと分かっていれば写さない。写すのは 100 ms に
     * 1 回まで）。論理の側が書く欄を読むだけの見込みで、外れても次のフレームで直る。
     */
    boolean wantsEnv(long nowMs) {
        Set<String> keys = envUsedKeys;
        return (keys == null || !keys.isEmpty()) && nowMs - envLastUpdate >= ClientLocalEnvProvider.ENV_INTERVAL_MS;
    }

    /** Minecraft のスレッドが最後に写したテンプレート変数の値（まだ無ければ null）。 */
    public Map<String, String> env() {
        return env;
    }

    /**
     * 1 フレームの論理の側（列の上。ビューの仕事の外）: テンプレート変数を写し、ビューの論理の 1 フレーム（{@code requestAnimationFrame}・
     * タイマー・組み立て・確定）を進め、描画の側へ事実を公開する。
     */
    private void tick() {
        tickQueued.set(false);
        long at = tickAt;
        nowMs = at;
        inView(() -> {
            tickTemplateVariables();
            if (sync.isServerManaged()) HostedViews.applyLocalOverrides(view); // サーバーの変異が上書きした、まだ送っていない入力の文字を戻す
            liveContent.invalidate(view, view.window().getDocument()); // 時刻で動く Minecraft の中身を描き直させる
        });
        view.stepLogic(at);
        inView(this::publish);
    }

    /** 確定したフレームと描画の側の事実を公開する（論理の側）。 */
    private void publish() {
        FrameSnapshot committed = view.frames().committed().orElse(null);
        var doc = view.window().getDocument();
        List<SessionFrame.Ghost> ghostList = new ArrayList<>();
        ghosts.forEach(doc, (el, item) -> ghostList.add(new SessionFrame.Ghost(view.elements().handle(el), item)));
        List<Element> mounted = mounts.elements(doc);
        if (mounts.version() != mountsVersion) { // 印の要素が出入りしたときだけハンドルを作り直す
            mountsVersion = mounts.version();
            List<ElementHandle> handles = new ArrayList<>(mounted.size());
            for (Element el : mounted) handles.add(view.elements().handle(el));
            mountHandles = List.copyOf(handles);
        }
        List<Element> videoList = videoElements.elements(doc);
        if (videoElements.version() != videosVersion) { // 動画の要素が出入りしたときだけ作り直す（属性の loop・muted は出入りの時の値）
            videosVersion = videoElements.version();
            List<SessionFrame.Video> out = new ArrayList<>(videoList.size());
            for (Element el : videoList) out.add(new SessionFrame.Video(el.getAttribute("src"), el.hasAttribute("loop"), el.hasAttribute("muted")));
            videos = List.copyOf(out);
        }
        boolean editing = view.input().focus().map(io.github.bulixengine.host.FocusInfo::textEntry).orElse(false);
        SessionFrame next = new SessionFrame(committed, view.width(), view.height(), mountHandles, List.copyOf(ghostList), editing, videos);
        if (!next.equals(frame)) frame = next; // 同じ事実なら前の値を保つ（描画の側は同じフレームを読み続ける）
    }

    /**
     * 画面をこのセッションに結ぶ（論理の側。{@link ClientWebManager#initOrBindSession}）: サーバー所有の文書があれば大きさだけ合わせて
     * 使い、なければ {@code html} を読むかサーバーの同期を待つ。{@code html} を読んだら {@code true}。
     */
    boolean bind(String html, int w, int h, boolean forceReload, boolean existed) {
        if (existed) sync.markExplicitSize();
        if (!forceReload && existed && sync.isServerManaged() && document() != null) {
            requestResize(w, h);
            view.requestFrame();
            return false;
        }
        if (html != null && !html.isEmpty()) {
            loadLocalHtml(html, w, h);
            return true;
        }
        sync.markExplicitSize();
        sync.setServerManaged(true);
        requestSyncIfEmpty();
        if (document() != null) requestResize(w, h);
        return false;
    }

    /**
     * 今の文書（作者の CSS と組んだスタイルシート。MOD がまだ文書を入れていなければ null。論理の側。7D の橋）。ビューは作ったときから空の
     * 文書を持つので、読み込み・テンプレート・サーバーの木を入れたかはセッションが覚える（{@link #documentLoaded}）。
     */
    public Document document() {
        return documentLoaded ? HostedViews.document(view) : null;
    }

    /** MOD が文書を入れた（読み込み・テンプレート・サーバーの木）。閉じるまで戻さない（文書の差し替えでも入れた後の状態のまま）。 */
    void documentLoaded() {
        documentLoaded = true;
    }

    private volatile boolean documentLoaded;

    /** 公開の DOM の文書（論理の側）。 */
    public io.github.bulixengine.web.Document dom() {
        return view.window().getDocument();
    }

    /** ID が {@code id} の要素（無ければ null。論理の側。公開の DOM）。 */
    public Element element(String id) {
        return id == null || id.isEmpty() ? null : dom().getElementById(id);
    }

    /** 今の文書の根の節（まだ無ければ null。論理の側）。 */
    public HtmlNode rootNode() {
        Document d = document();
        return d != null ? d.root : null;
    }

    /** ID が {@code id} の要素（無ければ null。論理の側）。 */
    public HtmlNode findNode(String id) {
        if (id == null || id.isEmpty()) return null;
        return view.window().getDocument().getElementById(id) instanceof HtmlNode n ? n : null;
    }

    /** 文書がまだ無く、サーバーへ同期を頼んでよければ頼む（論理の側。送るのは Minecraft のスレッド）。 */
    void requestSyncIfEmpty() {
        if (document() != null || !sync.shouldRequestSync()) return;
        String id = sessionId;
        ClientLogicThreads.toGame(() -> ClientScreenInteractionManager.sendToServer(
                new com.nishiyu.enderframelib.network.WebActionC2SPacket(id, "request_sync", new CompoundTag())));
    }

    /**
     * 描く前の論理の側の準備のうち、このセッションの分（M4-6b）: テンプレート変数を環境（プレイヤーの位置など）から更新する。文書がテンプレート
     * 変数を使っていないと分かっていれば何もしない。
     */
    void tickTemplateVariables() {
        HtmlNode root = rootNode();
        if (root == null || (envUsedKeys != null && envUsedKeys.isEmpty())) return;
        ClientLocalEnvProvider.tickSessionLocalVariables(this, root);
    }

    // ------------------------------------------------------------------
    // ビューのフック（7D の橋 HostedViews）→ Minecraft 側の実装
    // ------------------------------------------------------------------

    private final class Hooks extends com.nishiyu.enderframelib.client.renderer.SessionPaint.Hooks {
        Hooks() {
            super(sessionId);
        }

        @Override
        public void documentAttached(Document document) {
            sync.applyDefaultOwnership(document);
            if (input != null && document != null) input.attach(document.dom());
        }

        @Override public void initializeBindings(HtmlNode target) { SessionContext.this.initializeBindings(target); }

        @Override public void tickLocalVariables(HtmlNode root) { ClientLocalEnvProvider.tickSessionLocalVariables(SessionContext.this, root); }

        @Override public void closed() { onClose(); }

        @Override
        public void inlineAction(Element target, String eventName, String action, String payload, int button) {
            input.inlineAction(target, eventName, action, payload, button);
        }

        @Override
        public void forwardDeclared(Element target, String eventName, String action, String payload) {
            input.sendUiEvent(target != null ? target.getId() : "", eventName, action, payload);
        }

        @Override public void pressed(Element element) { ClientScreenInteractionManager.playElementSound(element); }

        @Override public boolean mutateDomOnHover() { return ClientScreenInteractionManager.isMutateDomOnHover(); }
    }

    /** 宣言的バインディング（{@code data-bind}・仮想リスト・HUD・トラッカー）を節の部分木から探して結ぶ。 */
    void initializeBindings(HtmlNode target) {
        if (target == null) return;
        final String id = sessionId;
        DeclarativeBindings.scan(target, new DeclarativeBindings.Handler() {
            @Override
            public void bindData(String targetId, String channel, String path, String targetAttr) {
                ClientPubSubManager.registerDataBinding(id, targetId, channel, path, targetAttr);
                ClientPubSubManager.requestSubscribe(id, channel);
            }

            @Override
            public void bindVirtualList(String targetId, String channel, HtmlNode templateNode, int itemW, int itemH) {
                ClientPubSubManager.registerVirtualList(id, targetId, channel, templateNode, itemW, itemH);
                ClientPubSubManager.requestSubscribe(id, channel);
            }

            @Override
            public void bindHud(String targetId, String origDisplay, HtmlNode templateRoot, List<String> requireNbt) {
                HudBindings.bindHud(SessionContext.this, targetId, origDisplay, templateRoot, requireNbt);
            }

            @Override
            public void bindTracker(HtmlNode templateNode, double radius, double yOffset, String targetType, List<String> requireNbt) {
                HudBindings.bindTracker(SessionContext.this, templateNode, radius, yOffset, targetType, requireNbt);
            }
        });
    }

    /** ビューが文書の状態を全て捨てた: Minecraft 側の状態も捨てる。 */
    private void onClose() {
        boolean hadHudState = hudConfig != null || trackerEntry != null;

        canvases.clear();
        scenes.clear();
        envLastUpdate = 0L;
        envUsedKeys = null;
        envApplied = null;

        hudConfig = null;
        lastHudData = null;
        trackerEntry = null;

        stateStore.clearBindings();

        if (hadHudState) {
            HudBindings.requestSubscriptionSync(); // 描画の側は送り直すときに、追跡表示の残っていない記憶を捨てる
        }
    }

    /** ビューを閉じる（Minecraft の描画スレッド。GPU の資源をホストの文脈で放す）。 */
    void close() {
        view.close();
    }

    // ------------------------------------------------------------------
    // Minecraft 側だけが持つ状態
    // ------------------------------------------------------------------

    public ReactiveStateStore stateStore() {
        return stateStore;
    }

    /** Minecraft のサーバーとの同期（{@link ServerSync}）。 */
    public ServerSync sync() {
        return sync;
    }

    /** このセッションの入力処理（S4: ホストごとの座標変換の先にある唯一の入口）。 */
    public SessionInput input() {
        return input;
    }

    public Map<String, Canvas2DContext> canvases() {
        return canvases;
    }

    public Map<String, WebSceneContext> scenes() {
        return scenes;
    }

    public HudTemplateConfig hudConfig() {
        return hudConfig;
    }

    public void setHudConfig(HudTemplateConfig hudConfig) {
        this.hudConfig = hudConfig;
    }

    public Map<String, String> lastHudData() {
        return lastHudData;
    }

    public void setLastHudData(Map<String, String> lastHudData) {
        this.lastHudData = lastHudData;
    }

    public TrackerEntry trackerEntry() {
        return trackerEntry;
    }

    public void setTrackerEntry(TrackerEntry trackerEntry) {
        this.trackerEntry = trackerEntry;
    }

    public long envLastUpdate() {
        return envLastUpdate;
    }

    public void setEnvLastUpdate(long envLastUpdate) {
        this.envLastUpdate = envLastUpdate;
    }

    public Set<String> envUsedKeys() {
        return envUsedKeys;
    }

    public void setEnvUsedKeys(Set<String> envUsedKeys) {
        this.envUsedKeys = envUsedKeys;
    }

    public Map<String, String> envApplied() {
        return envApplied;
    }

    public void setEnvApplied(Map<String, String> envApplied) {
        this.envApplied = envApplied;
    }

    /** ローカルの HTML を文書にする（論理の側。画面の大きさはクライアントが決める）。 */
    public void loadLocalHtml(String html, int width, int height) {
        sync.markExplicitSize();
        requestResize(width, height);
        documentLoaded = true;
        view.load(html);
    }

    /** Headless Server State: テンプレートから作った文書を今の大きさで入れる。 */
    public void loadTemplateDocument(Document parsedDoc) {
        loadTemplateDocument(parsedDoc, 0, 0);
    }

    /** Headless Server State: テンプレートから作った文書はクライアント所有（サーバーは状態だけを送る）。大きさは 0 以下なら今の大きさ。 */
    public void loadTemplateDocument(Document parsedDoc, int width, int height) {
        if (parsedDoc == null) return;
        sync.setHeadlessState(true);
        if (width > 0 && height > 0) requestResize(width, height);
        documentLoaded = true;
        HostedViews.loadTemplateDocument(view, parsedDoc, width, height);
        Document d = document();
        if (d != null && d.root instanceof HtmlDocument live) live.setDefaultOwnership(Ownership.CLIENT);
    }

    /**
     * 画面の大きさを {@code width × height}（CSS px）にする（以後はクライアントが大きさを決める）。大きさを変えるのは描画の側（GPU の
     * 描画器を作り直す）なので、Minecraft のスレッドへ渡す。
     */
    public void requestResize(int width, int height) {
        requestResize(width, height, dpr);
    }

    /** 文書の大きさ（CSS px）と細かさを利用者が決めた値にする（サーバーの大きさで上書きしない）。 */
    public void requestResize(int width, int height, float dpr) {
        if (width <= 0 || height <= 0) return;
        sync.markExplicitSize();
        resize(width, height, dpr);
    }

    /** ビューの細かさ（最後に頼んだ値）。 */
    public float devicePixelRatio() {
        return dpr;
    }

    /** 大きさと細かさを変える（Minecraft の描画スレッドで。変わらなければ何もしない）。 */
    public void resize(int width, int height, float dpr) {
        if (width <= 0 || height <= 0 || !(dpr > 0f)) return;
        this.dpr = dpr;
        pendingSize.set(new PendingSize(width, height, dpr));
        // ビューの大きさは描画の側で変える（HostGpu の約束）。論理の側の仕事の中からは、次のフレームの始め（requestTick）で当てる
        if (!loop.onLogicThread()) ClientLogicThreads.toGame(this::applyPendingSize);
    }

    /** 文書の幅（CSS px。頼んでまだビューへ当てていない大きさがあればその値）。 */
    public int width() {
        PendingSize p = pendingSize.get();
        return p != null ? p.width() : view.width();
    }

    /** 文書の高さ（CSS px。{@link #width} と同じ）。 */
    public int height() {
        PendingSize p = pendingSize.get();
        return p != null ? p.height() : view.height();
    }

    /** 頼まれた大きさ・細かさ（まだ当てていなければ。Minecraft のスレッドが論理の外で当てる）。 */
    private record PendingSize(int width, int height, float dpr) {}

    private final java.util.concurrent.atomic.AtomicReference<PendingSize> pendingSize = new java.util.concurrent.atomic.AtomicReference<>();

    /** 頼まれた大きさを当てる（Minecraft のスレッド。論理の側の仕事の外）。同じ大きさ・細かさなら何もしない（描画器を作り直さない）。 */
    void applyPendingSize() {
        PendingSize p = pendingSize.getAndSet(null);
        if (p == null || view.isClosed() || (view.width() == p.width() && view.height() == p.height() && viewDpr == p.dpr())) return;
        viewDpr = p.dpr();
        view.resize(p.width(), p.height(), p.dpr());
    }
}
