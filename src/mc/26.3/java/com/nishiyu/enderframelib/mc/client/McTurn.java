package com.nishiyu.enderframelib.mc.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.bulixengine.platform.gpu.HostTurn;
import net.minecraft.client.Minecraft;

/** エンジンが Minecraft の GL の文脈で描く番（26.3 の窓は GLFW ではないので、エンジンは自分の文脈を作れない）。 */
public final class McTurn {
    private McTurn() {}

    public static final HostTurn RENDER = work -> {
        if (RenderSystem.isOnRenderThread()) work.run();
        else Minecraft.getInstance().execute(work);
    };
}
