package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtest.compat.Inside;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Minecraft が窓から受け取る口へ、押下・動き・ホイール・キー・文字を渡す（クライアントのスレッドで呼ぶ）。番号は {@link InputConstants} のもの。
 */
public final class OsInput {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 押下に Shift を付けて渡せるか（1.21.1 の画面は、本物のキーの状態を見る）。 */
    public static final boolean SHIFT = false;
    /** 変換の途中の文字を、Minecraft が受けるか（1.21.1 では、OS の窓に出る）。 */
    public static final boolean COMPOSES = false;

    private OsInput() {}

    /** 窓が前に無くても、世界を操作しているときと同じにする（押し続けて掘れる）。 */
    public static void grab() { Inside.set(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, true); }

    public static void mouse(int button, boolean down) { mouse(button, down, false); }

    public static void mouse(int button, boolean down, boolean shift) {
        Inside.call(MouseHandler.class, MC.mouseHandler, "onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, window(), button, down ? 1 : 0, 0);
    }

    /** 開いている画面の上のカーソルを、GUI の座標へ動かす。 */
    public static void move(double x, double y) {
        MC.setWindowActive(true); // 窓が前に無いと、押したまま動かしたことを画面へ知らせない
        Inside.call(MouseHandler.class, MC.mouseHandler, "onMove", new Class<?>[] {long.class, double.class, double.class}, window(),
                x * MC.getWindow().getScreenWidth() / MC.getWindow().getGuiScaledWidth(), y * MC.getWindow().getScreenHeight() / MC.getWindow().getGuiScaledHeight());
    }

    public static void wheel(double notches) {
        Inside.call(MouseHandler.class, MC.mouseHandler, "onScroll", new Class<?>[] {long.class, double.class, double.class}, window(), 0.0, notches);
    }

    /** キーの動き（{@code action} は {@link InputConstants#PRESS}・{@code RELEASE}・{@code REPEAT}）。 */
    public static void key(int key, int action) { MC.keyboardHandler.keyPress(window(), key, GLFW.glfwGetKeyScancode(key), action, 0); }

    public static void typed(char c) { Inside.call(KeyboardHandler.class, MC.keyboardHandler, "charTyped", new Class<?>[] {long.class, int.class, int.class}, window(), (int) c, 0); }

    /** 変換の途中の文字（null なら、変換が終わった）。 */
    public static void compose(@Nullable String text) { throw new UnsupportedOperationException(); }

    /** Minecraft が、キーボードの文字を画面へ届けるか。 */
    public static boolean takesText() { return true; }

    private static long window() { return MC.getWindow().getWindow(); }
}
