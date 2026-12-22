package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code data-list} の仮想リスト（見える行だけを雛形から作り、上下を空きの箱で埋める。M6f-7D でエンジンの内部の {@code Bindings} から MOD へ
 * 移し、公開の DOM の変異で書いた）。
 */
public final class VirtualList {
    private VirtualList() {}

    public static final int DEFAULT_CONTAINER_WIDTH = 400;
    public static final int DEFAULT_VISIBLE_ROWS = 15;

    /** {@code target} の中身（{@code template} 以外）を {@code rows} の見える分で作り直す。 */
    public static void render(Element target, HTMLTemplateElement template, List<Map<String, String>> rows, int itemW, int itemH) {
        Document doc = target.getOwnerDocument();
        List<Node> kept = new ArrayList<>();
        NodeList children = target.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) if (children.item(i) instanceof HTMLTemplateElement t) kept.add(t);

        int scrollY = (int) floatAttr(target, "data-scroll-y", 0);
        int containerW = (int) floatAttr(target, "data-container-width", DEFAULT_CONTAINER_WIDTH);
        int perRow = Math.max(1, containerW / Math.max(1, itemW));
        int totalRows = (int) Math.ceil((double) rows.size() / perRow);
        int visibleRows = (int) floatAttr(target, "data-visible-rows", DEFAULT_VISIBLE_ROWS);
        int startRow = Math.max(0, scrollY / Math.max(1, itemH));
        int endRow = Math.min(totalRows, startRow + visibleRows);

        kept.add(spacer(doc, startRow * itemH));
        NodeList rowTemplate = template.getContent().getChildNodes();
        for (int i = startRow * perRow, end = Math.min(rows.size(), endRow * perRow); i < end; i++) {
            Map<String, String> data = rows.get(i);
            for (int j = 0; j < rowTemplate.getLength(); j++) {
                Node row = rowTemplate.item(j).cloneNode(true);
                TemplateText.apply(row, text -> TemplateText.resolve(text, data, null, TemplateText.NO_I18N));
                kept.add(row);
            }
        }
        kept.add(spacer(doc, Math.max(0, totalRows - endRow) * itemH));
        target.replaceChildren(kept.toArray(new Node[0]));

        String scrollH = String.valueOf(totalRows * itemH);
        if (!scrollH.equals(target.getAttribute("data-scroll-h"))) target.setAttribute("data-scroll-h", scrollH);
    }

    private static Element spacer(Document doc, int height) {
        Element div = doc.createElement("div");
        div.setAttribute("style", "width: 100%; height: " + height + "px; flex-shrink: 0;");
        return div;
    }

    private static float floatAttr(Element el, String name, float fallback) {
        try {
            String v = el.getAttribute(name);
            return v != null ? Float.parseFloat(v.trim()) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
