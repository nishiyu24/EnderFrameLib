package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.HudOptions;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** スクリプトが書いた {@code {yaw: 90, still: true}} の形の指定。知らない名前と、型の違う値は、書いた人に分かる文で断る。 */
final class ScriptOptions {
    private final Map<String, Object> values = new HashMap<>();

    /**
     * @param what  何の指定か（{@code "a hologram"}）
     * @param known 書ける名前
     */
    ScriptOptions(String what, Set<String> known, Map<String, Object> written) {
        written.forEach((key, value) -> {
            if (!known.contains(key)) throw new IllegalArgumentException(what + " has no option '" + key + "'. It can have " + new TreeSet<>(known));
            Object plain = ScriptValues.unwrapped(value);
            if (plain != null) values.put(key, plain);
        });
    }

    /** HUD の出し方: {@code {front: true, seconds: 5}}。 */
    static HudOptions hud(Map<String, Object> written) {
        ScriptOptions given = new ScriptOptions("a HUD", Set.of("front", "seconds"), written);
        return new HudOptions(given.flag("front", false), given.number("seconds", 0));
    }

    boolean has(String key) { return values.containsKey(key); }

    @Nullable Object get(String key) { return values.get(key); }

    /** 文字の並び。1 つなら、そのまま書いてもよい。 */
    List<String> texts(String key) {
        Object value = values.get(key);
        if (value == null) return List.of();
        List<String> texts = new ArrayList<>();
        for (Object each : value instanceof Iterable<?> many ? many : List.of(value)) {
            if (!(ScriptValues.unwrapped(each) instanceof CharSequence text)) throw new IllegalArgumentException(key + " is a text or a list of texts, not " + value);
            texts.add(text.toString());
        }
        return texts;
    }

    float number(String key, float otherwise) {
        Object value = values.get(key);
        if (value == null) return otherwise;
        if (value instanceof Number number && Float.isFinite(number.floatValue())) return number.floatValue();
        throw new IllegalArgumentException(key + " is a number, not " + value);
    }

    boolean flag(String key, boolean otherwise) {
        Object value = values.get(key);
        if (value == null) return otherwise;
        if (value instanceof Boolean flag) return flag;
        throw new IllegalArgumentException(key + " is true or false, not " + value);
    }
}
