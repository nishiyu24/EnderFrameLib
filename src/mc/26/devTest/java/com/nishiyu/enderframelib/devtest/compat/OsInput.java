package com.nishiyu.enderframelib.devtest.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Arrays;

/** 1.21.1 の {@code OsInput}（{@code src/devTest}）の、26 の形。番号は、その版の {@link InputConstants} のもの（26.3 は SDL）。 */
final class OsInput {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 押下に Shift を付けて渡せるか。 */
    static final boolean SHIFT = true;
    /** 押しているボタン（無ければ null）。 */
    private static @Nullable MouseButtonInfo held;

    private OsInput() {}

    /** 窓が前に無くても、世界を操作しているときと同じにする（押し続けて掘れる）。 */
    static void grab() { InputCheck.field(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, true); }

    static void mouse(int button, boolean down) { mouse(button, down, false); }

    static void mouse(int button, boolean down, boolean shift) {
        var info = new MouseButtonInfo(button, shift ? InputConstants.MOD_SHIFT : 0);
        held = down ? info : null;
        call(MC.mouseHandler, "onButton", window(), info, down ? InputConstants.PRESS : InputConstants.RELEASE);
    }

    /** 開いている画面の上のカーソルを、GUI の座標へ動かす。 */
    static void move(double x, double y) {
        var w = MC.getWindow();
        double atX = x * w.getScreenWidth() / w.getGuiScaledWidth(), atY = y * w.getScreenHeight() / w.getGuiScaledHeight();
        double dx = x - MC.mouseHandler.xpos() * w.getGuiScaledWidth() / w.getScreenWidth(), dy = y - MC.mouseHandler.ypos() * w.getGuiScaledHeight() / w.getScreenHeight();
        call(MC.mouseHandler, "onMove", window(), atX, atY);
        Screen screen = MC.screen;
        if (MC.isWindowActive() || screen == null) return;
        screen.mouseMoved(x, y); // 窓が前に無いと、Minecraft は画面へ知らせない
        if (held != null) screen.mouseDragged(new MouseButtonEvent(x, y, held), dx, dy);
    }

    static void wheel(double notches) { call(MC.mouseHandler, "onScroll", window(), 0.0, notches); }

    /** キーの動き（{@code action} は {@link InputConstants#PRESS}・{@code RELEASE}・{@code REPEAT}）。 */
    static void key(int key, int action) { call(MC.keyboardHandler, "keyPress", window(), action, new KeyEvent(key, 0, 0)); }

    static void typed(char c) { call(MC.keyboardHandler, "charTyped", window(), new CharacterEvent(c)); }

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
