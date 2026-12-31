package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.StateNbtConverter;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** サーバーの状態（{@code UIState}）のパケットの値を、画面の状態のストア {@link ReactiveStateStore} へコピーする。 */
public final class ServerState {
    private ServerState() {}

    /** 画面を開いた: 状態の全体 {@code state} に置き換える。離れている間にサーバーで消えた鍵の値は残さない（EF2-16）。 */
    public static void open(ReactiveStateStore store, @Nullable CompoundTag state) {
        CompoundTag values = state != null ? state : new CompoundTag();
        store.dropServerKeysExcept(values.getAllKeys());
        change(store, values, List.of());
    }

    /** 差分が届いた: {@code removed} の鍵を消し、{@code changed} の値を入れる。 */
    public static void change(ReactiveStateStore store, CompoundTag changed, List<String> removed) {
        removed.forEach(store::remove);
        for (String key : changed.getAllKeys()) {
            Object value = StateNbtConverter.fromTag(changed.get(key));
            if (value instanceof List<?> items) store.setServerList(key, rows(items));
            else store.setServerValue(key, value);
        }
    }

    private static List<Map<String, String>> rows(List<?> items) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (Object item : items) {
            Map<String, String> row = new HashMap<>();
            if (item instanceof Map<?, ?> fields) {
                fields.forEach((name, value) -> {
                    if (name != null) row.put(String.valueOf(name), value != null ? String.valueOf(value) : "");
                });
            } else if (item != null) {
                row.put("_value", String.valueOf(item));
            } else {
                continue;
            }
            rows.add(row);
        }
        return rows;
    }
}
