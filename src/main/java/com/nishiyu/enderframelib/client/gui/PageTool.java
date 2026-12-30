package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.SessionContext;
import java.util.ServiceLoader;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jetbrains.annotations.Nullable;

/**
 * 画面の頁に重ねる道具の口（EF13-7）。道具は別の MOD（DevTools）にあり、本体はそれを知らずに、{@code META-INF/services} で見つける。入って
 * いなければ、{@link #open} が null を返すだけ。
 */
public interface PageTool {
    /** 画面 1 つの分の道具を作る。 */
    OnScreen onScreen();

    /** 画面 1 つの分。Minecraft のスレッドで呼ぶ。 */
    interface OnScreen {
        /** キーを、頁より先に受ける。使ったら true（頁には届かない）。 */
        boolean keyPressed(int keyCode, int scanCode, int modifiers);

        /** 頁を描いた上に描く（座標は頁の CSS px。{@code webX}・{@code webY} はマウス、{@code width}・{@code height} は頁の大きさ）。 */
        void draw(GuiGraphics graphics, Font font, SessionContext session, int webX, int webY, int width, int height);
    }

    /** 新しい画面の道具（道具の MOD が無ければ null）。 */
    static @Nullable OnScreen open() { return Installed.TOOL == null ? null : Installed.TOOL.onScreen(); }

    /** 初めて画面を開いたときに、1 度だけ探す。 */
    final class Installed {
        private static final @Nullable PageTool TOOL = ServiceLoader.load(PageTool.class, PageTool.class.getClassLoader()).findFirst().orElse(null);

        private Installed() {}
    }
}
