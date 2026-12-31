package com.nishiyu.enderframelib.devtools.game;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Minecraft が窓から受け取る口へ、押下・動き・ホイール・キー・文字を渡す（クライアントのスレッドで呼ぶ）。番号は {@link InputConstants} のもの。
 */
public final class OsInput {
    /** 押下とキーに Shift などを付けて、Minecraft の画面へ渡せるか（1.21.1 の画面は、本物のキーの状態を見る。ページには渡る）。 */
    public static final boolean SHIFT = false;
    /** 変換の途中の文字を、Minecraft が受けるか（1.21.1 では、OS の窓に出る）。 */
    public static final boolean COMPOSES = false;

    private OsInput() {}

    /** 窓が前に無くても、ワールドを操作しているときと同じにする（押し続けて掘れる）か。 */
    public static void grab(boolean on) { Inside.set(MouseHandler.class, "mouseGrabbed", mc().mouseHandler, on); }

    public static void mouse(int button, boolean down) { mouse(button, down, false); }

    public static void mouse(int button, boolean down, boolean shift) {
        Inside.call(MouseHandler.class, mc().mouseHandler, "onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, window(), button, down ? 1 : 0, shift ? GLFW.GLFW_MOD_SHIFT : 0);
    }

    /** 開いている画面の上のカーソルを、GUI の座標へ動かす。 */
    public static void move(double x, double y) {
        mc().setWindowActive(true); // 窓が前に無いと、押したまま動かしたことを画面へ知らせない
        var w = mc().getWindow();
        Inside.call(MouseHandler.class, mc().mouseHandler, "onMove", new Class<?>[] {long.class, double.class, double.class}, window(),
                x * w.getScreenWidth() / w.getGuiScaledWidth(), y * w.getScreenHeight() / w.getGuiScaledHeight());
    }

    public static void wheel(double notches) {
        Inside.call(MouseHandler.class, mc().mouseHandler, "onScroll", new Class<?>[] {long.class, double.class, double.class}, window(), 0.0, notches);
    }

    /** キーの動き（{@code action} は {@link InputConstants#PRESS}・{@code RELEASE}・{@code REPEAT}）。 */
    public static void key(int key, int action) { key(key, action, 0); }

    /** @param mods 一緒に押している修飾キー（Shift 1・Ctrl 2・Alt 4） */
    public static void key(int key, int action, int mods) { mc().keyboardHandler.keyPress(window(), key, GLFW.glfwGetKeyScancode(key), action, mods); }

    public static void typed(int codePoint) { Inside.call(KeyboardHandler.class, mc().keyboardHandler, "charTyped", new Class<?>[] {long.class, int.class, int.class}, window(), codePoint, 0); }

    /** 変換の途中の文字（null なら、変換が終わった）。 */
    public static void compose(@Nullable String text) { throw new UnsupportedOperationException(); }

    /** Minecraft が、キーボードの文字を画面へ届けるか。 */
    public static boolean takesText() { return true; }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static long window() { return mc().getWindow().getWindow(); }
}
