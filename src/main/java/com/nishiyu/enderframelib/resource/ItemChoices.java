package com.nishiyu.enderframelib.resource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * 候補が 2 つ以上あるアイテムの文字（{@link com.nishiyu.enderframelib.api.ItemText} の {@code a|b|#タグ}。EF14-1）から、今見せる 1 つを選ぶ。
 * どれを見せるかは時刻だけで決まるので、どのページの絵も、同じ瞬間に次へ替わる。どのスレッドから呼んでもよい。
 */
public final class ItemChoices {
    /** 1 つを見せる時間（ミリ秒）。 */
    public static final int TURN_MS = 1000;

    private ItemChoices() {}

    /** 候補を並べた文字かもしれないか（名前の中の {@code |} でも真になる。違えば {@link #of(String)} が 1 つだけ返す）。 */
    private static boolean several(String text) { return text.startsWith("#") || text.indexOf('|') >= 0; }

    /** 時刻 {@code nowMs} に見せる番の番号。 */
    public static long turn(double nowMs) { return (long) Math.floor(nowMs / TURN_MS); }

    /** 番 {@code turn} に見せるアイテムの文字（候補が無ければ空）。 */
    public static String at(String text, long turn) {
        String trimmed = text.trim();
        if (!several(trimmed)) return trimmed;
        List<String> items = of(trimmed);
        return items.isEmpty() ? "" : items.get(Math.floorMod(turn, items.size()));
    }

    /** 全ての候補（書いた順。タグは中のアイテムに開く）。無いタグと空のタグからは何も出ない。 */
    public static List<String> of(String text) { return of(text, ItemChoices::inTag); }

    /** @param inTag タグの名前から、中のアイテムの名前 */
    static List<String> of(String text, Function<ResourceLocation, List<String>> inTag) {
        String trimmed = text.trim();
        if (!several(trimmed)) return List.of(trimmed);
        List<String> items = new ArrayList<>();
        for (String part : split(trimmed)) {
            if (part.startsWith("#")) tag(part, inTag, items);
            else if (!part.isEmpty()) items.add(part);
        }
        return List.copyOf(items);
    }

    /** 描くたびに開き直さないための、候補の一覧の記憶（タグの中身は読み直されるので、番が替わるたびに作り直す）。どのスレッドから呼んでもよい。 */
    public static final class Memory {
        private static final int MOST = 256;

        private record Kept(long turn, List<String> items) {}

        private final Function<ResourceLocation, List<String>> inTag;
        private final Map<String, Kept> kept = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Kept> eldest) { return size() > MOST; }
        });

        public Memory() { this(ItemChoices::inTag); }

        Memory(Function<ResourceLocation, List<String>> inTag) { this.inTag = inTag; }

        /** 番 {@code turn} の、{@link ItemChoices#of(String)}。 */
        public List<String> of(String text, long turn) {
            if (!several(text.trim())) return List.of(text.trim());
            Kept last = kept.get(text);
            if (last != null && last.turn == turn) return last.items;
            List<String> items = ItemChoices.of(text, inTag);
            kept.put(text, new Kept(turn, items));
            return items;
        }
    }

    /** 引用符と括弧の外の {@code |} で分ける（アイテムの名前などの中の {@code |} では分けない）。 */
    static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        int from = 0, depth = 0;
        char quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == '\\') i++;
                else if (c == quote) quote = 0;
            } else if (depth > 0 && (c == '"' || c == '\'')) {
                quote = c;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if ((c == ']' || c == '}') && depth > 0) {
                depth--;
            } else if (c == '|' && depth == 0) {
                out.add(text.substring(from, i).trim());
                from = i + 1;
            }
        }
        out.add(text.substring(from).trim());
        return out;
    }

    /** {@code #名前空間:タグ} か {@code #名前空間:タグ*数} の中のアイテム。 */
    private static void tag(String part, Function<ResourceLocation, List<String>> inTag, List<String> out) {
        int star = part.indexOf('*');
        ResourceLocation name = ResourceLocation.tryParse(part.substring(1, star < 0 ? part.length() : star).trim());
        if (name == null) return;
        String count = star < 0 ? "" : part.substring(star);
        for (String item : inTag.apply(name)) out.add(item + count);
    }

    private static List<String> inTag(ResourceLocation name) {
        List<String> out = new ArrayList<>();
        for (Holder<Item> item : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, name))) out.add(BuiltInRegistries.ITEM.getKey(item.value()).toString());
        return out;
    }
}
