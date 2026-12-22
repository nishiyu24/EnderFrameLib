package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.AddEventListenerOptions;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import io.github.bulixengine.web.KeyboardEvent;
import io.github.bulixengine.web.MouseEvent;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.WheelEvent;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * MOD の文書の動作名と転送（M6f-7D。以前はエンジンの内部の {@code HostedInput} と {@code InlineActionSink} の転送が担った）。文書の公開の
 * リスナーだけで、次の 3 つを {@link Sink} へ渡す。
 *
 * <ul>
 *   <li><b>インラインの動作名</b>: {@code on<type>="動作名"} の属性（スクリプトではない。MOD の HTML の決まり）を持つ要素で起きたイベント。
 *       的から根へ（泡立ち）の順に、属性を持つ要素ごとに 1 回。</li>
 *   <li><b>転送の宣言</b>: {@link ForwardDeclarations}（{@code data-forward} とサーバー所有の値の部品の暗黙の宣言）。</li>
 *   <li><b>押した音</b>: 押した要素（{@code data-sound} を持つか、押すと動く最も近い要素）。</li>
 * </ul>
 *
 * <p>泡立つイベントは文書の泡立ちの段で受けるので、的と祖先のリスナーの後に動き、{@code preventDefault} されたら渡さない（以前のエンジンの
 * 経路と同じく、クライアントのリスナーが先に走る）。泡立たないイベント（{@code focus}・{@code error} ほか）は文書の捕捉の段で受け、的の属性
 * だけを見る（取り消せないイベントなので順は問わない）。</p>
 */
public final class DocumentActions {

    /** 文書の外へ出す受け皿（論理の側で呼ぶ）。 */
    public interface Sink {
        /**
         * インラインの動作名を持つ要素がイベントを受けた。
         *
         * @param holder    動作名を持つ要素
         * @param eventName {@code on} を付けたイベントの名前（{@code onclick} ほか）
         * @param payload   既定の送る値（{@link #defaultPayload}）
         * @param button    マウスのボタン（DOM の番号。マウスのイベントでなければ 0）
         */
        void inlineAction(Element holder, String eventName, String action, String payload, int button);

        /** 転送の宣言に合うイベントが起きた（{@code holder} は宣言を持つ要素）。 */
        void forward(Element holder, String eventName, String action, String payload);

        /** 要素を押した（効果音）。 */
        default void pressed(Element element) {}
    }

    /** 泡立つので文書の泡立ちの段で受けるイベント。 */
    static final List<String> BUBBLING = List.of(
            "click", "dblclick", "auxclick", "contextmenu", "mousedown", "mouseup", "mouseover", "mouseout",
            "pointerdown", "pointerup", "input", "change", "wheel", "keydown", "keyup", "submit", "reset",
            "focusin", "focusout");

    /** 泡立たないので文書の捕捉の段で受けるイベント。 */
    static final List<String> NON_BUBBLING = List.of(
            "focus", "blur", "load", "error", "scroll", "mouseenter", "mouseleave", "pointerenter", "pointerleave");

    private final Sink sink;
    private final Supplier<Ownership> documentOwnership;

    private DocumentActions(Sink sink, Supplier<Ownership> documentOwnership) {
        this.sink = sink;
        this.documentOwnership = documentOwnership;
    }

    /**
     * 文書 {@code doc} にリスナーを付ける。{@code documentOwnership} は属性で所有者を宣言していない部分木の所有者（セッションの既定。
     * イベントのたびに読む）。
     */
    public static void attach(Document doc, Sink sink, Supplier<Ownership> documentOwnership) {
        DocumentActions actions = new DocumentActions(sink, documentOwnership);
        for (String type : BUBBLING) doc.addEventListener(type, actions::bubbled, false);
        for (String type : NON_BUBBLING) doc.addEventListener(type, actions::atTarget, true);
        doc.addEventListener("mousedown", actions::pressed, true);
    }

    private void bubbled(Event e) {
        if (!e.isBubbles() || e.isDefaultPrevented()) return;
        for (Node n = e.getTarget() instanceof Node t ? t : null; n != null; n = n.getParentNode()) {
            if (n instanceof Element el) deliver(el, e);
        }
    }

