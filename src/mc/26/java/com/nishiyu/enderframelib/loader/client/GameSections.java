package com.nishiyu.enderframelib.loader.client;

import net.minecraft.util.profiling.Profiler;

/**
 * この MOD の処理を、Minecraft の計測（F3 の円の図、DevTools の「時間」）に名前つきで出す（EF13-16）。誰も計っていなければ、何もしない。Minecraft の
 * スレッドだけ。
 */
public final class GameSections {
    private GameSections() {}

    public static void push(String name) { Profiler.get().push(name); }

    public static void pop() { Profiler.get().pop(); }
}
