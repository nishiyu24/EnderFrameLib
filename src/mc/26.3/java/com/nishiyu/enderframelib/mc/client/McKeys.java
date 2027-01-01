package com.nishiyu.enderframelib.mc.client;

import net.minecraft.client.input.KeyEvent;

/**
 * キーとボタンの番号を、共通のソースが使う GLFW の番号にする。26.3 の Minecraft は SDL を使い、キーは SDL の場所の番号（scancode）、ボタンは
 * 1 から（中が 2・右が 3）、修飾キーは左右別の印で来る。
 */
public final class McKeys {
    /** SDL の場所の番号と GLFW のキーの番号の組（Minecraft の {@code InputConstants} の、同じ名前の {@code KEY_…} の 26.3 と 26.2 の値。101（application。Windows のメニューキー）と 118（menu）は、どちらも GLFW の 348）。 */
    private static final int[] PAIRS = {
            4, 65, 5, 66, 6, 67, 7, 68, 8, 69, 9, 70, 10, 71, 11, 72, 12, 73, 13, 74, 14, 75, 15, 76, 16, 77, 17, 78, 18, 79, 19, 80, 20, 81, 21, 82,
            22, 83, 23, 84, 24, 85, 25, 86, 26, 87, 27, 88, 28, 89, 29, 90, 30, 49, 31, 50, 32, 51, 33, 52, 34, 53, 35, 54, 36, 55, 37, 56, 38, 57,
            39, 48, 40, 257, 41, 256, 42, 259, 43, 258, 44, 32, 45, 45, 46, 61, 47, 91, 48, 93, 49, 92, 51, 59, 52, 39, 53, 96, 54, 44, 55, 46,
            56, 47, 57, 280, 58, 290, 59, 291, 60, 292, 61, 293, 62, 294, 63, 295, 64, 296, 65, 297, 66, 298, 67, 299, 68, 300, 69, 301, 70, 283,
            71, 281, 72, 284, 73, 260, 74, 268, 75, 266, 76, 261, 77, 269, 78, 267, 79, 262, 80, 263, 81, 264, 82, 265, 83, 282, 85, 332, 87, 334,
            88, 335, 89, 321, 90, 322, 91, 323, 92, 324, 93, 325, 94, 326, 95, 327, 96, 328, 97, 329, 98, 320, 118, 348, 101, 348, 103, 336, 104, 302, 105, 303, 106, 304,
            107, 305, 108, 306, 109, 307, 110, 308, 111, 309, 112, 310, 113, 311, 114, 312, 115, 313, 220, 330, 224, 341, 225, 340, 226, 342,
            228, 345, 229, 344, 230, 346
    };
    private static final int UNKNOWN = -1;
    private static final int[] TO_GLFW = new int[512], FROM_GLFW = new int[512];

    static {
        java.util.Arrays.fill(TO_GLFW, UNKNOWN);
        java.util.Arrays.fill(FROM_GLFW, UNKNOWN);
        for (int i = 0; i < PAIRS.length; i += 2) {
            TO_GLFW[PAIRS[i]] = PAIRS[i + 1];
            FROM_GLFW[PAIRS[i + 1]] = PAIRS[i];
        }
    }

    private McKeys() {}

    public static int key(KeyEvent event) {
        int key = event.key();
        return key >= 0 && key < TO_GLFW.length ? TO_GLFW[key] : UNKNOWN;
    }

    public static int scancode(KeyEvent event) { return event.key(); }

    /** 今の配列でそのキーが打つ文字（文字を打たないキーは null）。 */
    public static String printable(int scancode) {
        int typed = org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyFromScancode(scancode, (short) 0, false);
        return typed > ' ' && typed != 0x7F && Character.isValidCodePoint(typed) ? Character.toString(typed) : null;
    }

    public static int modifiers(int modifiers) {
        return ((modifiers & 0x0003) != 0 ? 1 : 0) | ((modifiers & 0x00C0) != 0 ? 2 : 0) | ((modifiers & 0x0300) != 0 ? 4 : 0) | ((modifiers & 0x0C00) != 0 ? 8 : 0)
                | ((modifiers & 0x2000) != 0 ? 16 : 0) | ((modifiers & 0x1000) != 0 ? 32 : 0);
    }

    public static int button(int button) {
        return switch (button) {
            case 1 -> 0;
            case 2 -> 2;
            case 3 -> 1;
            default -> button - 1;
        };
    }

    /** 共通のソースの番号から、Minecraft へ渡すキーの知らせを作る（表に無いキーは、{@link #scancode} の値がそのまま SDL の番号）。 */
    public static KeyEvent event(int key, int scancode, int modifiers) {
        int sdl = key >= 0 && key < FROM_GLFW.length && FROM_GLFW[key] != UNKNOWN ? FROM_GLFW[key] : scancode;
        int mods = ((modifiers & 1) != 0 ? 0x0001 : 0) | ((modifiers & 2) != 0 ? 0x0040 : 0) | ((modifiers & 4) != 0 ? 0x0100 : 0) | ((modifiers & 8) != 0 ? 0x0400 : 0)
                | ((modifiers & 16) != 0 ? 0x2000 : 0) | ((modifiers & 32) != 0 ? 0x1000 : 0);
        return new KeyEvent(sdl, org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyFromScancode(sdl, (short) 0, true), mods);
    }

    /** {@link #button} の逆。 */
    public static int minecraftButton(int button) {
        return switch (button) {
            case 0 -> 1;
            case 1 -> 3;
            case 2 -> 2;
            default -> button + 1;
        };
    }
}
