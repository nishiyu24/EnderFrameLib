package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.function.Consumer;

/** ほかの MOD のレンダラーのまね: 開いている画面に重ねて、自分の物を描く（JEI の一覧もこの口で描く）。 */
public final class ScreenDraw {
    /** アイテムの枠のある画面で、画面の背景のすぐ上に、窓の座標で描く口があるか。 */
    public static final boolean BEHIND = true;

    private ScreenDraw() {}

    /** 毎フレーム、画面の背景のすぐ上で {@code behind} を（{@link #BEHIND} のときだけ）、画面の上で {@code front} を呼ぶ。返した物を走らせると、やめる。 */
    public static Runnable listen(Consumer<GuiGraphicsExtractor> behind, Consumer<GuiGraphicsExtractor> front) {
        Consumer<ScreenEvent.Render.Background> before = e -> behind.accept(e.getGuiGraphics());
        Consumer<ScreenEvent.Render.Foreground> after = e -> front.accept(e.getGuiGraphics());
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Background.class, before);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Foreground.class, after);
        return () -> {
            NeoForge.EVENT_BUS.unregister(before);
            NeoForge.EVENT_BUS.unregister(after);
        };
    }
}
