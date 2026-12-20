package com.nishiyu.enderframelib.client;

import io.github.bulixengine.common.Document;
import io.github.bulixengine.common.HostedViews;
import io.github.bulixengine.core.dom.node.HtmlDocument;
import io.github.bulixengine.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.dom.Ownership;
import com.nishiyu.enderframelib.network.DomMutationRecord;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 1 つのセッションの Minecraft のサーバーとの同期（M4-6b で {@link SessionContext} から分けた。M4-1 でコアから MOD へ移した状態）: 文書が
 * サーバー所有か（文書の既定の所有者）・ヘッドレスか・受けた木の要約・同期要求の間隔・画面の大きさを誰が決めるかと、サーバーから届いた
 * 木（{@code dom_sync}）と変異（{@code dom_mutations}）の適用。
 */
public final class ServerSync {
    /** サーバーから dom_sync で木を受けるセッションか（文書の既定の所有者がサーバーになる）。 */
    private volatile boolean serverManaged = false; // 論理のスレッドが書き、画面（Minecraft のスレッド）が閉じるときに読む
    /** サーバーは状態だけを持ち、DOM はクライアントがテンプレートから作るセッションか。 */
    private volatile boolean headlessState = false;
    /** 最後に適用した dom_sync の要約（同じ木の再送を読み飛ばす）。 */
    private int domHash = 0;
    /** 最後に同期を頼んだゲームの時刻（まだ頼んでいなければ、どの時刻からも 2 秒より前）。 */
    private long lastSyncRequestTime = Long.MIN_VALUE / 2;
    /**
     * GUI など、クライアントが画面の大きさを自分で決めているセッションか。そうでない（ブロック・アイテム・ホログラムの
     * ように世界に貼る）セッションは、サーバーが読み込んだときの解像度を画面の大きさとして使う。
     */
    private boolean explicitSize;
    /** 属性で所有者を宣言していない部分木の所有者（{@link #defaultOwnership}）。 */
    private volatile Ownership defaultOwnership = Ownership.CLIENT;

    private final SessionContext session;

    ServerSync(SessionContext session) {
        this.session = session;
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
        resetDefaultOwnership();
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
        long now = session.nowMs();
        if (now - lastSyncRequestTime > 2000) {
            lastSyncRequestTime = now;
            return true;
        }
        return false;
    }

    /**
     * 属性で所有者を宣言していない部分木の所有者（{@code data-owner} の宣言はそちらが勝つ。M6f-7D でエンジンの文書の欄から MOD へ移した）。
     * 論理の側で読み書きする。
     */
    public Ownership defaultOwnership() {
        return defaultOwnership;
    }

    /** 既定の所有者をこのセッションの同期の形に合わせる（文書を結んだとき・同期の形が変わったとき）。 */
    void resetDefaultOwnership() {
        defaultOwnership = serverManaged ? Ownership.SERVER : Ownership.CLIENT;
    }

    /** テンプレートから作った文書: 既定の所有者をクライアントにする。 */
    void useClientOwnership() {
        defaultOwnership = Ownership.CLIENT;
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
            if (domHash == currentHash && session.document() != null) return;
            domHash = currentHash;

            // 世界に貼る画面は、サーバーが読み込んだときの解像度がそのまま画面の大きさ（メニューモードと同じレイアウト）
            var view = session.view();
            boolean sized = isExplicitSize() || session.document() != null; // 大きさを決めた後はビューの大きさ
            int w = serverSize ? tag.getInt("RootW") : (sized ? session.width() : (tag.contains("RootW") ? tag.getInt("RootW") : session.width()));
            int h = serverSize ? tag.getInt("RootH") : (sized ? session.height() : (tag.contains("RootH") ? tag.getInt("RootH") : session.height()));
            if (w != session.width() || h != session.height()) session.resize(w, h, session.devicePixelRatio());

            HtmlNode rootNode = HtmlNodeSerializer.deserialize(domTag, null);
            Document live = session.document();
            if (live == null) {
                HostedViews.installDocument(view, rootNode, cssString, w, h);
                session.documentLoaded();
                HostedViews.applyLocalOverrides(view); // 開いている入力欄の文字を新しい文書へ（他の入力の覚えは閉じたときに捨てた）
            } else {
                // 既存のセッションへの再同期は文書を閉じず、補間の状態やキャンバスの画素を保ったまま中身だけ差し替える
                ServerTreeAdoption.NodeStateSnapshot carried =
                        ServerTreeAdoption.NodeStateSnapshot.capture(live.root, HostedViews.scrollState(view), HostedViews.interactionState(view));
                ServerTreeAdoption.adopt(live.root, rootNode);
                carried.restore(live.root, HostedViews.scrollState(view), HostedViews.interactionState(view));
                // サーバーの木で消えた、まだ送っていない入力の文字・ホバーの印をクライアントの値で戻してから組む
                HostedViews.applyLocalOverrides(view);
                HostedViews.reloadDocumentInPlace(view, cssString, w, h);
                session.documentLoaded();
                session.bindings().rescan(session.dom().getDocumentElement()); // 公開の DOM を経ずに入れ替えた中身の束縛を読み直す
            }
        }
    }

    /** サーバーから届いた dom_mutations をこのセッションへ適用する。 */
    public void applyMutations(CompoundTag data) {
        if (data == null) return;
        HtmlNode root = session.rootNode();
        if (root == null) return;
        var view = session.view();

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
            if (mutationTarget != null && Ownership.of(mutationTarget, defaultOwnership) == Ownership.CLIENT) continue;

            String targetId = mut.getTargetId();
            boolean applied = mut.applyTo(root, HostedViews.interactionState(view)::invalidateNode);
            if (applied) {
                anyChanged = true;
                HtmlNode target = root.getNodeById(targetId);
                if (mut.getType() == DomMutationRecord.Type.ATTRIBUTE) {
                    if ("value".equalsIgnoreCase(mut.getName())) {
                        HostedViews.syncServerValueOverride(view, targetId,
                                "remove".equalsIgnoreCase(mut.getMode()) ? "" : mut.getValue());
                    }
                    HostedViews.syncAttribute(view, target, mut.getName(), !"remove".equalsIgnoreCase(mut.getMode()));
                } else if (mut.getType() == DomMutationRecord.Type.INNER_HTML && target != null) {
                    session.bindings().rescan(target);
                }
            }
        }

        if (anyChanged) {
            session.bindings().applyVariablesNow(session.env());
            view.requestFrame();
        }
    }
}
