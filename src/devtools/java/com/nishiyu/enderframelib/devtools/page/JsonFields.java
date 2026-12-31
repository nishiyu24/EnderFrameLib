package com.nishiyu.enderframelib.devtools.page;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** 1 つの {@code { … }}。読まなかった名前は、書き間違いとして知らせる（{@link #done}）。 */
public final class JsonFields {
    private final String where;
    private final JsonObject object;
    private final Set<String> read = new LinkedHashSet<>();

    public JsonFields(String where, JsonObject object) {
        this.where = where;
        this.object = object;
    }

    public String where() { return where; }

    public Set<String> names() { return object.keySet(); }

    public boolean has(String name) { return object.has(name); }

    public JsonElement take(String name) {
        read.add(name);
        JsonElement value = object.get(name);
        if (value == null) throw new JsonParseException(where + ": \"" + name + "\" is missing");
        return value;
    }

    public String text(String name) {
        if (take(name) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        throw new JsonParseException(where + ": \"" + name + "\" is a text");
    }

    public double number(String name) {
        if (take(name) instanceof JsonPrimitive p && p.isNumber()) return p.getAsDouble();
        throw new JsonParseException(where + ": \"" + name + "\" is a number");
    }

    /** {@code least} から {@code most} までの整数。 */
    public int whole(String name, int least, int most) { return whole(name, take(name), least, most); }

    public static int whole(String name, JsonElement value, int least, int most) {
        double number = value instanceof JsonPrimitive p && p.isNumber() ? p.getAsDouble() : Double.NaN;
        if (number != Math.rint(number) || number < least || number > most) throw new JsonParseException("\"" + name + "\" is a whole number from " + least + " to " + most);
        return (int) number;
    }

    public boolean yes(String name) {
        if (!has(name)) return false;
        if (take(name) instanceof JsonPrimitive p && p.isBoolean()) return p.getAsBoolean();
        throw new JsonParseException(where + ": \"" + name + "\" is true or false");
    }

    public JsonArray list(String name) {
        if (take(name) instanceof JsonArray list) return list;
        throw new JsonParseException(where + ": \"" + name + "\" is a list");
    }

    public Map<String, Object> values(String name) {
        if (!(take(name) instanceof JsonObject values)) throw new JsonParseException(where + ": \"" + name + "\" is { … }");
        Map<String, Object> read = new LinkedHashMap<>();
        values.asMap().forEach((key, value) -> { if (!value.isJsonNull()) read.put(key, plain(value)); });
        return read;
    }

    public void done() {
        for (String name : object.keySet()) if (!read.contains(name)) throw new JsonParseException(where + ": \"" + name + "\" is not used here");
    }

    /** {@link #values} と同じ。null と書いた名前は、null のまま入る（消すという意味）。 */
    public Map<String, Object> changes(String name) {
        Map<String, Object> changes = new LinkedHashMap<>(values(name));
        for (String key : ((JsonObject) object.get(name)).keySet()) changes.putIfAbsent(key, null);
        return changes;
    }

    /** 字・数・真偽・一覧・組にした値（null の所は抜く）。 */
    static Object plain(JsonElement value) {
        return switch (value) {
            case JsonArray list -> list.asList().stream().filter(v -> !v.isJsonNull()).map(JsonFields::plain).toList();
            case JsonObject object -> {
                Map<String, Object> map = new LinkedHashMap<>();
                object.asMap().forEach((key, v) -> { if (!v.isJsonNull()) map.put(key, plain(v)); });
                yield map;
            }
            case JsonPrimitive p when p.isBoolean() -> p.getAsBoolean();
            case JsonPrimitive p when p.isNumber() -> number(p.getAsDouble());
            default -> value.getAsString();
        };
    }

    private static Object number(double value) {
        if (value != Math.rint(value) || Math.abs(value) > 1L << 53) return value;
        if (Math.abs(value) <= Integer.MAX_VALUE) return (int) value;
        return (long) value;
    }
}
