package com.nishiyu.enderframelib.devtools.game;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.TextInputManager;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.PreeditEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Minecraft が窓から受け取る口へ、押下・動き・ホイール・キー・文字を渡す（クライアントのスレッドで呼ぶ）。番号は、その版の {@link InputConstants} のもの
 * （26.3 は SDL）。
 */
public final class OsInput {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 押下に Shift を付けて渡せるか。 */
    public static final boolean SHIFT = true;
    /** 変換の途中の文字を、Minecraft が受けるか。 */
    public static final boolean COMPOSES = true;
    /** 押しているボタン（無ければ null）。 */
    private static @Nullable MouseButtonInfo held;

    private OsInput() {}

    /** 窓が前に無くても、ワールドを操作しているときと同じにする（押し続けて掘れる）か。 */
    public static void grab(boolean on) { Inside.set(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, on); }

    public static void mouse(int button, boolean down) { mouse(button, down, false); }

    public static void mouse(int button, boolean down, boolean shift) {
        var info = new MouseButtonInfo(button, shift ? InputConstants.MOD_SHIFT : 0);
        held = down ? info : null;
        call(MC.mouseHandler, "onButton", window(), info, down ? InputConstants.PRESS : InputConstants.RELEASE);
    }

    /** 開いている画面の上のカーソルを、GUI の座標へ動かす。 */
    public static void move(double x, double y) {
        var w = MC.getWindow();
        double atX = x * w.getScreenWidth() / w.getGuiScaledWidth(), atY = y * w.getScreenHeight() / w.getGuiScaledHeight();
        double dx = x - MC.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth(), dy = y - MC.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight();
        call(MC.mouseHandler, "onMove", window(), atX, atY);
        Screen screen = MC.screen;
        if (MC.isWindowActive() || screen == null) return;
        screen.mouseMoved(x, y); // 窓が前に無いと、Minecraft は画面へ知らせない
        if (held != null) screen.mouseDragged(new MouseButtonEvent(x, y, held), dx, dy);
    }

    public static void wheel(double notches) { call(MC.mouseHandler, "onScroll", window(), 0.0, notches); }

    /** キーの動き（{@code action} は {@link InputConstants#PRESS}・{@code RELEASE}・{@code REPEAT}）。 */
    public static void key(int key, int action) { key(key, action, 0); }

    /** @param mods 一緒に押している修飾キー（Shift 1・Ctrl 2・Alt 4） */
    public static void key(int key, int action, int mods) {
        int held = ((mods & 1) != 0 ? InputConstants.MOD_SHIFT : 0) | ((mods & 2) != 0 ? InputConstants.MOD_CONTROL : 0) | ((mods & 4) != 0 ? InputConstants.MOD_ALT : 0);
        call(MC.keyboardHandler, "keyPress", window(), action, new KeyEvent(key, 0, held));
    }

    public static void typed(int codePoint) { call(MC.keyboardHandler, "charTyped", window(), new CharacterEvent(codePoint)); }

    /** 変換の途中の文字（null なら、変換が終わった）。 */
    public static void compose(@Nullable String text) {
        KeyboardHandler.submitPreeditEvent(MC.screen, text == null ? null : new PreeditEvent(text, text.length(), List.of(text), 0));
    }

    /** Minecraft が、キーボードの文字を画面へ届けるか（26.1.2・26.2 では、日本語の入力を許すか）。 */
    public static boolean takesText() {
        try {
            var on = TextInputManager.class.getDeclaredField("textInputEnabled");
            on.setAccessible(true);
            return on.getBoolean(MC.textInputManager());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long window() { return MC.getWindow().handle(); }

    /** Minecraft のメソッドを、名前で呼ぶ（26.3 の onMove が続けて受ける、動いた量は 0）。 */
    private static void call(Object target, String name, Object... args) {
        Method method = Arrays.stream(target.getClass().getDeclaredMethods()).filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
        Object[] all = Arrays.copyOf(args, method.getParameterCount());
        Arrays.fill(all, args.length, all.length, 0.0);
        try {
            method.setAccessible(true);
            method.invoke(target, all);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
