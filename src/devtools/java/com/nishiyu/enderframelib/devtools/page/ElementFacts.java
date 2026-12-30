package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.inspect.ElementReport;
import org.jetbrains.annotations.Nullable;

/**
 * 要素 1 つの全て。
 *
 * @param node   名前と属性（中の要素は入らない）
 * @param report 掛かった規則・勝った宣言・箱（箱の無い要素〈{@code display: none}〉なら null）
 * @param value  欄に今入っている値（欄でなければ null。パスワードの欄は、字の数だけの {@code •}）
 */
public record ElementFacts(PageNode node, @Nullable ElementReport report, @Nullable String value) {}
