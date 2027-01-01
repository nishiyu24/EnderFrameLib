package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.PageOwner;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.ServerState;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.dom.ForwardDeclarations;
import com.nishiyu.enderframelib.dom.McHostElements;
import com.nishiyu.enderframelib.network.StateNbtConverter;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.resource.PackPages;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * サーバーを通さずに開くページ 1 つ（EF12-4）: 手元のファイルか HTML と、その値。サーバーの {@code UIState} にあたるものを手元だけで持つので、サーバーに
 * この MOD が無くても動く。画面か HUD に出ている間だけセッションがあり、値はここに残る。Minecraft のスレッドで使う。
 */
public final class OwnPage {
    /**
     * ページの操作 1 つ。
     *
     * @param name    {@code onclick="buy:3"} の {@code buy}
     * @param value   {@code 3}。書いていなければ、イベントの値
     * @param element 要素の id（無ければ空）
     * @param event   {@code onclick} など
     */
    public record Action(String name, String value, String element, String event) {}

    /** ページの出来事を受ける側（Minecraft のスレッド）。 */
    public interface Listener {
        void action(Action action);

        /** 画面からも HUD からも消えた（値はまだ読める。{@link #isClosed} でなければ、また出せる）。 */
        void gone();

        /** 直されたファイルをページに出す直前。ページは、まだ前の姿。 */
        default void beforeNewFiles() {}
    }

    private final String sessionId;
    private Listener listener;
    private volatile boolean takesServerActions, tool;
    private final Map<String, Object> values = new LinkedHashMap<>();
    /** ページに渡した値の、ページでの文字。ページの値がこれと違えば、プレイヤーが打った値。 */
    private final Map<String, String> given = new HashMap<>();
    private @Nullable String template;
    private String html = "";
    private int width, height;
    private boolean zoomable;
    /** 出ていない間も残すか。 */
    private boolean kept;
    private boolean closed;

    /** @param sessionId ほかのページと重ならない名前 */
    public OwnPage(String sessionId) { this.sessionId = sessionId; }

    public void listener(Listener listener) { this.listener = listener; }

    /** {@code onclick="server:…"} と書いた操作も、サーバーへ送らずに {@link Listener} で受ける（開発のツールが、ページだけを試すとき）。 */
    public void takeServerActions() { takesServerActions = true; }

    /** 映すファイルか HTML を替える。値は残る。大きさは、画面として出すときのもの（0 なら画面いっぱい）。 */
    public void show(@Nullable String template, String html, int width, int height) {
        boolean same = html.equals(this.html) && (template == null ? this.template == null : template.equals(this.template));
        this.template = template;
        this.html = html;
        this.width = width;
        this.height = height;
        SessionContext session = session();
        if (session != null && !same) load(session);
    }

    /** 画面として出したとき、プレイヤーが拡大・縮小できるか（初めはできない）。次に出すときから。 */
    public void zoomable(boolean zoomable) { this.zoomable = zoomable; }

    /** 映すものを HTML に替える。大きさと値は残る。 */
    public void show(String html) { show(null, html, width, height); }

    /** 出ていない間も残す（{@link #close} まで）。 */
    public void keep() { kept = true; }

    public boolean isClosed() { return closed; }

    /** 出ている間のセッション（出ていなければ null）。 */
    public @Nullable SessionContext session() { return ClientWebManager.getSession(sessionId); }

    // ------------------------------------------------------------------ 値

    /** 値を入れる（null で消す）。 */
    public void set(String key, @Nullable Object value) {
        Object copy = StateNbtConverter.snapshot(value, ItemSpecs::text);
        if (copy != null) values.put(key, copy);
        else values.remove(key);
        SessionContext session = session();
        if (session != null) push(session, copy != null ? Map.of(key, copy) : Map.of(), copy != null ? List.of() : List.of(key));
    }

