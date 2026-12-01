package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.event.Event;
import com.nishiyu.enderframelib.client.renderer.Canvas2DContext;
import com.nishiyu.enderframelib.client.renderer.WebFontManager;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.renderer.WebSceneContext;
import com.nishiyu.enderframelib.common.Document;
import com.nishiyu.enderframelib.common.EngineView;
import com.nishiyu.enderframelib.common.ViewHost;
import com.nishiyu.enderframelib.core.dom.DeclarativeBindings;
import com.nishiyu.enderframelib.core.dom.node.EventForwardDeclaration;
import com.nishiyu.enderframelib.core.dom.node.HtmlDocument;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.dom.node.Ownership;
import com.nishiyu.enderframelib.core.text.model.FontResolver;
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
    private final Map<String, Canvas2DContext> canvases = new ConcurrentHashMap<>();
    private final Map<String, WebSceneContext> scenes = new ConcurrentHashMap<>();

    private WebHudRenderer.HudTemplateConfig hudConfig = null;
    private Map<String, String> lastHudData = null;
    private WebHudRenderer.TrackerEntry trackerEntry = null;

    /** サーバーから dom_sync で木を受けるセッションか（文書の既定の所有者がサーバーになる）。 */
    private boolean serverManaged = false;
    /** サーバーは状態だけを持ち、DOM はクライアントがテンプレートから作るセッションか。 */
    private boolean headlessState = false;
    /** 最後に適用した dom_sync の要約（同じ木の再送を読み飛ばす）。 */
    private int domHash = 0;
    private long lastSyncRequestTime = 0L;
    /**
     * GUI など、クライアントが画面の大きさを自分で決めているセッションか。そうでない（ブロック・アイテム・ホログラムの
     * ように世界に貼る）セッションは、サーバーが読み込んだときの解像度を画面の大きさとして使う。
     */
    private boolean explicitSize;
    /** テンプレート変数（{@code ClientLocalEnvProvider}）を最後に更新した時刻・使っている鍵・最後に書いた値（文書を捨てると消える）。 */
    private long envLastUpdate = 0L;
    private Set<String> envUsedKeys = null;
    private Map<String, String> envApplied = null;

    public SessionContext(String sessionId) {
        this.view = new EngineView(sessionId, new Hooks());
        this.input = new SessionInput(this);
        this.stateStore = new ReactiveStateStore(sessionId);
    }

    /** コアのビュー（DOM・レイアウト・シーン・スクロール・無効化）。 */
    public EngineView view() {
        return view;
    }

    public String sessionId() {
        return view.sessionId();
    }

    /**
     * 描く前の論理の側の準備（M4-5a）: テンプレート変数を環境（プレイヤーの位置など）から更新し、溜まった描画要求を消化する（再スタイル・
     * レイアウト・シーン）。描画のコードはこれを呼んでから、ビューの不変のフレームの値（{@link EngineView#renderFrame}）を読むだけにする。
     * 以前はビューのフレームの読み口がフック {@code beforeFrame} でこれを走らせていた。
     *
     * @return 描くフレームがあるか（{@link EngineView#hasFrame}）
     */
    public boolean prepareFrame() {
        HtmlNode root = view.rootNode();
        if (root != null) {
            ClientLocalEnvProvider.tickSessionLocalVariables(sessionId(), root, root);
        }
        if (ClientWebManager.hasPendingRenders()) {
            ClientWebManager.processRenderQueue();
        }
        return view.hasFrame();
    }

    // ------------------------------------------------------------------
    // コアのフック → Minecraft 側の実装
    // ------------------------------------------------------------------

    private final class Hooks implements ViewHost {
        @Override
        public void invalidated() {
            ClientWebManager.markDirty(sessionId());
        }

        @Override
        public void tickLocalVariables(HtmlNode root) {
            ClientLocalEnvProvider.tickSessionLocalVariables(sessionId(), root, root);
        }

        @Override
        public FontResolver fontResolver() {
            return WebFontManager.McFontResolver.INSTANCE;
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
            applyDefaultOwnership();
        }

        @Override
        public void closed() {
            onClose();
        }
    }

    /** 宣言的バインディング（{@code data-bind}・仮想リスト・HUD・トラッカー）を節の部分木から探して結ぶ。 */
    private void initializeBindings(HtmlNode target) {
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
                WebHudRenderer.enableHudTemplate(sessionId, targetId, origDisplay, templateRoot, requireNbt);
            }

            @Override
            public void bindTracker(HtmlNode templateNode, double radius, double yOffset, String targetType, List<String> requireNbt) {
                WebHudRenderer.setTrackerTemplate(sessionId, templateNode, radius, yOffset, targetType, requireNbt);
            }
        });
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
            WebHudRenderer.onSessionStateCleared();
        }
    }

    // ------------------------------------------------------------------
    // Minecraft 側だけが持つ状態
    // ------------------------------------------------------------------

    public ReactiveStateStore stateStore() {
        return stateStore;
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

    public WebHudRenderer.HudTemplateConfig hudConfig() {
        return hudConfig;
    }

    public void setHudConfig(WebHudRenderer.HudTemplateConfig hudConfig) {
        this.hudConfig = hudConfig;
    }

    public Map<String, String> lastHudData() {
        return lastHudData;
    }

    public void setLastHudData(Map<String, String> lastHudData) {
        this.lastHudData = lastHudData;
    }

    public WebHudRenderer.TrackerEntry trackerEntry() {
        return trackerEntry;
    }

    public void setTrackerEntry(WebHudRenderer.TrackerEntry trackerEntry) {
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

    // ------------------------------------------------------------------
    // サーバー同期の状態
    // ------------------------------------------------------------------

    public boolean isServerManaged() {
        return serverManaged;
    }

    /** サーバーと同期するセッションの文書は、既定でサーバー所有（{@link Ownership#SERVER}）になる。 */
    public void setServerManaged(boolean serverManaged) {
        this.serverManaged = serverManaged;
        applyDefaultOwnership();
    }

    public boolean isHeadlessState() {
        return headlessState;
    }

    public void setHeadlessState(boolean headlessState) {
        this.headlessState = headlessState;
    }

    /** 画面の大きさをクライアントが自分で決めているか。 */
    public boolean isExplicitSize() {
        return explicitSize;
    }

    public void markExplicitSize() {
        explicitSize = true;
    }

    /** 同期要求を送る間隔を空ける（2 秒）。送るべきなら true。 */
    public boolean shouldRequestSync() {
        long now = view.nowMs();
        if (now - lastSyncRequestTime > 2000) {
            lastSyncRequestTime = now;
            return true;
        }
        return false;
    }

    /** 文書の既定の所有者をこのセッションの同期の形に合わせる（属性で宣言した部分木はそちらが勝つ）。 */
    private void applyDefaultOwnership() {
        Document doc = view.document();
        if (doc != null && doc.root instanceof HtmlDocument live) {
            live.setDefaultOwnership(serverManaged ? Ownership.SERVER : Ownership.CLIENT);
        }
    }

    /** ローカルの HTML を文書にする（画面の大きさはクライアントが決める）。 */
    public void loadLocalHtml(String html, int width, int height) {
        explicitSize = true;
        view.loadLocalHtml(html, width, height);
    }

    /** Headless Server State: テンプレートから作った文書を今の大きさで入れる。 */
    public void loadTemplateDocument(Document parsedDoc) {
        loadTemplateDocument(parsedDoc, 0, 0);
    }

    /** Headless Server State: テンプレートから作った文書はクライアント所有（サーバーは状態だけを送る）。大きさは 0 以下なら今の大きさ。 */
    public void loadTemplateDocument(Document parsedDoc, int width, int height) {
        if (parsedDoc == null) return;
        headlessState = true;
        view.loadTemplateDocument(parsedDoc, width, height);
        if (view.document() != null && view.document().root instanceof HtmlDocument live) {
            live.setDefaultOwnership(Ownership.CLIENT);
        }
    }

    /** 画面の大きさの変更を予約する（以後はクライアントが大きさを決める）。 */
    public void requestResize(int width, int height) {
        if (width > 0 && height > 0) explicitSize = true;
        view.requestResize(width, height);
    }

    // ------------------------------------------------------------------
    // サーバー同期（NBT）
    // ------------------------------------------------------------------

    /** サーバーから届いた dom_sync をこのセッションへ適用する。 */
    public void applySync(CompoundTag tag) {
        if (tag == null || tag.getBoolean("IsEmpty")) return;
        if (tag.contains("DomTree")) {
            setServerManaged(true);
            CompoundTag domTag = tag.getCompound("DomTree");
            String cssString = tag.getString("CssString");

            boolean serverSize = !isExplicitSize() && tag.getInt("RootW") > 0 && tag.getInt("RootH") > 0;
            int currentHash = Objects.hash(domTag.hashCode(), cssString.hashCode(),
                    serverSize ? tag.getInt("RootW") : 0, serverSize ? tag.getInt("RootH") : 0);
            if (domHash == currentHash && view.document() != null) return;
            domHash = currentHash;

            // 世界に貼る画面は、サーバーが読み込んだときの解像度がそのまま画面の大きさ（メニューモードと同じレイアウト）
            int w = serverSize ? tag.getInt("RootW") : (view.rootW() > 0 ? view.rootW() : (tag.contains("RootW") ? tag.getInt("RootW") : 854));
            int h = serverSize ? tag.getInt("RootH") : (view.rootH() > 0 ? view.rootH() : (tag.contains("RootH") ? tag.getInt("RootH") : 480));

            HtmlNode rootNode = HtmlNodeSerializer.deserialize(domTag, null);
            Document live = view.document();
            if (live == null) {
                view.installDocument(rootNode, cssString, w, h);
                input.applyLocalOverrides(); // 開いている入力欄の文字を新しい文書へ（他の入力の覚えは閉じたときに捨てた）
            } else {
                // 既存のセッションへの再同期は文書を閉じず、補間の状態やキャンバスの画素を保ったまま中身だけ差し替える
                ServerTreeAdoption.NodeStateSnapshot carried =
                        ServerTreeAdoption.NodeStateSnapshot.capture(live.root, view.scrollState(), view.interactionState());
                ServerTreeAdoption.adopt(live.root, rootNode);
                carried.restore(live.root, view.scrollState(), view.interactionState());
                // サーバーの木で消えた、まだ送っていない入力の文字・ホバーの印をクライアントの値で戻してから組む
                input.applyLocalOverrides();
                view.reloadDocumentInPlace(cssString, w, h);
            }
        }
    }

    /** サーバーから届いた dom_mutations をこのセッションへ適用する。 */
    public void applyMutations(CompoundTag data) {
        if (data == null) return;
        if (view.document() == null || view.document().root == null) return;
        HtmlNode root = view.document().root;

        List<DomMutationRecord> mutations = new ArrayList<>();
        if (data.contains("Mutations", Tag.TAG_LIST)) {
            ListTag list = data.getList("Mutations", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                mutations.add(DomMutationRecord.fromTag(list.getCompound(i)));
            }
        } else if (data.contains("Patches", Tag.TAG_LIST)) {
            ListTag list = data.getList("Patches", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                mutations.add(DomMutationRecord.fromTag(list.getCompound(i)));
            }
        }

        boolean anyChanged = false;
        for (DomMutationRecord mut : mutations) {
            // クライアント所有の部分木はサーバー変異の宛先にならない。サーバー所有なら、クライアントの書き込みを上書きして正になる。
            HtmlNode mutationTarget = root.getNodeById(mut.getTargetId());
            if (mutationTarget != null && mutationTarget.ownership() == Ownership.CLIENT) continue;

            String targetId = mut.getTargetId();
            boolean applied = mut.applyTo(root, view.interactionState()::markDirty);
            if (applied) {
                anyChanged = true;
                HtmlNode target = root.getNodeById(targetId);
                if (mut.getType() == DomMutationRecord.Type.ATTRIBUTE) {
                    if ("value".equalsIgnoreCase(mut.getName())) {
                        input.syncServerValueOverride(targetId,
                                "remove".equalsIgnoreCase(mut.getMode()) ? "" : mut.getValue());
                    }
                    view.edits().syncAttribute(target, mut.getName(), !"remove".equalsIgnoreCase(mut.getMode()));
                } else if (mut.getType() == DomMutationRecord.Type.INNER_HTML && target != null) {
                    initializeBindings(target);
                }
            }
        }

        if (anyChanged) {
            ClientLocalEnvProvider.tickSessionLocalVariables(sessionId(), root, root);
            view.requestRender();
        }
    }
}
