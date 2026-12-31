package com.nishiyu.enderframelib.devtools.page;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * 要素の、ページの HTML に書いてある姿（EF13-9）。一覧の行の中の要素なら、行の雛形。
 *
 * @param place      書いてある所（{@code pages:shop.html:12}。Java が作った HTML なら {@code HTML:12}）
 * @param from       開始タグの初め（HTML の本文の中の場所）
 * @param to         開始タグの終わりの次
 * @param attributes 書いてある属性（書いた順。値は、{@code {{…}}} も書いてあるまま）
 * @param text       中身が文字だけなら、その文字（{@code <br>} のように中身を書けない要素と、中に要素のある要素は null）
 * @param html       要素の全体の、書いてあるままの HTML
 * @param repeated   一覧の行の雛形の中か（直すと、全ての行が替わる）
 */
public record WrittenElement(String place, int from, int to, Map<String, String> attributes, @Nullable String text, String html, boolean repeated) {}
