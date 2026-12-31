package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;

/** Minecraft が描くのに使っている仕組み（1.21.1 の同じ名前の型の、26.2 からの実装）。プレイヤーは、ビデオ設定で Vulkan を選べる。 */
public final class HostGraphics {
    private HostGraphics() {}

    public static boolean openGl() { return "OpenGL".equals(RenderSystem.getDevice().getDeviceInfo().backendName()); }
}
