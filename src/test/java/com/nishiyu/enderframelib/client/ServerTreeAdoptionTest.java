package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.*;

import com.nishiyu.enderframelib.dom.ImageTitles;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import org.junit.jupiter.api.Test;

/**
 * サーバーの木を生きている文書へ写す（{@link ServerTreeAdoption}。M6f-7E）: 同じ id の要素は作り直さずに属性・文字・子を直し、クライアント
 * 所有の島は中身に触らず届いた位置へ移し、サーバーの CSS は {@code <head>} の先頭の印つきの {@code <style>} に入る。
 */
class ServerTreeAdoptionTest {

    private static Document live(String html) {
        return ServerTrees.parse(html);
    }

    private static void adopt(Document live, String serverHtml, String css) {
        ServerTreeAdoption.adopt(live, HtmlNodeSerializer.deserializeChildren(
                HtmlNodeSerializer.serialize(ServerTrees.parse(serverHtml)), live), css);
    }

    @Test
    void elementsWithTheSameIdAreKeptAndPatched() {
        Document doc = live("<html><body><div id=a class=old title=t><p id=p>x</p></div></body></html>");
        Element a = doc.getElementById("a");
        Element p = doc.getElementById("p");

        adopt(doc, "<html><body><div id=a class=new data-k=v><p id=p>y</p><i id=i></i></div></body></html>", "");

        assertSame(a, doc.getElementById("a"));
        assertSame(p, doc.getElementById("p"));
        assertEquals("new", a.getClassName());
        assertNull(a.getAttribute("title"), "届いた木に無い属性は外す");
        assertEquals("v", a.getAttribute("data-k"));
        assertEquals("y", p.getTextContent());
        assertNotNull(doc.getElementById("i"));
        assertSame(a, doc.getElementById("i").getParentElement());
    }

    /** 開き直すとサーバーの木がもう一度届く。木に無い属性は外れるので、MOD が付けた品物の名前も付け直す（7H-7D の D-1）。 */
    @Test
    void itemNamesComeBackAfterTheServerTreeIsAdoptedAgain() {
        String html = "<html><body><p title=t><img src='item:minecraft:diamond'></p><img title='' src='item:minecraft:diamond'></body></html>";
        try (View v = BulixEngine.html(html).size(200, 100).manualTime().build()) {
            v.frame(0, true);
            Document doc = v.window().getDocument();
            ImageTitles.attach(doc, src -> "item:minecraft:diamond".equals(src) ? "Diamond" : null);
            Element img = doc.querySelector("p img");
            assertEquals("Diamond", img.getAttribute("title"));

            adopt(doc, html, "");
            v.frame(16, true); // MutationObserver の知らせはフレームの初めのマイクロタスクで届く

            assertSame(img, doc.querySelector("p img"));
            assertEquals("Diamond", img.getAttribute("title"));
            assertEquals("", doc.querySelector("body > img").getAttribute("title"), "作者の空の title は残す");
        }
    }

    @Test
    void leftoverNodesAreRemovedAndOrderFollowsTheServer() {
        Document doc = live("<html><body><b id=x></b><b id=y></b><b id=z></b></body></html>");
        Element z = doc.getElementById("z");
        adopt(doc, "<html><body><b id=z></b><b id=x></b></body></html>", "");
        assertNull(doc.getElementById("y"));
        assertSame(z, doc.getBody().getFirstElementChild(), "並べ替えも同じ要素を動かす");
        assertEquals("x", doc.getBody().getLastElementChild().getId());
    }

    @Test
    void clientIslandsKeepTheirContentAndMoveWhereTheServerPutsThem() {
        Document doc = live("<html><body><p id=t>old</p><div id=slot data-owner=client><span id=note>draft</span></div></body></html>");
        Element slot = doc.getElementById("slot");
        doc.getElementById("note").setTextContent("mine");

        adopt(doc, "<html><body><p id=t>new</p><section id=w><div id=slot data-owner=client><span id=note>server</span></div></section></body></html>", "");

        assertSame(slot, doc.getElementById("slot"));
        assertEquals("w", slot.getParentElement().getId(), "島はサーバーが置いた位置へ移る");
        assertEquals("mine", doc.getElementById("note").getTextContent(), "島の中身は触らない");
        assertEquals("new", doc.getElementById("t").getTextContent());
    }

    @Test
    void anIslandMissingFromTheServerTreeIsRemoved() {
        Document doc = live("<html><body><div id=slot data-owner=client>x</div></body></html>");
        adopt(doc, "<html><body><p id=t>t</p></body></html>", "");
        assertNull(doc.getElementById("slot"));
    }

    @Test
    void serverCssGoesFirstInTheHeadAndIsReplacedOnTheNextSync() {
        Document doc = live("<html><head><style id=own>p{}</style></head><body></body></html>");
        adopt(doc, "<html><head><style id=own>p{}</style></head><body></body></html>", "body{color:red}");
        Element first = doc.getHead().getFirstElementChild();
        assertTrue(first.hasAttribute(ServerTreeAdoption.SERVER_CSS));
        assertEquals("body{color:red}", first.getTextContent());

        adopt(doc, "<html><head><style id=own>p{}</style></head><body></body></html>", "body{color:blue}");
        assertEquals(1, doc.querySelectorAll("style[" + ServerTreeAdoption.SERVER_CSS + "]").getLength());
        assertEquals("body{color:blue}", doc.getHead().getFirstElementChild().getTextContent());

        adopt(doc, "<html><head><style id=own>p{}</style></head><body></body></html>", "");
        assertEquals(0, doc.querySelectorAll("style[" + ServerTreeAdoption.SERVER_CSS + "]").getLength(), "空の CSS は入れない");
    }

    @Test
    void templateContentIsPatchedInPlace() {
        Document doc = live("<html><body><template id=t><b id=b>1</b></template></body></html>");
        HTMLTemplateElement t = (HTMLTemplateElement) doc.getElementById("t");
        Element b = t.getContent().getFirstElementChild();
        adopt(doc, "<html><body><template id=t><b id=b>2</b></template></body></html>", "");
        assertSame(t, doc.getElementById("t"));
        assertSame(b, t.getContent().getFirstElementChild());
        assertEquals("2", b.getTextContent());
        assertNull(doc.getElementById("b"), "中身は文書の木に入らない");
    }
}
