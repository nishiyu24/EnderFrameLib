package com.nishiyu.enderframelib.devtools.window;

import com.mojang.blaze3d.platform.Window;
import org.jetbrains.annotations.Nullable;

/** 右の側を貸せる窓。Minecraft の {@link Window} が、Mixin でこれになる。Minecraft のスレッドだけ。 */
public interface SharedWindow {
    static SharedWindow of(Window window) { return (SharedWindow) (Object) window; }

    /** 今、右の側を使っている物（無ければ null。窓の全体がゲームの物）。 */
    @Nullable WindowSide enderframelib$side();

    /** 替えた後は、窓の大きさが変わったときと同じに、ゲームを組み直すこと。1 フレームを描いている途中では替えない。 */
    void enderframelib$side(@Nullable WindowSide side);

    /** 窓の全体の幅（画素）。 */
    int enderframelib$pixels();

    /** 窓の全体の幅（OS の単位）。 */
    int enderframelib$units();

    /** ゲームの絵を窓へコピーし終えた。 */
    static void presented(Window window) {
        SharedWindow shared = of(window);
        WindowSide side = shared.enderframelib$side();
        if (side != null) side.paint(window.getWidth(), shared.enderframelib$pixels(), window.getHeight());
    }
}
