package com.nishiyu.enderframelib.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/** 1 つの MOD のページが分け合う、残す値（{@link PageStorage}）。どのスレッドから使ってもよい。 */
public final class KeptValues {
    /** 1 つの MOD が残せる字の数（名前と値の合計）。 */
    public static final int LIMIT = 256 * 1024;

    private final Map<String, String> values;
    private final Consumer<KeptValues> changed;
    private int size;

    /** @param changed 変わるたびに呼ぶ */
    KeptValues(Map<String, String> values, Consumer<KeptValues> changed) {
        this.values = values;
        this.changed = changed;
        values.forEach((k, v) -> size += k.length() + v.length());
    }

    public synchronized @Nullable String get(String key) { return values.get(key); }

    /** @return 上限を超えるので残さなかったら false */
    public boolean set(String key, String value) {
        synchronized (this) {
            String before = values.get(key);
            if (value.equals(before)) return true;
            int next = size + value.length() - (before != null ? before.length() : -key.length());
            if (next > LIMIT) return false;
            values.put(key, value);
            size = next;
        }
        changed.accept(this);
        return true;
    }

    public void remove(String key) {
        synchronized (this) {
            String before = values.remove(key);
            if (before == null) return;
            size -= key.length() + before.length();
        }
        changed.accept(this);
    }

    public void clear() {
        synchronized (this) {
            if (values.isEmpty()) return;
            values.clear();
            size = 0;
        }
        changed.accept(this);
    }

    /** 残した順の名前。 */
    public synchronized List<String> keys() { return List.copyOf(values.keySet()); }

    synchronized Map<String, String> copy() { return new LinkedHashMap<>(values); }
}
