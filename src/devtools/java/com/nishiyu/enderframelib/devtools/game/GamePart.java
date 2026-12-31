package com.nishiyu.enderframelib.devtools.game;

import java.util.List;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * ゲームの画面にある物 1 つ（EF13-16）: 画面、その部品、アイテムの枠、HUD の層。Minecraft のスレッドだけ。
 *
 * @param at     同じ物かを決める印（部品なら、その部品）
 * @param type   種類の名前
 * @param text   書いてある字か、名前（無ければ空）
 * @param spot   今の場所（場所を言わない物は null を返す）
 * @param inside 中の物
 */
public record GamePart(Object at, String type, String text, Supplier<@Nullable Spot> spot, List<GamePart> inside) {
    /** 場所（GUI の単位）。 */
    public record Spot(double x, double y, double width, double height) {
        public boolean holds(double atX, double atY) { return atX >= x && atY >= y && atX < x + width && atY < y + height; }
    }
}
