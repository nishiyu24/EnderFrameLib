package com.nishiyu.enderframelib.api;

import com.mojang.serialization.DynamicOps;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * An item with its enchantments, color, damage and every other component, as text for a page:
 *
 * <pre>{@code minecraft:diamond_sword[minecraft:damage=12,minecraft:enchantments={levels:{"minecraft:sharpness":5}}]
 * minecraft:bread*3}</pre>
 *
 * <p>It is what Minecraft's {@code /give} command reads, followed by {@code *} and the count when there is more than one. Values
 * do this by themselves: after {@code state.set("tool", stack)}, the page shows the item with
 * {@code <img src="item:{{tool}}">}. Use this class where there is no value, such as in HTML built by code. The text has quotes
 * in it, so escape it there.</p>
 *
 * <p>The same item always gives the same text. A text is at most {@link #MAX_LENGTH} characters long: when an item has more, such
 * as a box full of written books, its longest components are left out.</p>
 *
 * <p><b>Any of several items.</b> An item tag ({@code #minecraft:planks}), or several texts with {@code |} between them
 * ({@code minecraft:coal|minecraft:charcoal}), is a text too. Its picture shows one item after the other, one second each. All
 * pictures in the game change at the same moment, and the tooltip and the recipe viewer go with the item that is shown.</p>
 */
@ApiStatus.AvailableSince("2.0")
public final class ItemText {
    /** The longest text of an item. A page does not show an item whose text is longer. */
    public static final int MAX_LENGTH = 8192;
    /** 数（{@code *} と 10 桁）と括弧の分。 */
    private static final int AROUND = 16;

    private ItemText() {}

    /**
     * The text of {@code stack}, or {@code ""} for an empty stack. {@code registries} are those of the side the stack is on:
     * {@code level.registryAccess()}.
     */
    public static String of(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) return "";
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        List<String> components = components(stack, registries);
        int length = id.length() + AROUND + components.stream().mapToInt(c -> c.length() + 1).sum();
        while (length > MAX_LENGTH && !components.isEmpty()) {
            String longest = Collections.max(components, Comparator.comparingInt(String::length));
            components.remove(longest);
            length -= longest.length() + 1;
        }
        return id + (components.isEmpty() ? "" : "[" + String.join(",", components) + "]") + (stack.getCount() == 1 ? "" : "*" + stack.getCount());
    }

    /**
     * The text of everything that {@code ingredient} accepts, or {@code ""} for an empty ingredient. An {@code Ingredient} as a
     * value of a page becomes this text by itself.
     */
    public static String of(Ingredient ingredient, HolderLookup.Provider registries) { return join(RecipeSupport.get().choices(ingredient, registries)); }

    /** The text of any of {@code stacks}. Those that do not fit into {@link #MAX_LENGTH} are left out. */
    public static String anyOf(Collection<ItemStack> stacks, HolderLookup.Provider registries) {
        return join(stacks.stream().map(stack -> of(stack, registries)).toList());
    }

    /** {@code texts} のどれかを表す文字。 */
    @ApiStatus.Internal
    public static String join(Collection<String> texts) {
        StringBuilder out = new StringBuilder();
        for (String text : new LinkedHashSet<>(texts)) {
            if (text.isEmpty() || out.length() + (out.isEmpty() ? 0 : 1) + text.length() > MAX_LENGTH) continue;
            if (!out.isEmpty()) out.append('|');
            out.append(text);
        }
        return out.toString();
    }

    /** 元のアイテムと違う所（{@code 名前=値}・{@code !名前}）。Minecraft の持つ順は起動ごとに変わるので、名前の順に並べる。 */
    private static List<String> components(ItemStack stack, HolderLookup.Provider registries) {
        List<String> out = new ArrayList<>();
        if (stack.getComponentsPatch().isEmpty()) return out;
        DynamicOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        for (var e : stack.getComponentsPatch().entrySet()) {
            String name = String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey()));
            if (e.getValue().isEmpty()) out.add("!" + name);
            else value(e.getKey(), e.getValue(), ops).ifPresent(value -> out.add(name + "=" + value));
        }
        Collections.sort(out);
        return out;
    }

    /** 文字にできないもの（保存しない部品・この側の登録簿に無いものを指す部品）は落とす。 */
    @SuppressWarnings("unchecked")
    private static <T> Optional<Tag> value(DataComponentType<T> type, Optional<?> value, DynamicOps<Tag> ops) {
        var codec = type.codec();
        return codec == null ? Optional.empty() : codec.encodeStart(ops, (T) value.orElseThrow()).result();
    }
}
