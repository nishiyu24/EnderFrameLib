package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.host.ElementHandle;

/**
 * レイヤーの図の 1 枚（EF13-9）: 要素 1 つの、見えている所と、手前へ出す分。
 *
 * @param name    {@code button#buy.b}
 * @param x       ページの見えている所の左上から（CSS px）。はみ出して切られた分は入らない
 * @param depth   下に重なっている枚数（一番下が 0）
 * @param zIndex  書いてある {@code z-index}（{@code auto} なら空）
 * @param context 重ね合わせの文脈を作るか（中の要素は、外の要素の間に入れない）
 * @param back    背景の色（CSS の書き方。透明なら空）
 * @param text    中身が文字だけなら、その初め（でなければ空）
 * @param color   文字の色
 * @param font    文字の書体（CSS の {@code font} の書き方）
 */
public record PageLayer(ElementHandle at, String name, double x, double y, double width, double height, int depth, String zIndex, boolean context, String back, String text, String color, String font) {}
