package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Event;
import io.github.bulixengine.common.Document;
import io.github.bulixengine.common.EngineView;
import io.github.bulixengine.common.LogicLoop;
import io.github.bulixengine.common.UiTimers;
import io.github.bulixengine.common.ViewHost;
import io.github.bulixengine.core.dom.DeclarativeBindings;
import io.github.bulixengine.core.dom.node.EventForwardDeclaration;
import io.github.bulixengine.core.dom.node.HtmlDocument;
import io.github.bulixengine.core.dom.node.HtmlNode;
import io.github.bulixengine.core.dom.node.Ownership;
import io.github.bulixengine.core.text.model.FontResolver;
import com.nishiyu.enderframelib.network.DomMutationRecord;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1つのWebセッション（GUI画面、コンテナ画面、ブロック面、HUD、アイテム等）に関するクライアント状態。
 *
 * <p>DOM・スタイル・レイアウト・スクロール・フォーカス・無効化といった Minecraft に依存しない部分は
 * コアの {@link EngineView}（{@link #view()}）が持つ。ここはビューを継がずに持ち（M4-4a）、Minecraft 側にしかないもの（描画キューへの通知、
 * フォント、NBT でのサーバー同期、入力処理、HUD、キャンバス、リアクティブ状態、テンプレート変数の更新の記録）をビューのフック
 * {@link ViewHost} と自分の欄で足す。サーバー同期の状態（サーバー所有か・ヘッドレスか・最後に受けた木の要約・同期要求の間隔・画面の大きさを
 * 誰が決めるか）はここだけが持つ（M4-1 でコアのビューから移した）。</p>
 */
public final class SessionContext {

    private final EngineView view;
    private final SessionInput input;
    private final ReactiveStateStore stateStore;
    /** Minecraft のサーバーとの同期（所有・ヘッドレス・受けた木・画面の大きさ。M4-6b で分けた）。 */
    private final ServerSync sync = new ServerSync(this);
    private final Map<String, Canvas2DContext> canvases = new ConcurrentHashMap<>();
    private final Map<String, WebSceneContext> scenes = new ConcurrentHashMap<>();
    /** シーンの外の重ね描き（ゴーストの品物の要素を覚える。論理のスレッド。M9-3B ②）。 */
    private final SessionOverlay overlay = new SessionOverlay();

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
    /**
     * ビューが次のフレームを頼んだか（{@link ViewHost#invalidated}。{@link ClientWebManager#processRenderQueue} が取って論理の側を進める）。
     * M3f-9a で、登録簿がプロセスで持っていた汚れたセッションの集合をセッションごとの頼みにした（計画書 §1.16 の外れ 9）。
     */
    private final java.util.concurrent.atomic.AtomicBoolean frameRequested = new java.util.concurrent.atomic.AtomicBoolean();
    /**
     * このセッションの論理のスレッド（M3f-9b。計画書 §1.18 決定 CE）。DOM・タイマー・入力の振り分け・組み立ては全てここで動く。実行器は
     * {@link ClientLogicThreads#executor()}（ゲームはワーカー、テストは呼び手のスレッド）。
     */
    private final LogicLoop loop = new LogicLoop(ClientLogicThreads.executor());
    /** フレームの頼み（{@link #requestTick}）を論理のスレッドへ入れ済みか（1 つにまとめる）と、その時刻。 */
    private final java.util.concurrent.atomic.AtomicBoolean tickQueued = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile double tickAt;
    /** 論理の側が最後に確定したフレームと事実（描画の側が読む唯一の欄。まだ無ければ null）。 */
    private volatile SessionFrame frame;

    public SessionContext(String sessionId) {
        this.view = new EngineView(sessionId, new Hooks());
        view.useProfiler(InGameProfiler.PROFILER); // ゲームの中の面は 1 つの表で見る
        view.logicLoop(loop); // CSSOM の問いは論理のスレッドの上なら組んでから、ほかなら確定したフレームから答える（M8-21）
        this.input = new SessionInput(this);
        this.stateStore = new ReactiveStateStore(sessionId);
    }

    /** コアのビュー（DOM・レイアウト・シーン・スクロール・無効化）。論理のスレッドだけが触る（ほかのスレッドからは {@link #post}）。 */
    public EngineView view() {
        return view;
    }

    /** 論理のスレッドで {@code task} を動かす（入れた順。Minecraft のスレッド・ネットワーク・API から DOM とビューを触る口）。 */
    public void post(Runnable task) {
        loop.post(task);
    }

    /** 論理のスレッドの答え（すぐ答えられなければ {@code fromFrame}。確定したフレームから答える。{@link LogicLoop#answer}）。 */
    public <T> T answer(java.util.function.Supplier<T> logic, java.util.function.Supplier<T> fromFrame) {
        return loop.answer(logic, fromFrame);
    }

    /** 論理のスレッドで {@code task} を動かす: 論理のスレッドの上からならそのまま、ほかのスレッドからなら入れて順に動かす。 */
    public void onLogic(Runnable task) {
        if (loop.onLogicThread()) task.run();
        else loop.post(task);
    }

    /** 今のスレッドがこのセッションの論理のスレッドか。 */
    public boolean onLogicThread() {
        return loop.onLogicThread();
    }

    /** 論理の側が最後に確定したフレームと事実（描画の側の口。まだ無ければ null）。 */
    public SessionFrame frame() {
        return frame;
    }

    /**
     * 描画の側が確定したフレーム {@code committed} を時刻 {@code ms} で描いたことを知らせる（描くスレッドの口。{@link EngineView#noteDrawn}。
     * 面ごとに除いた節は当たり判定に効かないので、除く前のフレームの描いた時刻の値を知らせる。M9-4 ⑥）。
     */
    public void noteDrawn(SessionFrame committed, long ms) {
        view.noteDrawn(committed.frame().at(ms));
    }

    /**
     * 最後に描いたフレーム（描いた時刻の変形。まだ描いていなければ確定したフレーム）で {@code (x, y)} の下の要素（無ければ null）。論理の
     * スレッドがすぐ答えられないときの答え（M9-4 ⑥。決定 DN）。
     */
    public io.github.bulixengine.core.paint.scene.SceneHit drawnHit(double x, double y) {
        var f = view.drawnFrame();
        return f != null ? f.hit(x, y) : null;
    }

    /**
     * 次のフレームを論理のスレッドに頼む（Minecraft の描画の合図ごと。溜まった頼みは 1 回の {@link #tick} にまとめる）。{@code timestampMs} は
     * {@code requestAnimationFrame} に渡す時刻。
     */
    void requestTick(double timestampMs, Map<String, String> env) {
        tickAt = timestampMs;
        if (env != null) this.env = env;
        if (tickQueued.compareAndSet(false, true)) loop.post(this::tick);
    }

    /**
     * Minecraft のスレッドが今テンプレート変数を写して渡すべきか（文書が変数を使っていないと分かっていれば写さない。写すのは 100 ms に
     * 1 回まで）。論理のスレッドが書く欄を読むだけの見込みで、外れても次のフレームで直る。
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
     * 1 フレームの論理の側（論理のスレッド）: テンプレート変数・{@code requestAnimationFrame}・頼まれていれば台帳の消化（再スタイル・
     * レイアウト・シーン）を済ませ、組んだか編集中なら確定する。
     */
    private void tick() {
        tickQueued.set(false);
        tickTemplateVariables();
        UiTimers.runAnimationFrames(List.of(view.timers()), tickAt);
        boolean work = takeFrameRequest();
        if (work) {
            // サーバーの変異が上書きした、まだ送っていない入力の文字・ホバーの印をクライアントの値で戻してから組む
            input.applyLocalOverrides();
            view.flushInvalidation();
        }
        boolean editing = input.select().isOpen() || !input.activeInputId().isEmpty();
        if (work || editing || frame == null) commit(); // 大きさ・文書・スクロール・平行移動の変化は頼み（frameRequested）として来る
    }

    /**
     * 今のビューのフレームを確定して描画の側へ公開する（論理のスレッドの口。シーンがまだ無くても大きさは公開する。面の大きさと照準の逆写像は
     * 確定したフレームの大きさで決める）。
     */
    public void commit() {
        var f = view.commitFrame(null, null, view.nowMs());
        var o = overlay.build(this); // ゴーストの品物・キャレット・一覧の重ね描き（M9-3B ②）
        frame = new SessionFrame(f, view.rootW(), view.rootH(), input.hoveredId(), o.ops(), o.editing(), SessionFrame.mountedIn(f, frame));
    }

    public String sessionId() {
        return view.sessionId();
    }

    /**
     * 画面をこのセッションに結ぶ（論理のスレッド。{@link ClientWebManager#initOrBindSession}）: サーバー所有の文書があれば大きさだけ合わせて
     * 使い、なければ {@code html} を読むかサーバーの同期を待つ。{@code html} を読んだら {@code true}。
     */
    boolean bind(String html, int w, int h, boolean forceReload, boolean existed) {
        if (existed) sync.markExplicitSize();
        if (!forceReload && existed && sync.isServerManaged() && view.document() != null) {
            if (view.rootW() != w || view.rootH() != h) view.recomputeLayout(w, h);
            else view.requestRender();
            return false;
        }
        if (html != null && !html.isEmpty()) {
            loadLocalHtml(html, w, h);
            return true;
        }
        sync.markExplicitSize();
        sync.setServerManaged(true);
        requestSyncIfEmpty();
        if (view.document() != null && (view.rootW() != w || view.rootH() != h)) view.recomputeLayout(w, h);
        return false;
    }

    /** 文書がまだ無く、サーバーへ同期を頼んでよければ頼む（論理のスレッド。送るのは Minecraft のスレッド）。 */
    void requestSyncIfEmpty() {
        if (view.document() != null || !sync.shouldRequestSync()) return;
        String id = sessionId();
        ClientLogicThreads.toGame(() -> ClientScreenInteractionManager.sendToServer(
                new com.nishiyu.enderframelib.network.WebActionC2SPacket(id, "request_sync", new CompoundTag())));
    }

    /**
     * 描く前の論理の側の準備のうち、このセッションの分（M4-6b）: テンプレート変数を環境（プレイヤーの位置など）から更新する。文書がテンプレート
     * 変数を使っていないと分かっていれば何もしない。フレームごとに {@link ClientWebManager#beginFrame} が呼び、描画のコードは呼ばない。
     */
    void tickTemplateVariables() {
        HtmlNode root = view.rootNode();
        if (root == null || (envUsedKeys != null && envUsedKeys.isEmpty())) return;
        ClientLocalEnvProvider.tickSessionLocalVariables(this, root);
    }

    // ------------------------------------------------------------------
    // コアのフック → Minecraft 側の実装
    // ------------------------------------------------------------------

    private final class Hooks implements ViewHost {
        @Override
        public void invalidated() {
            frameRequested.set(true);
        }

        @Override
        public void tickLocalVariables(HtmlNode root) {
            ClientLocalEnvProvider.tickSessionLocalVariables(SessionContext.this, root);
        }

        @Override
        public FontResolver fontResolver() {
            return McFontResolver.INSTANCE;
        }

        @Override
        public void runInlineAction(HtmlNode node, Event event, String action) {
            input.runInlineAction(node, event, action);
        }

        @Override
        public void forwardDeclared(HtmlNode node, Event event, EventForwardDeclaration declaration) {
            input.forwardDeclared(node, event, declaration);
        }

        @Override
        public void initializeBindings(HtmlNode target) {
            SessionContext.this.initializeBindings(target);
        }

        @Override
        public void documentAttached(Document document) {
            sync.applyDefaultOwnership();
        }

        @Override
        public void closed() {
            onClose();
        }
    }

    /** 宣言的バインディング（{@code data-bind}・仮想リスト・HUD・トラッカー）を節の部分木から探して結ぶ。 */
    void initializeBindings(HtmlNode target) {
        if (target == null) return;
        final String sessionId = sessionId();
        DeclarativeBindings.scan(target, new DeclarativeBindings.Handler() {
            @Override
            public void bindData(String targetId, String channel, String path, String targetAttr) {
                ClientPubSubManager.registerDataBinding(sessionId, targetId, channel, path, targetAttr);
                ClientPubSubManager.requestSubscribe(sessionId, channel);
            }

            @Override
            public void bindVirtualList(String targetId, String channel, HtmlNode templateNode, int itemW, int itemH) {
                ClientPubSubManager.registerVirtualList(sessionId, targetId, channel, templateNode, itemW, itemH);
                ClientPubSubManager.requestSubscribe(sessionId, channel);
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

    /** 次のフレームを頼んでいるか。 */
    boolean frameRequested() {
        return frameRequested.get();
    }

    /** 頼みを取る（頼んでいたら {@code true} を返して下ろす）。 */
    boolean takeFrameRequest() {
        return frameRequested.getAndSet(false);
    }

    /** ビューが文書の状態を全て捨てた: Minecraft 側の状態も捨てる。 */
    private void onClose() {
        boolean hadHudState = hudConfig != null || trackerEntry != null;

        canvases.clear();
        scenes.clear();
        input.textEdit().clear();
        input.clearActiveInput();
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

    // ------------------------------------------------------------------
    // Minecraft 側だけが持つ状態
    // ------------------------------------------------------------------

    public ReactiveStateStore stateStore() {
        return stateStore;
    }

    /** このセッションの入力処理（S4: ホストごとの座標変換の先にある唯一の入口）。 */
    /** Minecraft のサーバーとの同期（{@link ServerSync}）。 */
    public ServerSync sync() {
        return sync;
    }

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

    /** ローカルの HTML を文書にする（画面の大きさはクライアントが決める）。 */
    public void loadLocalHtml(String html, int width, int height) {
        sync.markExplicitSize();
        view.loadLocalHtml(html, width, height);
    }

    /** Headless Server State: テンプレートから作った文書を今の大きさで入れる。 */
    public void loadTemplateDocument(Document parsedDoc) {
        loadTemplateDocument(parsedDoc, 0, 0);
    }

    /** Headless Server State: テンプレートから作った文書はクライアント所有（サーバーは状態だけを送る）。大きさは 0 以下なら今の大きさ。 */
    public void loadTemplateDocument(Document parsedDoc, int width, int height) {
        if (parsedDoc == null) return;
        sync.setHeadlessState(true);
        view.loadTemplateDocument(parsedDoc, width, height);
        if (view.document() != null && view.document().root instanceof HtmlDocument live) {
            live.setDefaultOwnership(Ownership.CLIENT);
        }
    }

    /** 画面の大きさの変更を予約する（以後はクライアントが大きさを決める）。 */
    public void requestResize(int width, int height) {
        if (width > 0 && height > 0) sync.markExplicitSize();
        view.requestResize(width, height);
    }
}
