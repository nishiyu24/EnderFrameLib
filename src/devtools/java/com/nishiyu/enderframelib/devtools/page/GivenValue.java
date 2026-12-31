package com.nishiyu.enderframelib.devtools.page;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;

/** ページを試すために、人が欄に書いた仮の値（EF13-3）: {@code 12}・{@code true}・{@code [{"name": "A"}]} か、ただの字。 */
public final class GivenValue {
    /** 0 で始まる番号などは、数にすると字が変わるので、字のまま。 */
    private static final Pattern NUMBER = Pattern.compile("-?(0|[1-9][0-9]{0,14})(\\.[0-9]{1,9})?");
    private static final int ROWS = 3;

    private GivenValue() {}

    /**
     * 書いた字の値（空なら null: 渡さない）。
     *
     * @throws JsonParseException {@code [} か <code>{</code> で始まるのに、一覧や組として読めない
     */
    public static @Nullable Object read(String text) {
        String clean = text.strip();
        if (clean.isEmpty()) return null;
        if (clean.equals("true") || clean.equals("false") || NUMBER.matcher(clean).matches() || clean.startsWith("[") || clean.startsWith("{")) return JsonFields.plain(JsonParser.parseString(clean));
        return text;
    }

    /** 一覧の書き方の例（項目の名前つき）。一覧でなければ空。 */
    public static String shape(Set<String> fields) { return fields.isEmpty() ? "" : "[" + row(fields, "…") + "]"; }

    /** 値 {@code name} の、サンプルの字。一覧なら 3 行。 */
    public static String sample(String name, Set<String> fields) {
        if (fields.isEmpty()) return name;
        return IntStream.rangeClosed(1, ROWS).mapToObj(at -> row(fields, String.valueOf(at))).collect(Collectors.joining(", ", "[", "]"));
    }

    private static String row(Set<String> fields, String end) {
        return fields.stream().map(field -> "\"" + field + "\": \"" + (end.equals("…") ? end : field + " " + end) + "\"").collect(Collectors.joining(", ", "{", "}"));
    }
}
