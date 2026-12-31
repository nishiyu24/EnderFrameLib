package com.nishiyu.enderframelib.loader.client;

import net.minecraft.client.Minecraft;

/**
 * この MOD の処理を、Minecraft の計測（F3 の円の図、DevTools の「時間」）に名前つきで出す（EF13-16）。誰も計っていなければ、何もしない。Minecraft の
 * スレッドだけ。
 */
public final class GameSections {
    private GameSections() {}

    public static void push(String name) { if (Minecraft.getInstance() != null) Minecraft.getInstance().getProfiler().push(name); }

    public static void pop() { if (Minecraft.getInstance() != null) Minecraft.getInstance().getProfiler().pop(); }
}
