package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;

/** Minecraft だけが描ける中身（書体・アイテム・エンティティ・場面）をページへ描く所。26 ではまだ作っていない（EF7-3）。 */
final class McDrawing {
    private McDrawing() {}

    static boolean onRenderThread() { return Minecraft.getInstance() != null && RenderSystem.isOnRenderThread(); }

    static void pass(boolean world, double now) {}

    static void still(boolean still) {}

    static void hostContext() {}

    static void frameDone() {}

    static void clear() {}
}
