package com.nishiyu.enderframelib.mc.client;

import net.minecraft.client.input.KeyEvent;

/** キーとボタンの番号を、共通のソースが使う GLFW の番号にする（26.2 までは Minecraft も GLFW なので、そのまま）。 */
public final class McKeys {
    private McKeys() {}

    public static int key(KeyEvent event) { return event.key(); }

    public static int scancode(KeyEvent event) { return event.scancode(); }

    public static int modifiers(int modifiers) { return modifiers; }

    public static int button(int button) { return button; }

    /** 共通のソースの番号から、Minecraft へ渡すキーの知らせを作る。 */
    public static KeyEvent event(int key, int scancode, int modifiers) { return new KeyEvent(key, scancode, modifiers); }

    /** {@link #button} の逆。 */
    public static int minecraftButton(int button) { return button; }
}
