package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * HUD・追跡表示の雛形へデータをコピーする（{@code {{key}}}・{@code {{@変数}}}・{@code data-show}・JSON の {@code data-list}。M6f-7D でエンジンの
 * 内部の {@code Bindings.applyHudTemplateData} から MOD へ移し、公開の DOM で書いた。JSON の解析もエンジンの差し込み口から MOD へ戻した）。
 *
 * @param i18n      翻訳（キーと引数）
 * @param jsonLists {@code data-list} の JSON を行の並びへ解く（解けなければ null）
 */
public record HudTemplate(BiFunction<String, Object[], String> i18n, Function<String, List<Map<String, String>>> jsonLists) {

    /** 雛形のコピー {@code node}（文書に入れる前）へ {@code data} と変数 {@code env} をコピーする。 */
    public void apply(Element node, Map<String, String> data, Map<String, String> env) {
        if (node.hasAttribute("data-i18n")) node.setTextContent(i18n.apply(node.getAttribute("data-i18n").trim(), new Object[0]));
        I18nAttributes.applyTo(node, i18n);
        String list = node.getAttribute("data-list");
        replaceAttributes(node, data, env);
        if (node.hasAttribute("data-show")) {
            String show = node.getAttribute("data-show").trim();
            Boolean cond = TemplateText.evaluateCondition(show, data);
            boolean hide = cond != null ? !cond
                    : show.isEmpty() || "false".equalsIgnoreCase(show) || "0".equals(show) || show.contains("{{");
            if (hide) node.getStyle().setProperty("display", "none");
            node.removeAttribute("data-show");
        }
        if (list != null) {
            node.removeAttribute("data-list");
            String json = TemplateText.resolve(list, data, env, i18n);
            List<Node> rows = TemplateText.templateRows(node);
            node.replaceChildren();
            List<Map<String, String>> items = json.isEmpty() || json.contains("{{") ? null : jsonLists.apply(json);
            if (items == null) return;
            for (Map<String, String> item : items) {
                Map<String, String> scope = new HashMap<>(data);
                scope.putAll(item);
                for (Node row : rows) {
                    Node copy = row.cloneNode(true);
                    if (copy instanceof Element el) apply(el, scope, env);
                    else TemplateText.apply(copy, t -> TemplateText.resolve(t, scope, env, i18n));
                    node.appendChild(copy);
                }
            }
            return;
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element el) apply(el, data, env);
            else TemplateText.apply(child, t -> TemplateText.resolve(t, data, env, i18n));
        }
    }

    private void replaceAttributes(Element el, Map<String, String> data, Map<String, String> env) {
        for (String name : el.getAttributeNames()) {
            if ("data-list".equals(name)) continue;
            String v = el.getAttribute(name);
            if (v != null && v.contains("{{")) {
                String r = TemplateText.resolve(v, data, env, i18n);
                if (!r.equals(v)) el.setAttribute(name, r);
            }
        }
    }
}
