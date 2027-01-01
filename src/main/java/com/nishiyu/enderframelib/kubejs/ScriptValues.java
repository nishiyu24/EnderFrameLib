package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.rhino.BaseFunction;
import dev.latvian.mods.rhino.Undefined;
import dev.latvian.mods.rhino.Wrapper;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** スクリプトの値と、ページの値（{@link com.nishiyu.enderframelib.api.state.UIState#set}）の間の変換。 */
final class ScriptValues {
    private static final int MAX_DEPTH = 32;
    /** これより大きい整数は、JavaScript の数では正しく持てない。 */
    private static final double MAX_WHOLE = 1L << 53;

    private ScriptValues() {}

    /**
     * スクリプトの値をページの値にする。JavaScript の数は全て小数なので、整数は整数に戻す（{@code 3} が {@code 3.0} と出ないように）。
     *
     * @throws IllegalArgumentException ページに出せない値（関数・循環した表など）。スクリプトの行は KubeJS が付ける
     */
    static @Nullable Object plain(String key, @Nullable Object value) { return plain(key, value, 0); }

    private static @Nullable Object plain(String key, @Nullable Object value, int depth) {
        if (depth > MAX_DEPTH) throw new IllegalArgumentException("the value '" + key + "' is nested too deep, or contains itself");
        return switch (value) {
            case null -> null;
            case Undefined ignored -> null;
            case CharSequence text -> text.toString();
            case Double number -> whole(number);
            case Boolean known -> known;
            case Number known -> known;
            case ItemStack stack -> stack.copy(); // 文字にするのは、ページに入れるとき（登録簿が、サーバーとクライアントで違う）
            case Ingredient ingredient -> ingredient; // 同じ
            case Component text -> text.getString();
            case ResourceKey<?> k -> k.location().toString();
            case ResourceLocation name -> name.toString();
            case UUID known -> known.toString();
            case Tag tag -> tag;
            case Map<?, ?> map -> {
                Map<String, Object> out = new LinkedHashMap<>();
                map.forEach((k, v) -> out.put(String.valueOf(k), plain(key + "." + k, v, depth + 1)));
                yield out;
            }
            case Iterable<?> list -> {
                List<Object> out = new ArrayList<>();
                for (Object item : list) out.add(plain(key + "[" + out.size() + "]", item, depth + 1));
                yield out;
            }
            case Object[] list -> plain(key, Arrays.asList(list), depth);
            case byte[] known -> known;
            case int[] known -> known;
            case long[] known -> known;
            case Enum<?> known -> known.toString();
            case Wrapper wrapped -> plain(key, wrapped.unwrap(), depth + 1);
            default -> throw new IllegalArgumentException("the value '" + key + "' is a " + (value instanceof BaseFunction ? "function" : value.getClass().getSimpleName())
                    + ". A page can show text, numbers, true and false, items, lists and objects of these");
        };
    }

    /** 包みと {@code undefined} を外した値。 */
    static @Nullable Object unwrapped(@Nullable Object value) {
        Object bare = value;
        while (bare instanceof Wrapper wrapped) bare = wrapped.unwrap();
        return bare instanceof Undefined ? null : bare;
    }

    private static Object whole(double number) {
        if (number != Math.rint(number) || Math.abs(number) > MAX_WHOLE) return number;
        return number == (int) number ? (Object) (int) number : (Object) (long) number;
    }
}
