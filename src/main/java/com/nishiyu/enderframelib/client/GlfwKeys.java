package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.KeyMods;
import io.github.bulixengine.host.MouseButton;

import java.util.Locale;
import net.minecraft.client.gui.screens.Screen;

/**
 * Minecraft（GLFW）のキーとボタンを、ビューの入力の名前（DOM の {@code key}・{@code code}。UI Events KeyboardEvent）へコピーする
 * （エンジンの計画書 §2.5 の M6f-7C。埋め込むホストはキーを DOM の名前で渡す）。修飾のビットは GLFW と {@code KeyMods} で同じ値。
 */
public final class GlfwKeys {
    private GlfwKeys() {}

    /** GLFW のキー {@code key}（{@code scancode} は印字キーの名前を引くため）の押下・解放。 */
    public static HostInput.Key key(int key, int scancode, int mods, boolean down, boolean repeat) {
        return HostInput.key(down, domKey(key, scancode, mods), domCode(key), mods & 0xF, repeat);
    }

    /** Minecraft が今押していると知っている修飾キー（{@link KeyMods} のビット。Minecraft のスレッドで読む。ゲームの外では 0）。 */
    public static int heldModifiers() {
        return (safe(Screen::hasControlDown) ? KeyMods.CONTROL : 0) | (safe(Screen::hasShiftDown) ? KeyMods.SHIFT : 0)
                | (safe(Screen::hasAltDown) ? KeyMods.ALT : 0);
    }

    private static boolean safe(java.util.function.BooleanSupplier read) {
        try {
            return read.getAsBoolean();
        } catch (Throwable headless) {
            return false;
        }
    }

    /** GLFW のボタンの番号（0 左・1 右・2 中）。ほかは null。 */
    public static MouseButton button(int glfwButton) {
        return switch (glfwButton) {
            case 0 -> MouseButton.LEFT;
            case 1 -> MouseButton.RIGHT;
            case 2 -> MouseButton.MIDDLE;
            default -> null;
        };
    }

    /** キーの DOM の {@code key}（印字キーは配列の文字。Shift で大文字。分からなければ {@code Unidentified}）。 */
    static String domKey(int key, int scancode, int mods) {
        String named = switch (key) {
            case 257, 335 -> "Enter";
            case 256 -> "Escape";
            case 259 -> "Backspace";
            case 258 -> "Tab";
            case 32 -> " ";
            case 265 -> "ArrowUp"; case 264 -> "ArrowDown"; case 263 -> "ArrowLeft"; case 262 -> "ArrowRight";
            case 266 -> "PageUp"; case 267 -> "PageDown"; case 268 -> "Home"; case 269 -> "End";
            case 261 -> "Delete"; case 260 -> "Insert";
            case 340, 344 -> "Shift"; case 341, 345 -> "Control"; case 342, 346 -> "Alt"; case 343, 347 -> "Meta";
            case 280 -> "CapsLock"; case 348 -> "ContextMenu";
            default -> null;
        };
        if (named != null) return named;
        if (key >= 290 && key <= 314) return "F" + (key - 289);
        String printable = printableName(key, scancode);
        if (printable == null || printable.isEmpty()) return "Unidentified";
        return (mods & 1) != 0 ? printable.toUpperCase(Locale.ROOT) : printable;
    }

    private static String printableName(int key, int scancode) {
        try {
            return org.lwjgl.glfw.GLFW.glfwGetKeyName(key, scancode);
        } catch (Throwable headless) { // GLFW が無い（試験・ゲームの外）: 英字と数字だけを名前にする
            if (key >= 'A' && key <= 'Z') return String.valueOf((char) Character.toLowerCase(key));
            if (key >= '0' && key <= '9') return String.valueOf((char) key);
            return null;
        }
    }

    /** キーの DOM の {@code code}（配列に依らない物理の位置の名前。知らないキーは {@code Unidentified}）。 */
    static String domCode(int key) {
        if (key >= 'A' && key <= 'Z') return "Key" + (char) key;
        if (key >= '0' && key <= '9') return "Digit" + (char) key;
        if (key >= 290 && key <= 314) return "F" + (key - 289);
        if (key >= 320 && key <= 329) return "Numpad" + (key - 320);
        return switch (key) {
            case 257 -> "Enter"; case 335 -> "NumpadEnter"; case 256 -> "Escape"; case 259 -> "Backspace";
            case 258 -> "Tab"; case 32 -> "Space";
            case 265 -> "ArrowUp"; case 264 -> "ArrowDown"; case 263 -> "ArrowLeft"; case 262 -> "ArrowRight";
            case 266 -> "PageUp"; case 267 -> "PageDown"; case 268 -> "Home"; case 269 -> "End";
            case 261 -> "Delete"; case 260 -> "Insert";
            case 39 -> "Quote"; case 44 -> "Comma"; case 45 -> "Minus"; case 46 -> "Period"; case 47 -> "Slash";
            case 59 -> "Semicolon"; case 61 -> "Equal"; case 91 -> "BracketLeft"; case 92 -> "Backslash";
            case 93 -> "BracketRight"; case 96 -> "Backquote"; case 280 -> "CapsLock";
            case 330 -> "NumpadDecimal"; case 331 -> "NumpadDivide"; case 332 -> "NumpadMultiply";
            case 333 -> "NumpadSubtract"; case 334 -> "NumpadAdd";
            case 340 -> "ShiftLeft"; case 341 -> "ControlLeft"; case 342 -> "AltLeft"; case 343 -> "MetaLeft";
            case 344 -> "ShiftRight"; case 345 -> "ControlRight"; case 346 -> "AltRight"; case 347 -> "MetaRight"; case 348 -> "ContextMenu";
            default -> "Unidentified";
        };
    }
}
