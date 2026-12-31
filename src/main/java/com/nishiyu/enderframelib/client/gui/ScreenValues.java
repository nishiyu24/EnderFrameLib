package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.ScreenState;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.SessionContext;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 画面の {@code state()}。値は持たず、画面が今映しているセッションのストア（{@link SessionContext#stateStore}）へ渡す。画面はセッションより長く
 * 残る（閉じた画面を MOD がまた出す）ので、作り直したセッションには、閉じたセッションの値を引き継ぐ（{@link #follow}）。
 */
final class ScreenValues implements ScreenState {
    /** 今のセッションのストア（閉じた後は、閉じたセッションのストア。値はそこに残る）。 */
    private volatile ReactiveStateStore store;

    ScreenValues(SessionContext session) {
        store = session.stateStore();
    }

    /** これからはこのセッションの値を読み書きする（Minecraft のスレッド）。 */
    void follow(SessionContext session) {
        ReactiveStateStore before = store;
        if (session.stateStore() == before) return;
        store = session.stateStore();
        store.takeOver(before);
    }

    /** サプライヤと見張りを外す（値は残す）。 */
    void clearBindings() { store.clearBindings(); }

    /** サプライヤを読み、変わった値をページへ渡す（描く前に毎フレーム。Minecraft のスレッド）。 */
    void syncToDom() { store.syncToDom(); }

    /** 値が変わっていなくても、ページの全体へ当て直す。 */
    void forceSync() { store.forceSync(); }

    @Override
    public ScreenState set(String key, @Nullable Object value) {
        store.set(key, value);
        return this;
    }

    @Override
    public ScreenState setList(String key, @Nullable List<Map<String, String>> rows) {
        store.setList(key, rows);
        return this;
    }

    @Override
    public ScreenState remove(String key) {
        store.remove(key);
        return this;
    }

    @Override
    public ScreenState bind(String key, Supplier<?> supplier) {
        store.bind(key, supplier);
        return this;
    }

    @Override
    public ScreenState watch(String key, Consumer<String> listener) {
        store.watch(key, listener);
        return this;
    }

    @Override public String get(String key) { return store.get(key); }

    @Override
    public int getInt(String key, int fallback) {
        try {
            return Integer.parseInt(get(key).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public float getFloat(String key, float fallback) {
        try {
            return Float.parseFloat(get(key).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public boolean getBoolean(String key) {
        String value = get(key).trim();
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }
}
