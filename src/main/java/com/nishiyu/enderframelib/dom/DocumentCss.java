package com.nishiyu.enderframelib.dom;

import com.nishiyu.enderframelib.resource.McResourceText;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * 文書の作者の CSS を文書順に集める（{@code <style>} の本文と {@code <link rel="stylesheet">} の先の本文。公開の DOM。M6f-7E で
 * エンジンの内部の文書が持つ作者の CSS から移した）。HUD の追跡表示の板とサーバーのセッションの送出が読む。
 */
public final class DocumentCss {

    private DocumentCss() {}

    /** {@code doc} の {@code <style>}・{@code <link rel="stylesheet">} の CSS（{@code <link>} の先は {@code files} で引く。無ければ null）。 */
    public static String authorCss(Document doc, UnaryOperator<String> files) {
        StringBuilder css = new StringBuilder();
        NodeList sheets = doc.querySelectorAll("style, link[rel~=stylesheet][href]");
        for (int i = 0, n = sheets.getLength(); i < n; i++) {
            if (!(sheets.item(i) instanceof Element el)) continue;
            String text = "style".equals(el.getLocalName()) ? el.getTextContent() : files.apply(el.getAttribute("href"));
            if (text != null && !text.isEmpty()) css.append(text).append('\n');
        }
        return css.toString();
    }

    /** {@code doc} の {@code <link rel="stylesheet">} の先の名前。 */
    public static List<String> links(Document doc) {
        return linkElements(doc).stream().map(el -> el.getAttribute("href")).toList();
    }

    /** ファイル {@code at}（無ければ null）のページの {@link #links} の先の CSS だけ（サーバーが送る前に引く。{@code <style>} は木と一緒に運ぶ）。 */
    public static String linkedCss(@Nullable String at, List<String> links) {
        StringBuilder css = new StringBuilder();
        for (String link : links) {
            String text = McResourceText.find(at, link).text();
            if (!text.isEmpty()) css.append(text).append('\n');
        }
        return css.toString();
    }

    /**
     * ページはそのままで、{@code names} の CSS を読み直させる。{@code <link>} の先でないもの（{@code @import} の先）が混ざっていれば、何もせずに偽。
     */
    public static boolean readAgain(Document doc, Set<String> names) {
        if (!links(doc).containsAll(names)) return false;
        for (Element link : linkElements(doc)) {
            String href = link.getAttribute("href");
            if (names.contains(href)) link.setAttribute("href", href); // 同じ値でも、書けばエンジンが CSS を集め直す
        }
        return true;
    }

    private static List<Element> linkElements(Document doc) {
        List<Element> out = new ArrayList<>();
        NodeList links = doc.querySelectorAll("link[rel~=stylesheet][href]");
        for (int i = 0, n = links.getLength(); i < n; i++) if (links.item(i) instanceof Element el) out.add(el);
        return out;
    }
}
