package com.nishiyu.enderframelib.devtools.pagetest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.nishiyu.enderframelib.devtools.page.PageKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * 試験 1 つ（JSON のファイル 1 つ）。
 *
 * @param name      名前（ファイル名から {@code .json} を除いたもの）
 * @param page      開く頁（{@code mymod:shop}）
 * @param width     頁の幅（CSS px）
 * @param height    頁の高さ
 * @param scale     1 CSS px を何画素で撮るか
 * @param values    頁に渡す値
 * @param variables テンプレート変数の値（{@code @} 付き）
 * @param tolerance 同じとみなす、色の差（0〜255）
 * @param allow     違ってもよい画素の数
 */
record PageTest(String name, String page, int width, int height, float scale, Map<String, Object> values, Map<String, String> variables, int tolerance, int allow, List<Step> steps) {
    /** 手順 1 つ。 */
    sealed interface Step {
        record Click(String on, boolean right) implements Step {}

        record Hover(String on) implements Step {}

        /** @param into 先に押す欄（null なら、今フォーカスのある欄） */
        record Type(String text, @Nullable String into) implements Step {}

        record Key(PageKey key) implements Step {}

        /** 下へ {@code by} px 送る。 */
        record Scroll(String on, double by) implements Step {}

        /** ホイールを下へ {@code by} 目盛り回す。 */
        record Wheel(String on, double by) implements Step {}

        record Wait(double ms) implements Step {}

        record WaitFor(String selector) implements Step {}

        record Set(Map<String, Object> values) implements Step {}

        record Expect(String on, String text) implements Step {}

        /** @param value 一緒に送るはずの値（null なら、見ない） */
        record Sent(String action, @Nullable String value) implements Step {}

        record Shot(String name) implements Step {}
    }

    /** 試験と絵の名前。ファイルとフォルダーの名前になる。 */
    static final Pattern NAME = Pattern.compile("[a-z0-9_][a-z0-9_.-]{0,63}");
    private static final int MOST_PIXELS = 4096;

    /** {@code json} を読む。書き間違いは、どこがどう違うかを言う {@link JsonParseException}。 */
    static PageTest parse(String name, String json) {
        if (!JsonParser.parseString(json).isJsonObject()) throw new JsonParseException("a page test is one { … }");
        Fields f = new Fields("the test", JsonParser.parseString(json).getAsJsonObject());
        String page = f.text("page");
        int width = 400, height = 300;
        if (f.has("size")) {
            JsonArray size = f.list("size");
            if (size.size() != 2) throw new JsonParseException("\"size\" is [width, height]");
            width = whole("size", size.get(0), 1, MOST_PIXELS);
            height = whole("size", size.get(1), 1, MOST_PIXELS);
        }
        float scale = f.has("scale") ? (float) f.number("scale") : 1;
        if (!(scale >= 0.25f) || width * scale > MOST_PIXELS || height * scale > MOST_PIXELS) throw new JsonParseException("\"scale\" makes a picture that is too small or over " + MOST_PIXELS + " pixels");
        Map<String, Object> values = f.has("values") ? f.values("values") : Map.of();
        Map<String, String> variables = new LinkedHashMap<>(Map.of("@lang", "en_us", "@fps", "60"));
        if (f.has("variables")) f.values("variables").forEach((key, value) -> variables.put(key.startsWith("@") ? key : "@" + key, String.valueOf(value)));
        int tolerance = f.has("tolerance") ? whole("tolerance", f.take("tolerance"), 0, 255) : 2, allow = f.has("allow") ? whole("allow", f.take("allow"), 0, Integer.MAX_VALUE) : 0;
        List<Step> steps = new ArrayList<>();
        Set<String> shots = new LinkedHashSet<>();
        int at = 0;
        for (JsonElement each : f.list("steps")) {
            at++;
            if (!each.isJsonObject()) throw new JsonParseException("step " + at + " is not { … }");
            Fields s = new Fields("step " + at, each.getAsJsonObject());
            Step step = step(s);
            s.done();
            if (step instanceof Step.Shot shot && !shots.add(shot.name)) throw new JsonParseException("step " + at + ": there is already a shot named " + shot.name);
            steps.add(step);
        }
        f.done();
        if (shots.isEmpty() && steps.stream().noneMatch(s -> s instanceof Step.Expect || s instanceof Step.Sent)) throw new JsonParseException("the test checks nothing: add a \"shot\", an \"expect\" or a \"sent\" step");
        return new PageTest(name, page, width, height, scale, values, variables, tolerance, allow, List.copyOf(steps));
    }

