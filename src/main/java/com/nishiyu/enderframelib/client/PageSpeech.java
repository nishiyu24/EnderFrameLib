package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.SpokenElement;
import io.github.bulixengine.host.ElementHandle;
import org.jetbrains.annotations.Nullable;

/**
 * ページのうち、読み上げるもの（EF5-6。{@link SessionFrame#speech}。ナレーターを使う人の画面でだけ作る）。
 *
 * @param title   ページの題（{@code <title>}。無ければ空）
 * @param element フォーカスのある要素（無ければ null）。同じ文の要素が並んでいても、移ったことが分かる
 * @param words   その要素の文（無ければ null）
 */
public record PageSpeech(String title, @Nullable ElementHandle element, @Nullable SpokenElement words) {}