    /** 今の値。{@code data-model} の欄に打った値も（文字で）入る。 */
    public Map<String, Object> values() {
        SessionContext session = session();
        if (session != null) takeTyped(session);
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    private void push(SessionContext session, Map<String, Object> changed, List<String> removed) {
        CompoundTag tag = StateNbtConverter.toCompoundTag(changed);
        ServerState.change(session.stateStore(), tag, removed);
        removed.forEach(given::remove);
        changed.keySet().forEach(key -> given.put(key, session.stateStore().values().get(key)));
    }

    private void takeTyped(SessionContext session) {
        session.stateStore().values().forEach((key, text) -> {
            if (text.equals(given.get(key))) return;
            given.put(key, text);
            values.put(key, text);
        });
    }

    // ------------------------------------------------------------------ 出す

    /** 画面として出す。 */
    public void openScreen() {
        if (closed) return;
        opened(() -> ScreenPage.firstSize(width, height, false, zoomable && template != null ? PackPages.file(template) : null));
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !(mc.screen instanceof UiScreen shown && shown.getWebSessionId().equals(sessionId))) mc.setScreen(new UiScreen(sessionId, width, height, null, zoomable));
    }

    /** HUD として出す。時間で消すものは、消えるときに閉じる（{@link #keep} していなければ）。 */
    public void openHud(HudOptions options) {
        if (closed) return;
        opened(WebHudRenderer::pageSize);
        HudList.show(sessionId, options);
    }

    /** 画面にも HUD にも出さずに開く。動かすのは呼び手だけ（{@link SessionContext#steer}）で、サーバーへも送らない。 */
    public SessionContext openUnseen(PageSize size) {
        takeServerActions();
        ClientWebManager.getOrCreateSession(sessionId, () -> size).steer();
        fill(session());
        return session();
    }

    /** ツールが自分のために開く（{@link PageOwner#isTool}）。出す所は、呼び手が決めて描く。もう開いていれば、大きさだけを合わせる。 */
    public SessionContext openForTool(PageSize size) {
        takeServerActions();
        tool = true;
        opened(() -> size);
        SessionContext session = session();
        session.requestResize(size.width(), size.height(), size.dpr());
        return session;
    }

    private void opened(Supplier<PageSize> size) {
        if (session() != null) return;
        fill(ClientWebManager.getOrCreateSession(sessionId, size));
    }

    private void fill(SessionContext session) {
        session.owner(new Owner());
        load(session);
        given.clear();
        push(session, values, List.of());
    }

    private void load(SessionContext session) {
        ClientTemplate file = template != null ? ClientTemplateManager.getTemplate(template) : null;
        session.setKind(file != null ? SessionKind.TEMPLATE : SessionKind.LOCAL);
        session.missingTemplate(file == null ? template : null);
        String text = html;
        session.post(() -> {
            if (file != null) session.loadTemplate(file, 0, 0);
            else session.loadLocalHtml(text, 0, 0);
        });
    }

    /** 画面からも HUD からも下げる。{@link #keep} したページは残る。 */
    public void hide() {
        SessionContext session = session();
        if (session == null) return;
        ClientWebManager.clearSession(sessionId); // 先に閉じる。画面は、閉じたセッションに触らない
        HudList.clear(session);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof UiScreen shown && shown.getWebSessionId().equals(sessionId)) mc.screen.onClose();
    }

    public void close() {
        kept = false;
        closed = true;
        hide();
    }

    private final class Owner implements PageOwner {
        @Override
        public void action(String elementId, String eventName, String written, String value) {
            UiActionC2SPacket read = UiActionC2SPacket.of("", written, elementId, eventName, UiActionC2SPacket.hasArgument(written) ? "" : value);
            ClientLogicThreads.toGame(() -> {
                if (!closed) listener.action(new Action(read.action(), read.value(), read.elementId(), read.eventName()));
            });
        }

        @Override public boolean takesServerActions() { return takesServerActions; }

        @Override public boolean isTool() { return tool; }

        @Override public void beforeNewFiles() { listener.beforeNewFiles(); }

        @Override
        public void closed(SessionContext session) {
            if (session() != null) return; // もう新しいセッションで出し直した
            takeTyped(session);
            if (!kept) closed = true;
            listener.gone();
        }
    }

    // ------------------------------------------------------------------ ページに書いてあること

    /** ページに書いてある操作の名前（ファイルが無ければ空）。サーバーへ送ると書いたものは入らない。 */
    public Set<String> actions() {
        ClientTemplate file = template != null ? ClientTemplateManager.getTemplate(template) : null;
        Set<String> names = new HashSet<>();
        for (Node node : McHostElements.documentParser().parseFromString(file != null ? file.html() : html, "text/html").querySelectorAll("*")) {
            if (node instanceof Element element) names.addAll(ForwardDeclarations.localActionNames(element));
        }
        return names;
    }
}
