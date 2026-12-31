package com.nishiyu.enderframelib.dom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 生きた文書と、その本文を読んだ木の対（EF13-9）と、対を使って本文の違う所だけを当てること。 */
class WrittenNodesTest {
    private static final String HTML = "<h1 id=top>Hi</h1><ul data-for=\"r in rows\"><li id=row><b>{{r.n}}</b></li></ul><div id=box><p>1</p><p>2</p></div><section><p>s</p><i>i</i></section><span id=v>{{v}}</span>";

    private static Document read(String html) { return McHostElements.documentParser().parseFromString(html, "text/html"); }

    private static Element root(String html) { return read(html).getDocumentElement(); }

    /** 動いた後のページ: 一覧の行が 3 つ、値、スクリプトが足した要素。 */
    private static Document running() {
        Document live = read(HTML);
        Element list = (Element) live.querySelector("ul");
        Node row = list.getFirstChild();
        for (String key : new String[] {"a", "b", "c"}) {
            Element copy = (Element) row.cloneNode(true);
            copy.setId("row_k_" + key);
            ((Element) copy.getFirstChild()).setTextContent(key);
            list.appendChild(copy);
        }
        list.removeChild(row);
        ((Element) live.querySelector("section")).prepend(live.createElement("em"));
        live.getElementById("v").setTextContent("7");
        return live;
    }

    @Test
    @DisplayName("値・一覧の行・スクリプトが足した要素があっても、書いてある節と対になる。一覧の行は雛形と")
    void pairsAPageThatHasBeenRunning() {
        Document live = running(), text = read(HTML);
        WrittenNodes pairs = new WrittenNodes(live.getDocumentElement(), text.getDocumentElement());
        for (String each : new String[] {"#top", "#box", "#box p + p", "section p", "section i", "#v", "body"}) assertSame(text.querySelector(each), pairs.written(live.querySelector(each)), each);
        for (Node row : live.querySelectorAll("li")) assertSame(text.getElementById("row"), pairs.written(row));
        assertSame(live.querySelector("li"), pairs.live(text.getElementById("row")), "雛形を映しているのは、初めの行");
        assertEquals(true, pairs.isRepeated(live.querySelector("li b")));
        assertEquals(false, pairs.isRepeated(live.querySelector("ul")));
        assertNull(pairs.written(live.querySelector("em")));
    }

    @Test
    @DisplayName("同じような兄弟が足されていて、どれが書いてあるものか決まらなければ、対にしない")
    void leavesUnclearNodesAlone() {
        Document live = read(HTML), text = read(HTML);
        live.getElementById("box").prepend(live.createElement("p"));
        WrittenNodes pairs = new WrittenNodes(live.getDocumentElement(), text.getDocumentElement());
        assertSame(text.querySelector("#box p + p"), pairs.written(live.querySelector("#box p:last-child")), "中の字で決まる");
        assertNull(pairs.written(live.querySelector("#box p")));
        for (Node each : live.querySelectorAll("#box p")) ((Element) each).setTextContent("x");
        pairs = new WrittenNodes(live.getDocumentElement(), text.getDocumentElement());
        for (Node each : live.querySelectorAll("#box p")) assertNull(pairs.written(each));
        assertSame(text.getElementById("box"), pairs.written(live.getElementById("box")), "親は決まる");
    }

    @Test
    @DisplayName("本文の違う所だけが替わる。ほかの要素は同じもののまま、スクリプトが足した要素も残る")
    void rewritesOnlyWhatDiffers() {
        Document live = running();
        Node top = live.getElementById("top"), added = live.querySelector("em"), section = live.querySelector("section"), row = live.querySelector("li");
        String to = HTML.replace("<h1 id=top>Hi", "<h1 id=top class=big>Ho").replace("<i>i</i>", "<i>i</i><u>new</u>");
        PagePart.rewrite(live.getDocumentElement(), root(HTML), root(to));
        assertSame(top, live.getElementById("top"));
        assertEquals("<h1 id=\"top\" class=\"big\">Ho</h1>", live.getElementById("top").getOuterHTML());
        assertSame(section, live.querySelector("section"));
        assertEquals("<section><em></em><p>s</p><i>i</i><u>new</u></section>", ((Element) section).getOuterHTML());
        assertSame(added, ((Element) section).getFirstChild());
        assertSame(row, live.querySelector("li"));
        assertEquals("7", live.getElementById("v").getTextContent());

        PagePart.rewrite(live.getDocumentElement(), root(to), root(HTML));
        assertEquals("<section><em></em><p>s</p><i>i</i></section>", ((Element) section).getOuterHTML());
        assertEquals(running().getBody().getInnerHTML(), live.getBody().getInnerHTML(), "戻せば、元と同じ");
    }
}
