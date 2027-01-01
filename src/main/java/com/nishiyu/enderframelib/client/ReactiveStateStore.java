package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.resource.ControlValues;
import com.nishiyu.enderframelib.resource.EntityPoses;
import com.nishiyu.enderframelib.resource.PageProblems;
import io.github.bulixengine.host.View;
import io.github.bulixengine.host.ViewState;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * セッションの値のストア（{@code data-bind}・{@code data-model}・{@code data-if}・{@code data-for} ほかへコピーする値）。1 つのセッションに 1 つだけあり
 * （{@link SessionContext#stateStore}）、サーバーの値・画面の {@code state()}・欄に打った値が、全てここへ入る（EF8-5。以前は普通の画面が自分のストアを
 * 別に持ち、2 つのストアが同じページへ書いていた）。DOM へは、セッションのビューの公開の状態 {@link View#state()} を通してコピーする（M6f-7D）。
 *
 * <p>値はどのスレッドから変えてもよい。ビューへ渡すのは論理の側で、そのときのストアの値を渡すので、2 つのスレッドが同じ鍵を書いても、ページに出る値は
 * ストアの値と同じになる。サプライヤは {@link #syncToDom} を呼んだスレッドで読み、見張りは Minecraft のスレッドで呼ぶ。サプライヤと見張りは今の画面の
 * もので、画面がページを読むときと閉じるときに外す（{@link #clearBindings}）。</p>
 */
public class ReactiveStateStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReactiveStateStore.class);

    private final String sessionId;
    private final Supplier<View> view;
    /** ビューへ渡す仕事をセッションの論理の側で動かす口（DOM へコピーするのは論理の側。M3f-9b）。 */
    private final Consumer<Runnable> onLogic;
    private final PageProblems problems;
    private final Map<String, String> values = new ConcurrentHashMap<>();
    private final Map<String, List<Map<String, String>>> lists = new ConcurrentHashMap<>();
    /** サーバーが送った鍵（画面が自分で入れた鍵と分ける。{@link #dropServerKeysExcept}）。 */
    private final Set<String> serverKeys = ConcurrentHashMap.newKeySet();
    private final Map<String, Supplier<?>> boundSuppliers = new ConcurrentHashMap<>();
    private final Map<String, List<Consumer<String>>> watchers = new ConcurrentHashMap<>();
    private final Set<String> loggedCallbackFailures = ConcurrentHashMap.newKeySet();
    /** 最後に値を渡したビュー（替われば全てを渡し直す）。 */
    private volatile View pushedTo;

    /** {@code view} が今のビュー（無ければ null）を返し、{@code onLogic} がビューの論理の側で仕事を動かし、見張りの失敗を {@code problems} に足すストア。 */
    ReactiveStateStore(String sessionId, Supplier<View> view, Consumer<Runnable> onLogic, PageProblems problems) {
        this.sessionId = sessionId;
        this.view = Objects.requireNonNull(view, "view");
        this.onLogic = Objects.requireNonNull(onLogic, "onLogic");
        this.problems = Objects.requireNonNull(problems, "problems");
    }

    public ReactiveStateStore set(String key, Object value) {
        return setInternal(key, value, true);
    }

    private ReactiveStateStore setInternal(String key, Object value, boolean notifyWatchers) {
        if (key == null) return this;
        String strVal = ItemSpecs.text(value);
        String prev = values.put(key, strVal);
        if (Objects.equals(prev, strVal)) return this;
        if (notifyWatchers) notifyWatchers(key, strVal);
        push(key);
        controlChanged(key);
        return this;
    }

    /**
     * 見張りは画面のコードなので、Minecraft のスレッドで呼ぶ（サーバーの値と打った値は、論理のスレッドで変わる）。呼ぶまでに外れた見張りは呼ばない。
     * 値がもう替わっていても呼ばない（替えた方の知らせが別にある。古い値を後から伝えると、見張りだけが古い値で終わる）。
     */
    private void notifyWatchers(String key, String value) {
        if (!watchers.containsKey(key)) return;
        ClientLogicThreads.toGame(() -> {
            for (Consumer<String> listener : watchers.getOrDefault(key, List.of())) {
                if (!value.equals(values.getOrDefault(key, ""))) return;
                try { listener.accept(value); } catch (RuntimeException e) { warnOnce("watcher", key, e); }
            }
        });
    }

    /** 鍵 {@code key} の値と一覧を消す（文書では空の値・0 行になる）。 */
    public ReactiveStateStore remove(String key) {
        if (key == null) return this;
        serverKeys.remove(key);
        String prev = values.remove(key);
        if (prev != null) {
            if (!prev.isEmpty()) notifyWatchers(key, "");
            push(key);
            controlChanged(key);
        }
        if (lists.remove(key) != null) pushList(key);
        return this;
    }

    /** サーバーが送った値を入れる（同じ鍵の一覧は消す）。 */
    void setServerValue(String key, Object value) {
        if (lists.containsKey(key)) remove(key);
        serverKeys.add(key);
        set(key, value);
    }

    /** サーバーが送った一覧を入れる（同じ鍵の値は消す）。 */
    void setServerList(String key, List<Map<String, String>> rows) {
        if (values.containsKey(key)) remove(key);
        serverKeys.add(key);
        setList(key, rows);
    }

    /** 閉じたセッションのストア {@code old} から、サーバーが送ったもののほかを引き継ぐ。もうここにある鍵は、ここの方が新しい。 */
    public void takeOver(ReactiveStateStore old) {
        old.values.forEach((key, value) -> {
            if (old.serverKeys.contains(key) || values.putIfAbsent(key, value) != null) return;
            push(key);
            controlChanged(key);
        });
        old.lists.forEach((key, rows) -> {
            if (!old.serverKeys.contains(key) && lists.putIfAbsent(key, rows) == null) pushList(key);
        });
    }

    /** 前にサーバーが送った鍵のうち、{@code keep} に無いものを消す（画面が自分で入れた値は残す）。 */
    void dropServerKeysExcept(Set<String> keep) {
        for (String key : serverKeys) if (!keep.contains(key)) remove(key);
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

    /** 欄 {@code field} の値が、利用者の操作で {@code value} になった（論理の側）: その {@code data-model} の鍵へ入れる。 */
    public void fieldChanged(Element field, String value) {
        String key = field.getAttribute("data-model");
        if (key != null && !key.isEmpty()) set(key.trim(), value);
    }

    /** 値（無ければビューのストアが文書の {@code data-model} から取った初めの値。どちらも無ければ空）。 */
    public String get(String key) {
        String v = values.get(key);
        if (v != null) return v;
        View current = view.get();
        return current != null && !current.isClosed() ? current.state().get(key) : "";
    }

    /** {@code id} の {@code <mc-entity>} の立たせ方（決めていなければ、回る）。文書には聞かないので、どのスレッドからでもよい。 */
    public EntityPose entityPose(String id) { return id.isEmpty() ? EntityPose.TURNING : EntityPoses.read(values.get(EntityPoses.key(id))); }

    /** {@code id} の {@code <mc-entity>} の立たせ方を決める（null で、決めていない姿に戻す）。次のフレームで描き直す。 */
    public void entityPose(String id, @Nullable EntityPose pose) {
        if (pose != null) set(EntityPoses.key(id), EntityPoses.text(pose));
        else remove(EntityPoses.key(id));
    }

    /** ページの部品（値と一緒に運ぶ。{@link ControlValues}）。 */
    public List<PageControl> controls() { return ControlValues.read(values); }

    public void addControl(PageControl control) { set(ControlValues.key(control), ControlValues.text(control)); }

    public void removeControl(PageControl control) { remove(ControlValues.key(control)); }

    /** 部品が増えるか減るたびに、{@code then} を論理の側で呼ぶ。 */
    void onControls(Runnable then) { controlsChanged = then; }

    private volatile Runnable controlsChanged = () -> {};

    private void controlChanged(String key) { if (ControlValues.isKey(key)) onLogic.accept(controlsChanged); }

    /** {@link #get} と同じ。値が 1 度も入っていなければ null。 */
    @Nullable String find(String key) {
        String v = get(key);
        return v.isEmpty() && !values.containsKey(key) ? null : v;
    }

    /** 値か一覧のある鍵のコピー。 */
    public Set<String> keys() {
        Set<String> keys = new HashSet<>(values.keySet());
        keys.addAll(lists.keySet());
        return keys;
    }

    /** 今の値のコピー（一覧は入らない）。 */
    public Map<String, String> values() { return Map.copyOf(values); }

    public ReactiveStateStore setList(String key, List<Map<String, String>> items) {
        if (key == null) return this;
        List<Map<String, String>> copy = new ArrayList<>();
        if (items != null) for (Map<?, ?> item : items) copy.add(row(item));
        List<Map<String, String>> prev = lists.put(key, copy);
        if (!Objects.equals(prev, copy)) pushList(key);
        return this;
    }

    /** 行のコピー。スクリプトは、文字でない値も入れる。 */
    private static Map<String, String> row(Map<?, ?> cells) {
        Map<String, String> copy = new HashMap<>();
        cells.forEach((name, value) -> copy.put(String.valueOf(name), ItemSpecs.text(value)));
        return copy;
    }

    /** 値が変わっていなくても文書へ全体を当て直す。 */
    public void forceSync() {
        toView(state -> {
            pushAll(state);
            state.forceSync();
        });
    }

    /** 文書の節が替わった: ビューのストアの今の値（打った値を含む）を、文書の全体へ当て直す。 */
    void reapply() {
        toView(ViewState::forceSync);
    }

    /** サプライヤを呼び手のスレッドで読み、変わった値をビューへ渡す。 */
    public void syncToDom() {
        for (Map.Entry<String, Supplier<?>> entry : boundSuppliers.entrySet()) {
            try {
                setInternal(entry.getKey(), entry.getValue().get(), false);
            } catch (RuntimeException e) { warnOnce("bind supplier", entry.getKey(), e); }
        }
        applyToDom();
    }

    /** ビューが替わっていれば、全ての値を渡し直す（替わっていなければ列に入れない）。サプライヤは読まないので、どのスレッドから呼んでもよい。 */
    public void applyToDom() {
        if (pushedTo == null || pushedTo != view.get()) toView(state -> {});
    }

    private void push(String key) {
        toView(state -> state.set(key, values.getOrDefault(key, "")));
    }

    private void pushList(String key) {
        toView(state -> state.setList(key, lists.getOrDefault(key, List.of())));
    }

    /** ビューのストアへの仕事 {@code action} をセッションの論理の側で動かす（ビューが無い・閉じていれば何もしない）。 */
    private void toView(Consumer<ViewState> action) {
        onLogic.accept(() -> {
            ViewState state = state();
            if (state != null) action.accept(state);
        });
    }

    /** 今のビューのストア（無ければ null。論理の側）。ビューが替わったなら全てを渡し直してから返す。 */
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
        problems.failed(kind + " " + key, t);
        if (loggedCallbackFailures.add(kind + ":" + key)) {
            LOGGER.warn("[ReactiveStateStore] session={} の {} '{}' が例外を投げました（以後この組み合わせでは警告しません）", sessionId, kind, key, t);
        }
    }
}
