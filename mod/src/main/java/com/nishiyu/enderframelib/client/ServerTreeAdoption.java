package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.Ownership;
import io.github.bulixengine.web.CharacterData;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * サーバーから届いた木を、生きている文書へ公開の DOM で写す（M6f-7E。以前は内部の木の子を丸ごと入れ替え、スクロール・フォーカス・ホバーを
 * id で控えて戻し、スタイルシートと全体を組み直していた）。
 *
 * <p>子を id（無ければ位置と種類）で突き合わせ、合った節は残して属性・文字・子だけを直す。残った要素はスクロール位置・フォーカス・ホバー・
 * 補間の状態・キャンバスの画素をそのまま持ち、変わったところだけが変更台帳に載る。合わない節は届いた節を入れ、余った節は外す。クライアント
 * 所有の島（{@code data-owner="client"} と id を持つ要素）は届いた木に同じ id の要素があればその場所へ移して中身を触らない（無ければ外す。
 * 以前の置き換えと同じ）。サーバーの CSS は {@code <head>} の先頭の {@code <style data-server-css>} に入れる。</p>
 */
final class ServerTreeAdoption {

    /** サーバーの CSS を入れる {@code <style>} の印の属性。 */
    static final String SERVER_CSS = "data-server-css";

    private ServerTreeAdoption() {}

    /** 文書 {@code live} の子を、同じ文書で組んだだけの節の並び {@code fresh}（{@code <html>} ほか）に合わせる。 */
    static void adopt(Document live, List<Node> fresh, String serverCss) {
        for (Node n : fresh) {
            if (n instanceof Element html && "html".equals(html.getLocalName())) putServerCss(live, html, serverCss);
        }
        morphChildren(live, fresh, islands(live));
    }

    /** 文書 {@code doc} のクライアント所有の島（id → 要素）。 */
    private static Map<String, Element> islands(Document doc) {
        Map<String, Element> out = new HashMap<>();
        NodeList found = doc.querySelectorAll("[" + Ownership.ATTRIBUTE + "][id]");
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (found.item(i) instanceof Element el && Ownership.parse(el.getAttribute(Ownership.ATTRIBUTE)) == Ownership.CLIENT) {
                out.putIfAbsent(el.getId(), el);
            }
        }
        return out;
    }

    /** 届いた節 {@code f} に代わる生きている島（同じ id。無ければ null）。使った島は表から外す。 */
    private static Element island(Node f, Map<String, Element> islands) {
        return islands.isEmpty() || !(f instanceof Element fe) || fe.getId().isEmpty() ? null : islands.remove(fe.getId());
    }

    /**
     * 新しく入れる部分木 {@code f} の中の、生きている島と同じ id の要素を島そのものに差し替える（島は中身ごと移る）。島が位置 {@code cursor}
     * の節なら次の節を返す（入れる位置がずれないように）。
     */
    private static Node moveIslandsInto(Node f, Map<String, Element> islands, Node cursor) {
        if (islands.isEmpty() || !(f instanceof Element fe)) return cursor;
        List<Element> found = new ArrayList<>();
        NodeList withId = fe.querySelectorAll("[id]");
        for (int i = 0, n = withId.getLength(); i < n; i++) {
            if (withId.item(i) instanceof Element el && islands.containsKey(el.getId())) found.add(el);
        }
        for (Element placeholder : found) {
            Element live = islands.remove(placeholder.getId());
            if (live == null || placeholder.getParentNode() == null) continue;
            if (live == cursor) cursor = cursor.getNextSibling();
            placeholder.replaceWith(live);
        }
        return cursor;
    }

    /** 届いた {@code <html>} の {@code <head>} の先頭にサーバーの CSS を置く（{@code <head>} が無ければ作る）。 */
    private static void putServerCss(Document doc, Element html, String css) {
        Element head = null;
        for (Element c = html.getFirstElementChild(); c != null; c = c.getNextElementSibling()) {
            if ("head".equals(c.getLocalName())) {
                head = c;
                break;
            }
        }
        if (head == null) {
            head = doc.createElement("head");
            html.prepend(head);
        }
        if (css == null || css.isEmpty()) return;
        Element style = doc.createElement("style");
        style.setAttribute(SERVER_CSS, "");
        style.setTextContent(css);
        head.prepend(style);
    }

    private static void morphChildren(Node live, List<Node> fresh, Map<String, Element> islands) {
        Node cursor = live.getFirstChild();
        for (Node f : fresh) {
            Element island = island(f, islands);
            if (island != null) { // クライアント所有の島: 届いた位置へ移すだけ（中身は触らない）
                if (island == cursor) cursor = cursor.getNextSibling();
                else live.insertBefore(island, cursor);
                continue;
            }
            Node match = match(live, cursor, f);
            if (match == null) {
                cursor = moveIslandsInto(f, islands, cursor);
                live.insertBefore(f, cursor);
                continue;
            }
            if (match == cursor) cursor = cursor.getNextSibling();
            else live.insertBefore(match, cursor);
            patch(match, f, islands);
        }
        while (cursor != null) {
            Node next = cursor.getNextSibling();
            live.removeChild(cursor);
            cursor = next;
        }
    }

    /** {@code f} に合う {@code parent} の子: 同じ id と局所名の要素、無ければ位置 {@code cursor} の同じ種類の節。 */
    private static Node match(Node parent, Node cursor, Node f) {
        if (f instanceof Element fe) {
            String id = fe.getId();
            if (!id.isEmpty()) {
                for (Node c = cursor; c != null; c = c.getNextSibling()) {
                    if (c instanceof Element ce && id.equals(ce.getId()) && ce.getLocalName().equals(fe.getLocalName())) return c;
                }
                return null;
            }
            return cursor instanceof Element ce && ce.getId().isEmpty() && ce.getLocalName().equals(fe.getLocalName()) ? cursor : null;
        }
        if (f instanceof Text) return cursor instanceof Text ? cursor : null;
        return null;
    }

    private static void patch(Node live, Node fresh, Map<String, Element> islands) {
        if (live instanceof CharacterData lc && fresh instanceof CharacterData fc) {
            if (!Objects.equals(lc.getData(), fc.getData())) lc.setData(fc.getData());
            return;
        }
        if (!(live instanceof Element le) || !(fresh instanceof Element fe)) return;
        if (Ownership.parse(le.getAttribute(Ownership.ATTRIBUTE)) == Ownership.CLIENT && !le.getId().isEmpty()) return; // クライアント所有の島
        Set<String> keep = new HashSet<>(fe.getAttributeNames());
        for (String name : le.getAttributeNames()) {
            if (!keep.contains(name)) le.removeAttribute(name);
        }
        for (String name : fe.getAttributeNames()) {
            String value = fe.getAttribute(name);
            if (!Objects.equals(le.getAttribute(name), value)) le.setAttribute(name, value);
        }
        Node liveHost = le instanceof HTMLTemplateElement t ? t.getContent() : le;
        Node freshHost = fe instanceof HTMLTemplateElement t ? t.getContent() : fe;
        morphChildren(liveHost, children(freshHost), islands);
    }

    private static List<Node> children(Node parent) {
        List<Node> out = new ArrayList<>();
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) out.add(c);
        return out;
    }
}
