package com.nishiyu.enderframelib.client.renderer;

/**
 * Minecraft が描くのに使っている仕組み。ページは OpenGL でだけ描ける（EF7-3）。1.21.1 と 26.1.2 は、いつも OpenGL。プレイヤーが Vulkan を選べる版の
 * 実装は、{@code src/mc} の同じ場所にある。
 */
public final class HostGraphics {
    private HostGraphics() {}

    /** ページを描けるか。描けなければ、ページは動かすだけにし、描く所に理由を出す（{@link SurfaceRenderer}）。 */
    public static boolean openGl() { return true; }
}
