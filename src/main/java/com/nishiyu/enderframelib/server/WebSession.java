package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.api.state.UIState;
import org.jetbrains.annotations.NotNull;
import com.nishiyu.enderframelib.content.McHostElements;
import com.nishiyu.enderframelib.dom.ForwardDeclarations;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * サーバー側セッションの実装（Dual DOM / Ad-hoc Session 互換モード）。公開面は {@link WebSessionHandle}。
 *
 * <p>動的インライン HTML 画面（スクリプト実行 UI や HUD）向けの後方互換モードとして内部維持されます。
 * 定型的な機械 UI などの状態同期には、サーバー側ヒープを圧迫しない
 * {@link com.nishiyu.enderframelib.api.state.UIState} への移行が推奨されます。
 * 本セッションに対しても {@link #asUIState()} を通じて Key-Value 状態操作を行うことができます。</p>
 */
@ApiStatus.Internal
public class WebSession implements WebSessionHandle {
    public static final int DEFAULT_BLOCK_RESOLUTION = 32;

    private final String sessionId;
    private final Consumer<WebSession> broadcastCallback;
    private volatile UIState uiStateAdapter;
    private int width = 3 * DEFAULT_BLOCK_RESOLUTION;
    private int height = 4 * DEFAULT_BLOCK_RESOLUTION;
    /** 読み込んだ文書（ビューに属さない公開の DOM。{@link McHostElements#documentParser} で読む。M6f-7E）。 */
    private Document currentDocument;
    private String currentCss = "";
    private RenderSource lastSource;

    /**
     * 送った DOM が宣言していたサーバーアクション名。
     * クライアントは任意の文字列を送れるので、ここに無い名前のディスパッチは拒否する（I-3）。
     */
    private Set<String> declaredActions = Set.of();
    /** 値の書き戻しを許可する要素 ID（input/textarea/select のみ）。 */
    private Set<String> valueTargets = Set.of();
    /** 上の 2 つを集めた後に、文書を替えて送った。次に操作が届いたときに集め直す（EF2-14）。 */
    private boolean indexStale;
    /** 断ったと警告したアクション名（名前はクライアントが決めるので、数を限る）。 */
    private final Set<String> warnedActions = new HashSet<>();
    private static final int MAX_WARNED_ACTIONS = 16;
    /**
     * 画面側が DOM に無いアクション名を {@code sendServerAction} で直接送る設計の場合、
     * サーバーには検証材料が無いのでホストが明示的に検証を外す。
     */
    private volatile boolean actionValidation = true;
    private volatile long lastAccessMillis = System.currentTimeMillis();

    /** このセッションを現在閲覧・購読しているプレイヤーの追跡用セット（S11）。 */
    private final Set<ServerPlayer> viewers = new CopyOnWriteArraySet<>();
    /**
     * プレイヤー専用に開いたセッションの所有者（S11）。
     * 所有者が居るセッションは、その本人以外が同期要求もアクション送出もできない（I-2）。
     */
    private volatile UUID owner = null;
    /** サーバーがこのセッションを開いた・見せたプレイヤー。ワールドの画面から離れていても使える（EF2-7）。 */
    private final Set<UUID> invited = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** 今の文書が大きすぎて送れないことを伝えたプレイヤー（文書を読み込み直したら忘れる）。 */
    private final Set<UUID> toldTooLarge = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public WebSession(String sessionId) {
        this(sessionId, WebSessionManager::broadcastDom);
    }

    public WebSession(String sessionId, Consumer<WebSession> broadcastCallback) {
        this.sessionId = sessionId;
        this.broadcastCallback = broadcastCallback;
    }

    @Override public String getSessionId() { return sessionId; }
    @Override public int getWidth() { return width; }
    @Override public int getHeight() { return height; }
    public String getCurrentCss() { return currentCss; }
    @Override public @Nullable Document getDocument() { return currentDocument; }

    @Override
    public void updateSize(int newWidth, int newHeight) {
        if (this.width != newWidth || this.height != newHeight) {
            this.width = newWidth;
            this.height = newHeight;
            if (currentDocument != null) {
                requestReRender();
            }
        }
    }

    @Override
    public void loadHtml(String html) {
        this.lastSource = new RenderSource(SourceType.STRING, html, "");
        this.currentCss = "";
        this.currentDocument = parse(html);
        requestReRender();
    }

    @Override
    public void loadWithCss(String html, String css) {
        this.lastSource = new RenderSource(SourceType.STRING_WITH_CSS, html, css);
        this.currentCss = css != null ? css : "";
        this.currentDocument = parse(html);
        requestReRender();
    }

    Set<UUID> toldTooLarge() {
        return toldTooLarge;
    }

    private Document parse(String html) {
        toldTooLarge.clear();
        return McHostElements.documentParser().parseFromString(html != null ? html : "", "text/html");
    }

    @Override
    public void reload() {
        if (lastSource == null) return;
        switch (lastSource.type) {
            case STRING -> loadHtml(lastSource.data1);
            case STRING_WITH_CSS -> loadWithCss(lastSource.data1, lastSource.data2);
        }
    }

    @Override
    public void clear() {
        // discard() は閲覧者も空にするので、空になったことを伝える相手を先に控えておく。
        // 以前は控えずに配信していたため誰にも届かず、クライアントは古い文書を持ち続けた。同じ ID のセッションを
        // 作り直しても（ブロック画面に別のサイトを割り当て直すなど）クライアントは同期を求めず、前の画面が映り続けた
        Set<ServerPlayer> previousViewers = Set.copyOf(viewers);
        discard();
        if (broadcastCallback == null || previousViewers.isEmpty()) return;
        viewers.addAll(previousViewers);
        try {
            broadcastCallback.accept(this);
        } finally {
            viewers.clear();
        }
    }

    /**
     * 文書を捨てるが、閲覧者には知らせない。
     *
     * <p>サーバー停止時の後片付け専用。{@link #clear()} は空の DOM を配信するが、
     * 停止中は接続が既に畳まれていることがあり、そこへ送ろうとした例外が
     * {@code ServerStoppingEvent} のリスナから抜けてサーバーをクラッシュさせていた。
     * 相手がもういない場面で「空になった」と伝える意味も無い。</p>
     */
    void discard() {
        this.currentDocument = null;
        this.lastSource = null;
        this.currentCss = "";
        this.declaredActions = Set.of();
        this.valueTargets = Set.of();
        this.viewers.clear();
        this.owner = null;
    }

    @Override
    public void requestReRender() {
        if (currentDocument == null) return;
        indexStale = true;
        if (broadcastCallback != null) broadcastCallback.accept(this);
    }

    /**
     * @deprecated Use {@link com.nishiyu.enderframelib.api.state.UIState#set(String, Object)} for reactive state updates.
     */
    @Deprecated
    public void patchElement(String elementId, Consumer<Element> domPatcher) {
        Element target = element(elementId);
        if (target != null) {
            domPatcher.accept(target);
            requestReRender();
        }
    }

    // ==========================================
    // クライアントイベントの検証（I-3）
    // ==========================================

    /**
     * 送出した DOM が宣言していたアクション名かどうか。
     * {@code "name:arg"} 形式は {@code name} 部分だけを見る。
     */
    public boolean declaresAction(String actionName) {
        if (!actionValidation) return true;
        if (actionName == null || actionName.isEmpty()) return false;
        String head = actionName.contains(":") ? actionName.substring(0, actionName.indexOf(':')) : actionName;
        refreshIndex();
        return declaredActions.contains(head);
    }

    /** 送った DOM に無いアクションを断った。初めての名前なら true（警告する。{@value #MAX_WARNED_ACTIONS} 個まで）。 */
    boolean firstRefusal(String actionName) {
        return warnedActions.size() < MAX_WARNED_ACTIONS && warnedActions.add(actionName);
    }

    /** 値の書き戻し先として妥当な要素 ID か（input/textarea/select のみ）。 */
    public boolean allowsValueWrite(String elementId) {
        refreshIndex();
        return elementId != null && valueTargets.contains(elementId);
    }

    /**
     * {@code sendServerAction} で DOM に無いアクション名を送る画面のためのエスケープハッチ。
     * 外すとクライアントは任意のアクション名をこのセッションのレシーバに届けられる。
     */
    public void setActionValidationEnabled(boolean enabled) {
        this.actionValidation = enabled;
    }

    public boolean isActionValidationEnabled() {
        return actionValidation;
    }

    long lastAccessMillis() {
        return lastAccessMillis;
    }

    void markAccessed() {
        this.lastAccessMillis = System.currentTimeMillis();
    }

    // ==========================================
    // 閲覧者・所有者 (S11)
    // ==========================================

    public Set<ServerPlayer> viewers() {
        return viewers;
    }

    public void addViewer(@Nullable ServerPlayer player) {
        if (player != null) {
            viewers.add(player);
        }
    }

    public void removeViewer(@Nullable ServerPlayer player) {
        if (player != null) {
            viewers.remove(player);
        }
    }

    public boolean hasViewers() {
        return !viewers.isEmpty();
    }

    public int viewerCount() {
        return viewers.size();
    }

    @Nullable
    public UUID getOwner() {
        return owner;
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
    }

    public void setOwner(@Nullable ServerPlayer owner) {
        this.owner = owner != null ? owner.getUUID() : null;
    }

    void invite(ServerPlayer player) {
        invited.add(player.getUUID());
    }

    void revokeInvitation(ServerPlayer player) {
        invited.remove(player.getUUID());
    }

    boolean isInvited(ServerPlayer player) {
        return invited.contains(player.getUUID());
    }

    public boolean isOwnedBy(@Nullable ServerPlayer player) {
        return owner == null || (player != null && owner.equals(player.getUUID()));
    }

    /** 送った後に替わっていれば、DOM からアクション名と値の書き戻し先を集め直す。 */
    private void refreshIndex() {
        if (!indexStale) return;
        indexStale = false;
        Set<String> actions = new HashSet<>();
        Set<String> inputs = new HashSet<>();
        if (currentDocument != null) {
            NodeList all = currentDocument.querySelectorAll("*");
            for (int i = 0, n = all.getLength(); i < n; i++) {
                if (!(all.item(i) instanceof Element el)) continue;
                actions.addAll(ForwardDeclarations.declaredActionNames(el));
                if (VALUE_TAGS.contains(el.getLocalName()) && !el.getId().isEmpty()) inputs.add(el.getId());
            }
        }
        this.declaredActions = Set.copyOf(actions);
        this.valueTargets = Set.copyOf(inputs);
    }

    private static final Set<String> VALUE_TAGS = Set.of("input", "textarea", "select", "option");

    /** id {@code elementId} の要素（文書が無いか見つからなければ null）。 */
    private @Nullable Element element(String elementId) {
        return currentDocument != null && elementId != null ? currentDocument.getElementById(elementId) : null;
    }

    // ==========================================
    // 軽量差分パッチ・DOM変異配信 API (R3)
    // ==========================================

    public void patchText(String elementId, String newText) {
        Element target = element(elementId);
        if (target != null) {
            target.setTextContent(newText);
            sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord.text(elementId, newText != null ? newText : ""));
        }
    }

    public void patchAttribute(String elementId, String attrName, String attrValue, boolean remove) {
        Element target = element(elementId);
        if (target != null) {
            if (remove) target.removeAttribute(attrName);
            else target.setAttribute(attrName, attrValue != null ? attrValue : "");
            sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord.attribute(elementId, attrName, attrValue, remove));
        }
    }

    public void patchStyle(String elementId, String property, String value) {
        Element target = element(elementId);
        if (target != null) {
            if (value == null || value.isEmpty()) target.getStyle().removeProperty(property);
            else target.getStyle().setProperty(property, value);
            sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord.style(elementId, property, value != null ? value : ""));
        }
    }

    public void patchClass(String elementId, String className, String mode) {
        Element target = element(elementId);
        if (target != null) {
            String op = mode != null ? mode.toLowerCase() : "add";
            switch (op) {
                case "remove" -> target.getClassList().remove(className);
                case "toggle" -> target.getClassList().toggle(className);
                default -> target.getClassList().add(className);
            }
            sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord.className(elementId, className != null ? className : "", op));
        }
    }

    public void patchInnerHtml(String elementId, String htmlFragment) {
        Element target = element(elementId);
        if (target != null) {
            target.setInnerHTML(htmlFragment);
            sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord.innerHtml(elementId, htmlFragment != null ? htmlFragment : ""));
        }
    }

    /**
     * 単一の DOM 変異レコードを全閲覧者へ配信する。
     */
    public void sendMutation(com.nishiyu.enderframelib.network.DomMutationRecord mutation) {
        if (mutation == null) return;
        indexStale = true; // 替えた部分木・属性が、動作と欄を持ち込む・消すことがある
        WebSessionManager.broadcastMutation(this.sessionId, mutation);
    }

    /**
     * 複数の DOM 変異レコードをまとめて全閲覧者へ配信する。
     */
    public void sendMutations(java.util.List<com.nishiyu.enderframelib.network.DomMutationRecord> mutations) {
        if (mutations == null || mutations.isEmpty()) return;
        indexStale = true;
        WebSessionManager.broadcastMutations(this.sessionId, mutations);
    }

    public enum SourceType {STRING, STRING_WITH_CSS, FILE, URL}

    public record RenderSource(SourceType type, String data1, String data2) {}
}
