package com.nishiyu.enderframelib.resource;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.nishiyu.enderframelib.api.ItemText;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * ページに書いたアイテム（{@link ItemText} の形。{@code 名前空間:id[部品]*数}。部品と数は省ける）を読む。どのスレッドから呼んでもよい。
 *
 * <p>ページの持ち主（サーバー）が書いた見た目のためのもので、クライアントが送ってきた文字を読んでアイテムを渡すのに使ってはならない。</p>
 */
public final class ItemReader {
    /** 括弧の入れ子の上限（Minecraft の読み手は、入れ子のぶんだけ呼び出しを重ねる）。 */
    private static final int MOST_NESTED = 64;

    private ItemReader() {}

    /**
     * {@code written} のアイテム。名前が不正・登録に無い・長すぎるなら空。部品が読めなければ（この側に無い MOD の部品など）、部品の無いアイテム。
     */
    public static ItemStack read(String written, HolderLookup.Provider registries) {
        String text = written.trim();
        if (text.isEmpty() || text.length() > ItemText.MAX_LENGTH) return ItemStack.EMPTY;
        int components = text.indexOf('['), closed = text.lastIndexOf(']') + 1, star = text.indexOf('*');
        int end = components >= 0 ? Math.max(components, closed) : star >= 0 ? star : text.length();
        String after = text.substring(end).trim();
        int many = after.startsWith("*") ? number(after.substring(1).trim()) : 1;
        if (components >= 0 && !tooDeep(text)) {
            StringReader in = new StringReader(text.substring(0, end));
            try {
                var read = new ItemParser(registries).parse(in);
                if (!in.canRead()) return new ItemStack(read.item(), many, read.components());
            } catch (CommandSyntaxException | RuntimeException e) {
                // 下で、部品の無いアイテムにする
            }
        }
        try {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(text.substring(0, components >= 0 ? components : end).trim()));
            return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, many);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY; // 名前の形が不正
        }
    }

    private static int number(String text) {
        try {
            return Math.max(1, Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    /** 文字列の中の括弧も数える（中に JSON が入ることがある）。 */
    private static boolean tooDeep(String text) {
        int depth = 0, most = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[' || c == '{') most = Math.max(most, ++depth);
            else if ((c == ']' || c == '}') && depth > 0) depth--;
        }
        return most > MOST_NESTED;
    }
}
