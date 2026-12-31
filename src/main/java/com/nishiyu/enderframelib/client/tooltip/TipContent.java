package com.nishiyu.enderframelib.client.tooltip;

import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.client.ItemSpecs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * アイテム 1 つのツールチップに出すページの中身。Minecraft が集める行に混ぜて渡す（{@link ItemTooltips}）。
 *
 * @param values 鍵ごとの、文字か行の一覧
 * @param lines  Minecraft とほかの MOD が出す行（丸ごとのページだけ）
 */
record TipContent(TooltipPage page, ItemStack stack, Map<String, Object> values, List<TipText> lines) implements TooltipComponent {

    /** {@code rows} は、Minecraft とほかの MOD が集めた行（文字だけ）。 */
    static TipContent of(TooltipPage page, ItemStack stack, List<FormattedText> rows) {
        List<TipText> lines = rows.stream().map(TipText::of).toList();
        return new TipContent(page, stack, values(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), ItemSpecs.text(stack.copyWithCount(1)),
                stack.getCount(), lines, page.values().apply(stack)),
                page.whole() ? lines : List.of());
    }

    /** ページに渡す値。{@code given} は作り手が決めたもので、同じ鍵なら、こちらが勝つ。 */
    static Map<String, Object> values(String id, String item, int count, List<TipText> lines, @Nullable Map<String, ?> given) {
        TipText name = lines.isEmpty() ? new TipText(List.of()) : lines.getFirst();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("id", id);
        values.put("item", item);
        values.put("count", String.valueOf(count));
        values.put("name", name.plain());
        values.put("color", name.color() != null ? name.color() : "#ffffff");
        if (given != null) given.forEach((key, value) -> values.put(key, value instanceof List<?> list ? rows(list) : ItemSpecs.text(value)));
        return values;
    }

    /** 作り手が同じ一覧を書き換えて返しても、変わったと分かるようにコピーする。 */
    private static List<Map<String, String>> rows(List<?> list) {
        return list.stream().map(row -> {
            Map<String, String> copy = new LinkedHashMap<>();
            if (row instanceof Map<?, ?> cells) cells.forEach((key, value) -> copy.put(String.valueOf(key), ItemSpecs.text(value)));
            return copy;
        }).toList();
    }
}
