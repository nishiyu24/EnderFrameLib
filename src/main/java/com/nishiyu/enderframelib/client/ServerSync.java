package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;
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
    /** サーバーは状態だけを持ち、DOM はクライアントがテンプレートから作るセッションか。Minecraft のスレッドが、開くときに書き、閉じるときに読む。 */
    private volatile boolean headlessState = false;
    /** 最後に適用した dom_sync の要約（同じ木の再送を読み飛ばす）。 */
    private int domHash = 0;
    /** 最後に同期を頼んだゲームの時刻（まだ頼んでいなければ、どの時刻からも 2 秒より前）。 */
    private double lastSyncRequestTime = Double.NEGATIVE_INFINITY;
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
        double now = session.nowMs();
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

    /** 打ったがサーバーがまだ返していない入力の値（論理の側）。 */
    private final LocalInputValues localValues = new LocalInputValues();

    /** 文書を結んだ（論理の側）: 既定の所有者を合わせ、打った値の覚えを新しい文書で始める。 */
    void attach(@Nullable Document doc) {
        resetDefaultOwnership();
        localValues.attach(doc);
    }

    /** サーバーの変異・木が上書きした、まだ送っていない入力の文字を戻す（論理の側。サーバー所有の文書のフレームごと）。 */
    void reapplyLocalValues() {
        if (serverManaged && session.hasDocument()) localValues.reapply(session.dom());
    }

    /**
     * サーバーから届いた dom_sync をこのセッションへ適用する（論理の側）。届いた木は今の文書へ公開の DOM で写す（{@link ServerTreeAdoption}。
     * 文書は替えないので、スクロール・フォーカス・補間・キャンバスの画素は残った要素が持ち続ける。M6f-7E）。
     */
    public void applySync(CompoundTag tag) {
        if (tag == null || tag.getBoolean("IsEmpty")) return;
        if (!tag.contains("DomTree")) return;
        setServerManaged(true);
        CompoundTag domTag = tag.getCompound("DomTree");
        String cssString = tag.getString("CssString");

        boolean serverSize = !isExplicitSize() && tag.getInt("RootW") > 0 && tag.getInt("RootH") > 0;
        int currentHash = Objects.hash(domTag.hashCode(), cssString.hashCode(),
                serverSize ? tag.getInt("RootW") : 0, serverSize ? tag.getInt("RootH") : 0);
        boolean loaded = session.hasDocument();
        if (domHash == currentHash && loaded) return;
        domHash = currentHash;

        // 世界に貼る画面は、サーバーが読み込んだときの解像度がそのまま画面の大きさ（メニューモードと同じレイアウト）
        boolean sized = isExplicitSize() || loaded; // 大きさを決めた後はビューの大きさ
        int w = serverSize ? tag.getInt("RootW") : (sized ? session.width() : (tag.contains("RootW") ? tag.getInt("RootW") : session.width()));
        int h = serverSize ? tag.getInt("RootH") : (sized ? session.height() : (tag.contains("RootH") ? tag.getInt("RootH") : session.height()));
        if (w != session.width() || h != session.height()) session.resize(w, h, session.devicePixelRatio());

        Document doc = session.dom();
        ServerTreeAdoption.adopt(doc, HtmlNodeSerializer.deserializeChildren(domTag, doc), cssString);
        if (!loaded) resetDefaultOwnership(); // 初めて入れたサーバーの木はサーバー所有
        session.documentLoaded();
        localValues.reapply(doc); // サーバーの木が上書きした、まだ送っていない入力の文字を戻す
        session.bindings().rescan(doc.getDocumentElement());
        session.view().requestFrame();
    }

    /** サーバーから届いた dom_mutations をこのセッションへ適用する（論理の側）。 */
    public void applyMutations(CompoundTag data) {
        if (data == null || !session.hasDocument()) return;
        Document doc = session.dom();

        List<DomMutationRecord> mutations = new ArrayList<>();
        String key = data.contains("Mutations", Tag.TAG_LIST) ? "Mutations" : data.contains("Patches", Tag.TAG_LIST) ? "Patches" : null;
        if (key != null) {
            ListTag list = data.getList(key, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) mutations.add(DomMutationRecord.fromTag(list.getCompound(i)));
        }

        boolean anyChanged = false;
        for (DomMutationRecord mut : mutations) {
            // クライアント所有の部分木はサーバー変異の宛先にならない。サーバー所有なら、クライアントの書き込みを上書きして正になる。
            Element target = mut.getTargetId().isEmpty() ? null : doc.getElementById(mut.getTargetId());
            if (target != null && Ownership.of(target, defaultOwnership) == Ownership.CLIENT) continue;
            Element changed = mut.applyTo(doc);
            if (changed == null) continue;
            anyChanged = true;
            if (mut.getType() == DomMutationRecord.Type.ATTRIBUTE && "value".equalsIgnoreCase(mut.getName())) {
                localValues.serverValue(mut.getTargetId(), "remove".equalsIgnoreCase(mut.getMode()) ? "" : mut.getValue());
            } else if (mut.getType() == DomMutationRecord.Type.INNER_HTML) {
                session.bindings().rescan(changed);
            }
        }

        if (anyChanged) {
            session.bindings().applyVariablesNow(session.env());
            session.view().requestFrame();
        }
    }
}
