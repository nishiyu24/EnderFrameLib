package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.client.ScreenSupport.Comeback;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * 画面がセッションを使っている間の記録（{@link SessionContext#screenHold}。Minecraft のスレッド）。画面が表示から外れただけではセッションを
 * 閉じない: JEI のレシピのように、別の画面へ差し替えて後で戻すものがある。いつ閉じるかは {@link HiddenScreens} が決める（EF2-1）。
 */
public final class ScreenHold {
    /** 隠れている画面と、閉じるときの仕事。 */
    private record Hidden(Screen screen, Supplier<Comeback> comeback, Runnable close) {}

    /** 表示から外れている間だけある。 */
    private @Nullable Hidden hidden;
    /** 戻る先でなくなったのを初めて見た時刻（まだなら NaN）。 */
    private double leftAt = Double.NaN;

    /** 画面の一部に置いたページの、いる画面（画面まるごとのページなら null。画面が {@link #hide} を呼ぶ）。 */
    private @Nullable Hidden part;

    private volatile @Nullable IntConsumer zoom;

    /** この画面のページを、プレイヤーが拡大・縮小できる（EF14-4。画面の一部に置いたページは、できない）。 */
    public void onZoom(IntConsumer zoom) { this.zoom = zoom; }

    /** 拡大・縮小を受ける側（{@link ZoomGestures}。できないページなら null）。 */
    @Nullable IntConsumer zoom() { return zoom; }

    /**
     * 画面の一部に置いたページ（EF8-7）: 画面は開閉をページに知らせないので、{@link HiddenScreens} が知らせる。ページを作っても画面が開かないことがあるので、
     * 開くまでは隠れているとみなす。
     */
    public void follow(Screen screen, Supplier<Comeback> comeback, Runnable close) {
        hidden = part = new Hidden(screen, comeback, close);
        leftAt = Double.NaN;
    }

    /** {@code screen} が表示から外れる（{@link HiddenScreens}）。 */
    void closing(Screen screen) {
        if (part != null && part.screen == screen) hide(screen, part.comeback, part.close);
    }

    /** 画面が表示から外れた。戻らないと分かっていれば、ここで閉じる。 */
    public void hide(Screen screen, Supplier<Comeback> comeback, Runnable close) {
        hidden = new Hidden(screen, comeback, close);
        leftAt = Double.NaN;
        if (comeback.get() == Comeback.NEVER) close();
    }

    /** 画面を閉じた（もう待たない）。 */
    public void release() {
        hidden = null;
    }

    /** 隠れている画面が戻ったか、戻らないかを確かめる（{@link HiddenScreens} が tick ごとに呼ぶ）。 */
    void check(HiddenScreens screens, @Nullable Screen current, double now) {
        if (hidden == null) return;
        if (hidden.screen == current) {
            release();
            return;
        }
        switch (hidden.comeback.get()) {
            case EXPECTED -> leftAt = Double.NaN;
            case NEVER -> close();
            case UNKNOWN -> {
                if (screens.leadsBackTo(hidden.screen)) leftAt = Double.NaN;
                else if (Double.isNaN(leftAt)) leftAt = now;
                else if (now - leftAt >= HiddenScreens.GRACE_MS) close();
            }
        }
    }

    private void close() {
        Runnable close = hidden.close;
        release();
        close.run();
    }
}
