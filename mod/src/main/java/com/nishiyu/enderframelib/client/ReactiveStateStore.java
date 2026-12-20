package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.View;
import io.github.bulixengine.host.ViewState;
import io.github.bulixengine.web.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 画面とセッションの状態の店（{@code data-bind}・{@code data-model}・{@code data-if}・{@code data-for} ほかへ写す値）。M6f-7D でエンジンの内部の
 * {@code UiStateStore} の下位クラスをやめ、セッションのビューの公開の状態 {@link View#state()} へ値を渡す MOD の型にした（以前は画面の店・
 * セッションの店・ビューの店の 3 つが同じ文書を別々に結んでいた）。
 *
 * <p>値・一覧・サプライヤ・見張りはここが持つ（セッションを作り直しても値が残り、{@link #markAllDirty} の後に新しいビューへ渡し直す）。
 * DOM へ写すのはビューの論理の側（{@link ViewState} の約束）。値はどのスレッドから変えてもよく、サプライヤは {@link #syncToDom} を呼んだ
 * スレッドで読む。</p>
 */
public class ReactiveStateStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReactiveStateStore.class);

    private final String sessionId;
    private final Supplier<View> view;
    /** ビューへ渡す仕事をセッションの論理の側で動かす口（DOM へ写すのは論理の側。M3f-9b）。 */
    private final Consumer<Runnable> onLogic;
    private final Map<String, String> values = new ConcurrentHashMap<>();
    private final Map<String, List<Map<String, String>>> lists = new ConcurrentHashMap<>();
    private final Map<String, Supplier<?>> boundSuppliers = new ConcurrentHashMap<>();
    private final Map<String, List<Consumer<String>>> watchers = new ConcurrentHashMap<>();
    private final Set<String> loggedCallbackFailures = ConcurrentHashMap.newKeySet();
    /** 最後に値を渡したビュー（替われば全てを渡し直す）。 */
    private volatile View pushedTo;

    /** セッション {@code sessionId} のビューへ写す店（ビューへ渡すのはそのセッションの論理の側）。 */
    public ReactiveStateStore(String sessionId) {
        this(sessionId, () -> {
            SessionContext s = ClientWebManager.getSession(sessionId);
            return s != null ? s.view() : null;
        }, task -> {
            SessionContext s = ClientWebManager.getSession(sessionId);
            if (s != null) s.onLogic(task);
        });
    }

    /** {@code view} が今のビュー（無ければ null）を返し、{@code onLogic} がビューの論理の側で仕事を動かす店。 */
    public ReactiveStateStore(String sessionId, Supplier<View> view, Consumer<Runnable> onLogic) {
        this.sessionId = sessionId;
        this.view = Objects.requireNonNull(view, "view");
        this.onLogic = Objects.requireNonNull(onLogic, "onLogic");
    }

    public ReactiveStateStore set(String key, Object value) {
        return setInternal(key, value, true);
    }

    private ReactiveStateStore setInternal(String key, Object value, boolean notifyWatchers) {
        if (key == null) return this;
        String strVal = value != null ? String.valueOf(value) : "";
        String prev = values.put(key, strVal);
        if (Objects.equals(prev, strVal)) return this;
        if (notifyWatchers) {
            List<Consumer<String>> list = watchers.get(key);
            if (list != null) {
                for (Consumer<String> listener : list) {
                    try { listener.accept(strVal); } catch (RuntimeException e) { warnOnce("watcher", key, e); }
                }
            }
        }
        toView(state -> state.set(key, strVal));
        return this;
    }

    public ReactiveStateStore bind(String key, Supplier<?> supplier) {
        if (key != null && supplier != null) {
            boundSuppliers.put(key, supplier);
            try {
                setInternal(key, supplier.get(), false);
            } catch (RuntimeException e) { warnOnce("bind supplier", key, e); }
        }
        return this;
    }

    public ReactiveStateStore watch(String key, Consumer<String> listener) {
        if (key != null && listener != null) watchers.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(listener);
        return this;
    }

    /** サプライヤと見張りを外す（値は残す）。 */
    public void clearBindings() {
        boundSuppliers.clear();
        watchers.clear();
    }

    /**
     * 要素 {@code elementId} の値が変わった: その要素の {@code data-model} のキーへ値を入れる（論理の側で呼ぶ。要素の属性を読む）。
     */
    public void notifyElementModelChanged(String elementId, String newValue) {
        View v = view.get();
        if (v == null || v.isClosed() || elementId == null || elementId.isEmpty()) return;
        Element el = v.window().getDocument().getElementById(elementId);
        String modelKey = el != null ? el.getAttribute("data-model") : null;
        if (modelKey != null && !modelKey.isEmpty()) setInternal(modelKey.trim(), newValue, true);
    }

    /** 値（無ければビューの店が文書の {@code data-model} から取った初めの値。どちらも無ければ空）。 */
    public String get(String key) {
        String v = values.get(key);
        if (v != null) return v;
        View current = view.get();
        return current != null && !current.isClosed() ? current.state().get(key) : "";
    }

    public int getInt(String key, int defaultVal) {
        try {
            String v = get(key);
            return v.isEmpty() ? defaultVal : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) { return defaultVal; }
    }

    public float getFloat(String key, float defaultVal) {
        try {
            String v = get(key);
            return v.isEmpty() ? defaultVal : Float.parseFloat(v.trim());
        } catch (NumberFormatException e) { return defaultVal; }
    }

    public boolean getBoolean(String key) {
        String v = get(key).trim();
        return "true".equalsIgnoreCase(v) || "1".equals(v);
    }

    public ReactiveStateStore setList(String key, List<Map<String, String>> items) {
        if (key == null) return this;
        List<Map<String, String>> copy = new ArrayList<>();
        if (items != null) for (Map<String, String> item : items) copy.add(new HashMap<>(item));
        List<Map<String, String>> prev = lists.put(key, copy);
        if (!Objects.equals(prev, copy)) toView(state -> state.setList(key, copy));
        return this;
    }

    /** 値が変わっていなくても文書へ全体を当て直す。 */
    public void forceSync() {
        toView(state -> {
            pushAll(state);
            state.forceSync();
        });
    }

    /** 文書を作り直したとき用。次の {@link #syncToDom()} で全ての値を渡し直し、全体を当て直させる。 */
    public void markAllDirty() {
        pushedTo = null;
    }

    /** サプライヤを呼び手のスレッドで読み、変わった値をビューへ渡す。 */
    public void syncToDom() {
        for (Map.Entry<String, Supplier<?>> entry : boundSuppliers.entrySet()) {
            try {
                setInternal(entry.getKey(), entry.getValue().get(), false);
            } catch (RuntimeException e) { warnOnce("bind supplier", entry.getKey(), e); }
        }
        toView(state -> {}); // ビューが替わっていれば全てを渡し直す
    }

    /** 変わった値を文書へ写させる（{@link #syncToDom} と同じ。写すのはビューの論理の側）。 */
    public void applyToDom() {
        syncToDom();
    }

    /** ビューの店への仕事 {@code action} をセッションの論理の側で動かす（ビューが無い・閉じていれば何もしない）。 */
    private void toView(Consumer<ViewState> action) {
        onLogic.accept(() -> {
            ViewState state = state();
            if (state != null) action.accept(state);
        });
    }

    /** 今のビューの店（無ければ null。論理の側）。ビューが替わった（作り直した・{@link #markAllDirty}）なら全てを渡し直してから返す。 */
    private ViewState state() {
        View v = view.get();
        if (v == null || v.isClosed()) return null;
        ViewState state = v.state();
        if (pushedTo != v) {
            pushedTo = v;
            pushAll(state);
            state.forceSync();
        }
        return state;
    }

    private void pushAll(ViewState state) {
        values.forEach(state::set);
        lists.forEach(state::setList);
    }

    private void warnOnce(String kind, String key, Throwable t) {
        if (loggedCallbackFailures.add(kind + ":" + key)) {
            LOGGER.warn("[ReactiveStateStore] session={} の {} '{}' が例外を投げました（以後この組み合わせでは警告しません）", sessionId, kind, key, t);
        }
    }
}
