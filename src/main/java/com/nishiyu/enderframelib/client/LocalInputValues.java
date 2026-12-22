package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * サーバー所有の文書で、利用者が打ったがまだサーバーが返していない入力の値（id → 値。論理の側だけで触る。M6f-7E でエンジンの内部の
 * {@code UiInput} の覚えから MOD へ移し、公開の DOM で書いた）。
 *
 * <p>エンジンの入力欄の値は {@code value} の属性そのもの（打った値に別の印を持たない）なので、サーバーの木や変異が属性を書くと打った文字が
 * 消える。打った値を {@code input} のイベントで覚え、サーバーの木を写した後と毎フレームに戻す。サーバーが同じ欄の {@code value} を書いたら
 * サーバーの値が正（覚えを替える）。文書を結び直したら捨てる。</p>
 */
final class LocalInputValues {

    private final Map<String, String> values = new LinkedHashMap<>();

    /** 文書 {@code doc} を結ぶ（前の覚えを捨て、打った値を覚え始める）。 */
    void attach(@Nullable Document doc) {
        values.clear();
        if (doc == null) return;
        doc.addEventListener("input", e -> {
            if (e.getTarget() instanceof Element el && !el.getId().isEmpty()) {
                String v = value(el);
                if (v != null) values.put(el.getId(), v);
            }
        }, true);
    }

    /** サーバーが id {@code elementId} の欄の値を書いた（覚えていればサーバーの値にする）。 */
    void serverValue(String elementId, @Nullable String value) {
        if (elementId != null && values.containsKey(elementId)) values.put(elementId, value != null ? value : "");
    }

    /** 覚えた値を文書 {@code doc} の欄へ戻す（違うものだけ）。 */
    void reapply(Document doc) {
        for (Map.Entry<String, String> e : values.entrySet()) {
            Element el = doc.getElementById(e.getKey());
            if (el != null && !Objects.equals(value(el), e.getValue())) setValue(el, e.getValue());
        }
    }

    private static @Nullable String value(Element el) {
        if (el instanceof HTMLInputElement i) return i.getValue();
        if (el instanceof HTMLTextAreaElement t) return t.getValue();
        if (el instanceof HTMLSelectElement s) return s.getValue();
        return null;
    }

    private static void setValue(Element el, String v) {
        if (el instanceof HTMLInputElement i) i.setValue(v);
        else if (el instanceof HTMLTextAreaElement t) t.setValue(v);
        else if (el instanceof HTMLSelectElement s) s.setValue(v);
    }
}
