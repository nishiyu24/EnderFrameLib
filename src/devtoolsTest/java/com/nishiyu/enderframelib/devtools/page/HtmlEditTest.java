package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** HTML の本文の中の要素の場所と、そこだけの書き替え（EF13-9）。 */
class HtmlEditTest {
    private static final String HTML = """
            <div id=box class='a "b"'>
              <p id="p" title=x hidden>Hi &amp; <b id=b>bye</b></p>
              <br>
            </div>
            <ul></ul><i>1</i>
            """;

    private final HtmlText html = read(HTML);

    private static HtmlText read(String text) { return new HtmlText(text, McHostElements.documentParser()); }

    private static HtmlText.Place at(HtmlText in, String selector) {
        Element el = in.document.querySelector(selector);
        assertNotNull(el, selector);
        return in.of(el);
    }

    private HtmlText.Place at(String selector) { return at(html, selector); }

    /** 書いてある所の字（どこにも書いてなければ「-」）。 */
    private static List<String> places(String text, String... selectors) {
        HtmlText in = read(text);
        List<String> all = new ArrayList<>();
        for (String each : selectors) all.add(at(in, each) instanceof HtmlText.Place at ? text.substring(at.from(), at.to()) : "-");
        return all;
    }

    @Test
    @DisplayName("省いた終了タグ・解析器が足した要素・表・script の中の字があっても、要素の場所が分かる")
    void findsElementsInUntidyHtml() {
        assertEquals(List.of("<li>one", "<li class='x'>two <b>b</b> tail", "<p>a", "<p>b<br>c<input value=\"a>b\" disabled>", "<input value=\"a>b\" disabled>", "-"),
                places("<!-- <p> -->\n<ul>\n  <li>one\n  <li class='x'>two <b>b</b> tail\n</ul>\n<p>a<p>b<br>c<input value=\"a>b\" disabled>", "li", ".x", "p", "p + p", "input", "body"));
        assertEquals(List.of("<td>1", "<td>2", "-", "<script>if (a<b) '</p>'</script>", "<rect/>", "<option>1"),
                places("<table><tr><td>1<td>2</table><script>if (a<b) '</p>'</script><svg><g><rect/></g></svg><select><option>1<option selected>2</select>", "td", "td + td", "tbody", "script", "rect", "option"));
    }

    @Test
    @DisplayName("番号を足して読んでも、読んだ木には何も残らない")
    void leavesNoMarks() {
        assertEquals("<html><head></head><body><p a=\"1\">x</p><template><i>t</i></template></body></html>",
                read("<p a=1>x</p><template><i>t</i></template>").document.getDocumentElement().getOuterHTML());
    }

    @Test
    @DisplayName("属性: 書いてある引用符のまま、値だけが変わる")
    void changesOnlyTheValue() {
        assertEquals(HTML.replace("'a \"b\"'", "'it&#39;s & \"c\" &amp;lt'"), HtmlEdit.attribute(html, at("#box"), "class", "it's & \"c\" &lt").html());
        assertEquals(HTML.replace("title=x", "title=\"a b\""), HtmlEdit.attribute(html, at("#p"), "title", "a b").html());
        assertEquals(HTML.replace("hidden", "hidden=\"until-found\""), HtmlEdit.attribute(html, at("#p"), "hidden", "until-found").html());
        assertEquals(HTML.replace("<br>", "<br class=\"x\">"), HtmlEdit.attribute(html, at("br"), "class", "x").html());
        assertEquals(HTML.replace("<ul>", "<ul hidden>"), HtmlEdit.attribute(html, at("ul"), "hidden", "").html());
        assertEquals(HTML.replace(" title=x", ""), HtmlEdit.without(html, at("#p"), "title").html());
        assertNull(HtmlEdit.without(html, at("#p"), "class"));
    }

    @Test
    @DisplayName("打った属性を読む。タグを閉じる字や、名前の無いものは読まない")
    void readsTypedAttributes() {
        assertEquals(List.of("a", "b"), HtmlEdit.attributes("a=1 b").stream().map(HtmlText.Attribute::name).toList());
        assertEquals(List.of("data-x"), HtmlEdit.attributes("data-x='y z'").stream().map(HtmlText.Attribute::name).toList());
        for (String typed : List.of("", "x=\"1", "a>b", "=a", "a\"b=1", "/", "a=1><b")) assertNull(HtmlEdit.attributes(typed), typed);
    }

    @Test
    @DisplayName("字: 打ったとおりに見えるように書く。script と style の終わりになる字は書かない")
    void writesTextAsItIsTyped() {
        HtmlEdit.Edited edited = HtmlEdit.text(html, at("#b"), "1 < 2 &lt; 3");
        assertEquals("1 < 2 &lt; 3", read(edited.html()).document.getElementById("b").getTextContent());
        HtmlText code = read("<style>a {}</style>");
        assertEquals("<style>a > b {}</style>", HtmlEdit.text(code, at(code, "style"), "a > b {}").html());
        assertNull(HtmlEdit.text(code, at(code, "style"), "</STYLE><p>"));
    }

    @Test
    @DisplayName("足す・複製・消すは、書いてある並べ方に合わせる")
    void followsTheLayoutOfTheFile() {
        assertEquals(HTML.replace("  <br>\n", "  <br>\n  <hr>\n"), HtmlEdit.inside(html, at("#box"), "<hr>").html());
        assertEquals(HTML.replace("<ul></ul>", "<ul><li>x</li></ul>"), HtmlEdit.inside(html, at("ul"), "<li>x</li>").html());
        HtmlEdit.Edited twice = HtmlEdit.twice(html, at("#p"));
        assertEquals(HTML.replace("  <br>\n", "  <p title=x hidden>Hi &amp; <b>bye</b></p>\n  <br>\n"), twice.html(), "コピーには id が無い");
        assertEquals("<p title=x", twice.html().substring(twice.at(), twice.at() + 10), "次に選ぶのはコピー");
        assertEquals(HTML.replace("<i>1</i>", "<i>1</i><i>1</i>"), HtmlEdit.twice(html, at("i")).html());
        assertEquals(HTML.replace("  <p id=\"p\" title=x hidden>Hi &amp; <b id=b>bye</b></p>\n", ""), HtmlEdit.without(html, at("#p")).html(), "1 行に 1 つなら、行ごと");
        assertEquals(HTML.replace("<ul></ul>", ""), HtmlEdit.without(html, at("ul")).html());
        assertEquals(HTML.replace("<b id=b>bye</b>", "<em>new</em>"), HtmlEdit.outer(html, at("#b"), "<em>new</em>").html());
        HtmlText windows = read("<div>\r\n\t<p>a</p>\r\n</div>");
        assertEquals("<div>\r\n\t<p>a</p>\r\n\t<hr>\r\n</div>", HtmlEdit.inside(windows, at(windows, "div"), "<hr>").html());
    }
}