    private static Step step(Fields s) {
        if (s.has("click")) return new Step.Click(s.text("click"), s.has("button") && switch (s.text("button")) {
            case "left" -> false;
            case "right" -> true;
            default -> throw new JsonParseException(s.where + ": \"button\" is \"left\" or \"right\"");
        });
        if (s.has("hover")) return new Step.Hover(s.text("hover"));
        if (s.has("type")) return new Step.Type(s.text("type"), s.has("into") ? s.text("into") : null);
        if (s.has("key")) {
            try {
                return new Step.Key(PageKey.of(s.text("key")));
            } catch (IllegalArgumentException e) {
                throw new JsonParseException(s.where + ": " + e.getMessage());
            }
        }
        if (s.has("scroll")) return new Step.Scroll(s.text("scroll"), s.number("by"));
        if (s.has("wheel")) return new Step.Wheel(s.text("wheel"), s.number("by"));
        if (s.has("wait")) {
            JsonElement wait = s.take("wait");
            if (wait instanceof JsonPrimitive p && p.isString()) return new Step.WaitFor(p.getAsString());
            return new Step.Wait(whole("wait", wait, 0, 60_000));
        }
        if (s.has("set")) return new Step.Set(s.values("set"));
        if (s.has("expect")) return new Step.Expect(s.text("expect"), s.text("text"));
        if (s.has("sent")) return new Step.Sent(s.text("sent"), s.has("value") ? s.text("value") : null);
        if (s.has("shot")) {
            String shot = s.text("shot");
            if (!NAME.matcher(shot).matches()) throw new JsonParseException(s.where + ": a shot's name is made of a-z, 0-9, '_', '-' and '.': " + shot);
            return new Step.Shot(shot);
        }
        throw new JsonParseException(s.where + ": no such step: " + s.object.keySet());
    }

    private static int whole(String name, JsonElement value, int least, int most) {
        double number = value instanceof JsonPrimitive p && p.isNumber() ? p.getAsDouble() : Double.NaN;
        if (number != Math.rint(number) || number < least || number > most) throw new JsonParseException("\"" + name + "\" is a whole number from " + least + " to " + most);
        return (int) number;
    }

    /** 1 つの {@code { … }}。読まなかった名前は、書き間違いとして知らせる（{@link #done}）。 */
    private static final class Fields {
        final String where;
        final JsonObject object;
        private final Set<String> read = new LinkedHashSet<>();

        Fields(String where, JsonObject object) {
            this.where = where;
            this.object = object;
        }

        boolean has(String name) { return object.has(name); }

        JsonElement take(String name) {
            read.add(name);
            JsonElement value = object.get(name);
            if (value == null) throw new JsonParseException(where + ": \"" + name + "\" is missing");
            return value;
        }

        String text(String name) {
            if (take(name) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
            throw new JsonParseException(where + ": \"" + name + "\" is a text");
        }

        double number(String name) {
            if (take(name) instanceof JsonPrimitive p && p.isNumber()) return p.getAsDouble();
            throw new JsonParseException(where + ": \"" + name + "\" is a number");
        }

        JsonArray list(String name) {
            if (take(name) instanceof JsonArray list) return list;
            throw new JsonParseException(where + ": \"" + name + "\" is a list");
        }

        Map<String, Object> values(String name) {
            if (!(take(name) instanceof JsonObject values)) throw new JsonParseException(where + ": \"" + name + "\" is { … }");
            Map<String, Object> read = new LinkedHashMap<>();
            values.asMap().forEach((key, value) -> { if (!value.isJsonNull()) read.put(key, plain(value)); });
            return read;
        }

        void done() {
            for (String name : object.keySet()) if (!read.contains(name)) throw new JsonParseException(where + ": \"" + name + "\" is not used here");
        }

        private static Object plain(JsonElement value) {
            return switch (value) {
                case JsonArray list -> list.asList().stream().filter(v -> !v.isJsonNull()).map(Fields::plain).toList();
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
}
