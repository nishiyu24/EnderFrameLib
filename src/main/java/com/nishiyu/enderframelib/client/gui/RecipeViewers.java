package com.nishiyu.enderframelib.client.gui;

import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

/** アイテムのレシピを、入っているレシピの MOD（JEI・EMI・REI）の画面で開く（EF14-1）。つなぐ側が口を置く。Minecraft のスレッドで使う。 */
public final class RecipeViewers {
    private final Map<String, Consumer<ItemStack>> viewers = new ConcurrentSkipListMap<>();

    /** レシピの MOD {@code mod} の画面を開く口を置く（同じ MOD の前の口は外れる）。 */
    public void set(String mod, Consumer<ItemStack> show) { viewers.put(mod, show); }

    public void remove(String mod) { viewers.remove(mod); }

    /** {@code stack} を作るレシピを開く。開いたら true（レシピの MOD が無い・そのアイテムのレシピが無いなら false）。 */
    public boolean show(ItemStack stack) {
        if (stack.isEmpty()) return false;
        Screen before = Minecraft.getInstance().screen;
        for (Consumer<ItemStack> viewer : viewers.values()) {
            viewer.accept(stack);
            if (Minecraft.getInstance().screen != before) return true;
        }
        return false;
    }
}