    /**
     * 泡立たないイベント: 文書の捕捉の段で、的に 1 度だけのリスナーを足す。的のリスナーは登録の順に呼ばれるので、頁が先に付けたリスナーの後に
     * 動作名を渡せる（以前のエンジンの経路と同じ順。取り消されていれば渡さない）。
     */
    private void atTarget(Event e) {
        if (e.isBubbles() || !(e.getTarget() instanceof Element el)) return; // 泡立つ同名のイベントは泡立ちの段で受ける
        el.addEventListener(e.getType(), after -> {
            if (after == e && !after.isDefaultPrevented()) deliver(el, after);
        }, new AddEventListenerOptions(false, false, true, null));
    }

    private void deliver(Element el, Event e) {
        String type = e.getType().toLowerCase(Locale.ROOT);
        String eventName = "on" + type;
        String action = el.getAttribute(eventName);
        if (action != null && !action.isEmpty()) {
            sink.inlineAction(el, eventName, action, defaultPayload(el, e), e instanceof MouseEvent m ? m.getButton() : 0);
        }
        if (el.getAttribute(ForwardDeclarations.ATTRIBUTE) == null && !ForwardDeclarations.isValueControl(el)) return;
        for (ForwardDeclarations d : ForwardDeclarations.declaredOn(el, type, Ownership.of(el, documentOwnership.get()))) {
            sink.forward(el, eventName, d.action(), payload(el, e, d.payload()));
        }
    }

    private void pressed(Event e) {
        for (Node n = e.getTarget() instanceof Node t ? t : null; n != null; n = n.getParentNode()) {
            if (n instanceof Element el && (el.getAttribute("data-sound") != null || isPressable(el))) {
                sink.pressed(el);
                return;
            }
        }
    }

    private static boolean isPressable(Element el) {
        String tag = el.getLocalName();
        return "button".equals(tag) || "select".equals(tag) || el.getAttribute("onclick") != null
                || el instanceof HTMLInputElement in && ("checkbox".equals(in.getType()) || "radio".equals(in.getType()));
    }

    /**
     * イベントの既定の送る値: ホイールは増分 {@code dx,dy}、クリックの類は {@code 的の id|x,y}、ほかのマウスは {@code x,y}
     * （{@code mouseleave} は空）、キーは {@code key}、{@code input}・{@code change} は的の値。ほかは空。
     */
    public static String defaultPayload(Element holder, Event e) {
        Element target = e.getTarget() instanceof Element t ? t : holder;
        String type = e.getType().toLowerCase(Locale.ROOT);
        if (e instanceof WheelEvent wheel) return point(wheel.getDeltaX(), wheel.getDeltaY());
        if (e instanceof MouseEvent mouse) {
            return switch (type) {
                case "mouseleave", "pointerleave" -> "";
                case "click", "dblclick", "auxclick", "contextmenu" -> target.getId() + "|" + point(mouse.getClientX(), mouse.getClientY());
                default -> point(mouse.getClientX(), mouse.getClientY());
            };
        }
        if (e instanceof KeyboardEvent keyboard) return keyboard.getKey();
        if (type.equals("input") || type.equals("change")) return controlValue(target);
        return "";
    }

    private static String payload(Element holder, Event e, ForwardDeclarations.Payload payload) {
        Element target = e.getTarget() instanceof Element t ? t : holder;
        return switch (payload) {
            case DEFAULT -> defaultPayload(holder, e);
            case VALUE -> controlValue(target);
            case KEY -> e instanceof KeyboardEvent keyboard ? keyboard.getKey() : "";
            case POINT -> e instanceof WheelEvent w ? point(w.getDeltaX(), w.getDeltaY())
                    : e instanceof MouseEvent m ? point(m.getClientX(), m.getClientY()) : "";
            case TARGET -> target.getId();
            case NONE -> "";
        };
    }

    /** 部品の値（チェックボックスとラジオは {@code checked} の真偽）。 */
    public static String controlValue(Element el) {
        if (el instanceof HTMLInputElement in) {
            String type = in.getType();
            return "checkbox".equals(type) || "radio".equals(type) ? Boolean.toString(in.isChecked()) : in.getValue();
        }
        if (el instanceof HTMLTextAreaElement ta) return ta.getValue();
        if (el instanceof HTMLSelectElement sel) return sel.getValue();
        String v = el.getAttribute("value");
        return v != null ? v : "";
    }

    private static String point(double x, double y) {
        return String.format(Locale.US, "%.1f,%.1f", x, y);
    }
}
