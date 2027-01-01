package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.EventInit;
import io.github.bulixengine.web.EventTarget;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import org.jetbrains.annotations.Nullable;

/**
 * 文字を打った欄を離れたときに、ブラウザと同じ {@code change} を送る（EF5-9）。エンジンは、文字の欄の {@code change} を Enter でしか送らない。ほかの
 * 部品（チェックボックス・つまみ・{@code <select>}）は、エンジンが {@code input} のすぐ後に送るので、ここでは送らない。エンジンが離れたときにも
 * 送るようになれば、ここで送る物は無くなる（届いた {@code change} を見ている）。
 */
public final class FieldChange {
    private final Document doc;
    /** 打っている欄と、その値の元（入ったとき・最後に {@code change} が届いたときの値）。 */
    private @Nullable EventTarget field;
    private @Nullable String before;
    private boolean typed;
    private boolean telling;

    private FieldChange(Document doc) { this.doc = doc; }

    /** 論理の側で、文書を結んだときに 1 度だけ。 */
    public static FieldChange attach(Document doc) {
        FieldChange fields = new FieldChange(doc);
        doc.addEventListener("focusin", e -> fields.enter(e.getTarget()), true);
        doc.addEventListener("input", fields::input, true);
        doc.addEventListener("change", e -> { if (e.getTarget() == fields.field) fields.enter(fields.field); }, true);
        doc.addEventListener("focusout", e -> fields.leave(e.getTarget()), true);
        return fields;
    }

    /** ここから {@code change} を送っている最中か。値は打つたびの {@code input} で届いているので、画面の受け皿へは 2 度渡さない。 */
    public boolean telling() { return telling; }

    private static @Nullable String value(@Nullable EventTarget target) {
        return target instanceof HTMLInputElement in ? in.getValue() : target instanceof HTMLTextAreaElement area ? area.getValue() : null;
    }

    private void enter(@Nullable EventTarget target) {
        before = value(target);
        field = before == null ? null : target;
        typed = false;
    }

    private void input(Event e) { if (e.isTrusted() && e.getTarget() == field) typed = true; }

    private void leave(@Nullable EventTarget target) {
        if (target != field || field == null) return;
        boolean changed = typed && !value(field).equals(before);
        field = null;
        if (!changed) return;
        telling = true;
        try {
            target.dispatchEvent(doc.getDefaultView().newEvent("change", new EventInit().setBubbles(true)));
        } finally {
            telling = false;
        }
    }
}
