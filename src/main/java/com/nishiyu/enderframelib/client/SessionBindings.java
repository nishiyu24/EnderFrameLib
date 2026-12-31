package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.DeclarationSink;
import com.nishiyu.enderframelib.dom.Declarations;
import com.nishiyu.enderframelib.dom.TemplateVariables;
import com.nishiyu.enderframelib.dom.VirtualList;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのセッションの文書の MOD の束縛（論理の側。M6f-7D でエンジンのフック {@code initializeBindings}・{@code tickLocalVariables} と
 * 内部の {@code UiPubSub}・{@code DeclarativeBindings} から MOD へ移し、公開の DOM と {@link MutationObserver} で書いた）:
 * pub/sub の {@code data-bind}・{@code data-list}、HUD・追跡表示の雛形、テンプレート変数。
 *
 * <p>文書を結んだとき（{@link #attach}）に全体を読み、後から足した節は {@link MutationObserver} で読む。サーバーのページを当てた
 * 後は、知らせを待たずに効くように {@link #rescan} を呼ぶ。</p>
 */
final class SessionBindings implements DeclarationSink {
    private final SessionContext session;
    private final TemplateVariables variables = new TemplateVariables(ClientLocalEnvProvider::translateKey);
    private final List<DataBinding> data = new ArrayList<>();
    private final List<ListBinding> lists = new ArrayList<>();
    /** 今の文書が結んでいるチャンネル（{@link ClientPubSubManager#dropUnused} が Minecraft のスレッドで読む）。 */
    private final Set<String> channels = ConcurrentHashMap.newKeySet();
    private MutationObserver observer;
    /** テンプレート変数を最後にコピーした時刻（ゲームの時刻）と、文書が変数を使わないと分かったか（Minecraft のスレッドが読む見込み）。 */
    private volatile double envLastUpdate = Double.NEGATIVE_INFINITY;
    private volatile boolean noVariables;

    private record DataBinding(Element target, String channel, String path, String attribute) {}

    private record ListBinding(Element target, String channel, HTMLTemplateElement template, int itemW, int itemH) {}

    SessionBindings(SessionContext session) {
        this.session = session;
    }

    /** 文書 {@code doc} を結ぶ（前の文書の束縛は捨てる）。 */
    void attach(Document doc) {
        clear();
        if (doc == null) return;
        observer = doc.getDefaultView() != null ? doc.getDefaultView().newMutationObserver(this::added) : null;
        if (observer != null) observer.observe(doc, MutationObserverInit.builder().childList(true).subtree(true).build());
        scan(doc.getDocumentElement());
    }

    /** 部分木 {@code root} を読み直す（公開の DOM を経ずに中身を入れ替えた後）。 */
    void rescan(Node root) {
        scan(root);
        dropDetached();
    }

    private void scan(Node root) {
        if (root == null) return;
        variables.collect(root);
        noVariables = variables.keys().isEmpty();
        if (root instanceof Element el) Declarations.scan(el, this);
    }

    /** 束縛を全て捨てる（文書を替えた・閉じた）。 */
    void clear() {
        if (observer != null) observer.disconnect();
        observer = null;
        data.clear();
        lists.clear();
        channels.clear();
        variables.clear();
        envLastUpdate = Double.NEGATIVE_INFINITY;
        noVariables = false;
    }

    private void added(List<MutationRecord> records, MutationObserver o) {
        for (MutationRecord r : records) {
            NodeList nodes = r.getAddedNodes();
            for (int i = 0; i < nodes.getLength(); i++) {
                Node n = nodes.item(i);
                if (n.isConnected()) scan(n);
            }
        }
        dropDetached();
    }

    /** 文書から外れた要素の結びを捨てる（また入れば、{@link #added} が結び直す）。 */
    private void dropDetached() {
        boolean gone = data.removeIf(b -> !b.target.isConnected()) | lists.removeIf(b -> !b.target.isConnected());
        if (!gone) return;
        Set<String> bound = new HashSet<>();
        for (DataBinding b : data) bound.add(b.channel);
        for (ListBinding b : lists) bound.add(b.channel);
        channels.retainAll(bound);
    }

    /** 文書がチャンネル {@code channel} を結んでいるか（どのスレッドからでもよい）。 */
    boolean uses(String channel) {
        return channels.contains(channel);
    }

    private void use(String channel) {
        if (session.steered()) return;
        if (channels.add(channel)) ClientPubSubManager.requestSubscribe(channel);
        refresh(channel);
    }

    // ---- テンプレート変数 ----

    /** Minecraft のスレッドが今テンプレート変数をコピーして渡すべきか（使わない文書にはコピーしない。コピーするのは 100 ms に 1 回まで）。 */
    boolean wantsEnv(double nowMs) {
        return !noVariables && nowMs - envLastUpdate >= ClientLocalEnvProvider.ENV_INTERVAL_MS;
    }

    /** テンプレート変数を値 {@code env} で書き直す（論理の側。前にコピーしてから間が短ければ、変わったページの値だけ）。 */
    void tickVariables(@Nullable Map<String, String> env, double nowMs) {
        if (noVariables) return;
        if (env == null || nowMs - envLastUpdate < ClientLocalEnvProvider.ENV_INTERVAL_MS) {
            if (variables.applyValues(session.stateStore()::find)) session.view().requestFrame();
            return;
        }
        envLastUpdate = nowMs;
        applyVariablesNow(env);
    }

    /** テンプレート変数を今すぐ書き直す（サーバーのページを当てて字句を足した後。間の制限を受けない）。 */
    void applyVariablesNow(@Nullable Map<String, String> env) {
        if (env == null) return;
        boolean changed = variables.takeTranslation(env);
        if (changed) {
            session.stateStore().reapply(); // 訳とページの値の文は、エンジンが解き直す
            variables.adopt();
        }
        if (variables.apply(env, session.stateStore()::find) | changed) session.view().requestFrame();
    }

    // ---- pub/sub ----

    @Override
    public void bindData(Element el, String channel, String path, String attribute) {
        data.removeIf(b -> b.target == el && b.attribute.equals(attribute));
        data.add(new DataBinding(el, channel, path, attribute));
        use(channel);
    }

    @Override
    public void bindVirtualList(Element el, String channel, HTMLTemplateElement template, int itemW, int itemH) {
        lists.removeIf(b -> b.target == el);
        lists.add(new ListBinding(el, channel, template, itemW, itemH));
        use(channel);
    }

    /** チャンネル {@code channel} の値を結んだ要素へコピーする（論理の側）。 */
    void refresh(String channel) {
        boolean listChanged = false;
        for (ListBinding b : List.copyOf(lists)) {
            if (!b.channel.equals(channel) || !b.target.isConnected()) continue;
            VirtualList.render(b.target, b.template, ClientPubSubManager.channelRows(channel), b.itemW, b.itemH);
            listChanged = true;
        }
        for (DataBinding b : data) {
            if (!b.channel.equals(channel) || !b.target.isConnected()) continue;
            Object value = ClientPubSubManager.getChannelData(channel).get(b.path);
            if (value == null) continue;
            String v = String.valueOf(value);
            if ("text".equals(b.attribute)) {
                if (!v.equals(b.target.getTextContent())) b.target.setTextContent(v);
            } else if (!v.equals(b.target.getAttribute(b.attribute))) {
                b.target.setAttribute(b.attribute, v);
            }
        }
        if (listChanged) session.view().requestFrame();
    }

    // ---- HUD・追跡表示 ----

    @Override
    public void bindHud(Element el, String origDisplay, List<String> requireNbt) {
        HudBindings.bindHud(session, el, origDisplay, requireNbt);
    }

    @Override
    public void bindTracker(Element el, double radius, double yOffset, String targetType, List<String> requireNbt) {
        HudBindings.bindTracker(session, el, radius, yOffset, targetType, requireNbt);
    }
}
