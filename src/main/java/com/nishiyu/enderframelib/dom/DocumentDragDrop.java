package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.DataTransfer;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.DragEvent;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.Node;
import org.jetbrains.annotations.Nullable;

/**
 * MOD の画面のドラッグ＆ドロップ（M6f-7D）。以前は MOD が {@code pointerdown} で {@code draggable="true"} の要素を拾って自前のドラッグを始め、
 * 像を Minecraft の描画で描き、離した点の下の要素を引いていた（{@code WebDragDropController}）。今はエンジンのドラッグ＆ドロップ（HTML §6.11。
 * 閾値・{@code dragstart}・ドラッグの像・{@code drop}・{@code dragend}）をそのまま使い、MOD はその列の上で次だけを行う。
 *
 * <ul>
 *   <li>{@code dragstart}: id を持つ要素のドラッグに、その id を {@link #FORMAT} の形式で載せる（ページが既に載せていれば上書きしない）。</li>
 *   <li>{@code dragover}: この文書から始まったドラッグが、id を持つ別の要素（最も近い祖先）の上にあれば受ける（取り消して {@code move}）。</li>
 *   <li>{@code drop}: 運んだ要素の id・落とした要素の id・落とした要素の {@code ondrop} の動作名を {@link DropSink#dropped} へ渡す。</li>
 * </ul>
 *
 * <p>ページのリスナーが先に走り、{@code dragover}・{@code drop} をページが取り消していれば MOD は受けない（泡立ちの段で文書が受ける）。</p>
 */
public final class DocumentDragDrop {

    /** 運ぶ要素の id の形式。 */
    public static final String FORMAT = "application/x-enderframe-element";

    private final DropSink sink;
    /** この文書から始まって続いているドラッグの要素の id（無ければ空。{@code dragover} では保管が保護されて読めないので覚える）。 */
    private String dragging = "";

    private DocumentDragDrop(DropSink sink) {
        this.sink = sink;
    }

    /** 文書 {@code doc} にリスナーを付ける。 */
    public static void attach(Document doc, DropSink sink) {
        DocumentDragDrop dnd = new DocumentDragDrop(sink);
        doc.addEventListener("dragstart", dnd::dragStart, false);
        doc.addEventListener("dragover", dnd::dragOver, false);
        doc.addEventListener("drop", dnd::drop, false);
        doc.addEventListener("dragend", e -> dnd.dragging = "", false);
    }

    private void dragStart(Event e) {
        dragging = "";
        if (e.isDefaultPrevented() || !(e instanceof DragEvent d) || !(e.getTarget() instanceof Element el) || el.getId().isEmpty()) return;
        DataTransfer dt = d.getDataTransfer();
        if (dt == null) return;
        if (!dt.getTypes().contains(FORMAT)) dt.setData(FORMAT, el.getId());
        dragging = el.getId();
    }

    private void dragOver(Event e) {
        if (dragging.isEmpty() || e.isDefaultPrevented() || !(e instanceof DragEvent d)) return;
        Element target = idHolder(e.getTarget());
        if (target == null || target.getId().equals(dragging)) return;
        e.preventDefault();
        if (d.getDataTransfer() != null) d.getDataTransfer().setDropEffect("move");
    }

    private void drop(Event e) {
        String dragged = dragging;
        if (dragged.isEmpty() || e.isDefaultPrevented()) return;
        Element target = idHolder(e.getTarget());
        if (target == null || target.getId().equals(dragged)) return;
        e.preventDefault();
        String action = target.getAttribute("ondrop");
        sink.dropped(dragged, target.getId(), action != null ? action : "");
    }

    /** {@code t} から根へ、id を持つ最も近い要素。 */
    private static @Nullable Element idHolder(Object t) {
        for (Node n = t instanceof Node node ? node : null; n != null; n = n.getParentNode()) {
            if (n instanceof Element el && !el.getId().isEmpty()) return el;
        }
        return null;
    }
}
