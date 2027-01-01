package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.SpokenElement;
import com.nishiyu.enderframelib.dom.control.ControlHint;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * ページのうち、読み上げるもの（EF5-6。{@link SessionFrame#speech}。ナレーターを使う人の画面でだけ作る）。
 *
 * @param title   ページの題（{@code <title>}。無ければ空）
 * @param element フォーカスのある要素（無ければ null）。同じ文の要素が並んでいても、移ったことが分かる
 * @param words   その要素の文（無ければ null）
 * @param hints   その要素の、部品としての使い方（EF15-1）
 */
public record PageSpeech(String title, @Nullable ElementHandle element, @Nullable SpokenElement words, List<ControlHint> hints) {
    static PageSpeech of(Document page, @Nullable Element focused, @Nullable ElementHandle handle, SessionInput input) {
        String title = page.getTitle() != null ? page.getTitle().strip() : "";
        return focused != null ? new PageSpeech(title, handle, SpokenElement.of(focused), input.hints(focused)) : new PageSpeech(title, null, null, List.of());
    }
}
