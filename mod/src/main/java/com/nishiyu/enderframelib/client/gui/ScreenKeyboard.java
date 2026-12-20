package com.nishiyu.enderframelib.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * Minecraft の画面のキーボードの補助（M6f-7C で振り分けをビューの入力の口へ移し、ここには Minecraft のスレッドで読む値だけを残した）。
 */
final class ScreenKeyboard {
    private ScreenKeyboard() {}

    /** 修飾キー（GLFW）に、Minecraft が押していると知っている修飾キーを足す（Minecraft のスレッドで読む）。 */
    static int hostModifiers(int modifiers) {
        int mods = modifiers;
        if (safe(Screen::hasControlDown)) mods |= GLFW.GLFW_MOD_CONTROL;
        if (safe(Screen::hasShiftDown)) mods |= GLFW.GLFW_MOD_SHIFT;
        if (safe(Screen::hasAltDown)) mods |= GLFW.GLFW_MOD_ALT;
        return mods;
    }

    private static boolean safe(java.util.function.BooleanSupplier read) {
        try {
            return read.getAsBoolean();
        } catch (Throwable headless) {
            return false;
        }
    }

    /** インベントリーのキーか（Minecraft の設定。ゲームの外では false）。 */
    static boolean isInventoryKey(int keyCode, int scanCode) {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.options != null && mc.options.keyInventory != null && mc.options.keyInventory.matches(keyCode, scanCode);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
