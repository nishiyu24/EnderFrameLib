package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** CSS と HTML の本文の、1 か所だけを書き替える（EF13-1）。 */
class CssEditTest {
    private static final String CSS = "/* a */\r\n.a, .b > i {\r\n\tcolor : red; /* c */\r\n\tbackground: url(a;b),\r\n\t\tlinear-gradient(red, blue)\r\n}\r\n.c{top:0;left:1px}\r\n.d {\r\n}\r\n.e{}\r\n";

    private static CssRule rule(int at) { return CssReader.rules(CSS).get(at); }

    @Test
    @DisplayName("規則のセレクター・行・宣言の場所を読む。規則の中の規則と @media の中も")
    void readsRulesWithTheirPlaces() {
        assertEquals(List.of(List.of(".a", ".b>i"), List.of(".c"), List.of(".d"), List.of(".e")), CssReader.rules(CSS).stream().map(CssRule::selectors).toList());
        assertEquals(List.of("color=red", "background=url(a;b), linear-gradient(red, blue)"), rule(0).declarations().stream().map(d -> d.name() + "=" + d.value()).toList());
        assertEquals(List.of(3, 4), rule(0).declarations().stream().map(CssDeclaration::line).toList());
        List<CssRule> nested = CssReader.rules("@media (x) {\n .p { top:0; .q, &:hover { left: 0 } @media (y) { right: 1px } bottom: 2px !important }\n}\n.r:is(.s, .t) , .u{}");
        assertEquals(List.of(List.of(".p"), List.of("& .q", "&:hover"), List.of(".p"), List.of(".r:is(.s,.t)", ".u")), nested.stream().map(CssRule::selectors).toList());
        assertEquals(List.of("top", "bottom"), nested.getFirst().declarations().stream().map(CssDeclaration::name).toList());
        assertEquals(List.of(java.util.Map.of("top", "0"), java.util.Map.of("bottom", "2px")), List.of(nested.getFirst().values(false), nested.getFirst().values(true)));
    }

    @Test
    @DisplayName("値を替えると、その値の所だけが変わる")
    void changesOnlyTheValue() {
        assertEquals(CSS.replace("color : red;", "color : #fff;"), CssEdit.value(CSS, rule(0).declarations().getFirst(), "#fff"));
        assertEquals(CSS.replace("url(a;b),\r\n\t\tlinear-gradient(red, blue)\r", "none\r"), CssEdit.value(CSS, rule(0).declarations().get(1), "none"));
        assertEquals(CSS.replace("left:1px}", "left:}"), CssEdit.value(CSS, rule(1).declarations().get(1), ""));
    }

    @Test
    @DisplayName("宣言を外すと、1 つだけの行は行ごと、続けて書いた物はその分だけが消える")
    void takesADeclarationOut() {
        assertEquals("a {\n  top: 0;\n}", CssEdit.without("a {\n  color: red;\n  top: 0;\n}", CssReader.rules("a {\n  color: red;\n  top: 0;\n}").getFirst().declarations().getFirst()));
        assertEquals(CSS.replace("top:0;", ""), CssEdit.without(CSS, rule(1).declarations().getFirst()));
        assertEquals(CSS.replace("left:1px", ""), CssEdit.without(CSS, rule(1).declarations().get(1)));
        assertEquals(CSS.replace("\tcolor : red; /* c */", "\t/* c */"), CssEdit.without(CSS, rule(0).declarations().getFirst()), "後ろのコメントは残す");
    }

    @Test
    @DisplayName("足した宣言は、前の宣言の書き方に合わせて終わりに入る")
    void putsADeclarationIn() {
        assertEquals(CSS.replace("(red, blue)\r\n}", "(red, blue);\r\n\ttop: 0;\r\n}"), CssEdit.with(CSS, rule(0), "top: 0;"));
        assertEquals(CSS.replace("left:1px}", "left:1px; top: 0;}"), CssEdit.with(CSS, rule(1), "top: 0;"));
        assertEquals(CSS.replace(".d {\r\n}", ".d {\r\n  top: 0;\r\n}"), CssEdit.with(CSS, rule(2), "top: 0;"));
        assertEquals(CSS.replace(".e{}", ".e{ top: 0; }"), CssEdit.with(CSS, rule(3), "top: 0;"));
        String noted = "a {\n  left: 0; /* n */\n  .b { top: 1px }\n}";
        assertEquals("a {\n  left: 0; /* n */\n  top: 0;\n  .b { top: 1px }\n}", CssEdit.with(noted, CssReader.rules(noted).getFirst(), "top: 0;"));
        assertEquals("color: red; top: 0;", CssEdit.with("color: red", CssReader.inside("color: red"), "top: 0;"));
        assertEquals("top: 0;", CssEdit.with("", CssReader.inside(""), "top: 0;"));
    }

    @Test
    @DisplayName("後ろの宣言まで変えてしまう値は、受けない")
    void refusesAValueThatWouldChangeMore() {
        for (String good : List.of("red", "", "1px  solid red ", "url(a;b)", "'};'", "calc(1px + (2px))", "red !important", "{{w}}px")) assertTrue(CssEdit.fits(good), good);
        for (String bad : List.of("red;", "red}", "red; top: 0", "url(a", "'a", "a /* b", "</style>", "red {", "\\")) assertFalse(CssEdit.fits(bad), bad);
        assertEquals("color: red; --a: 1;", CssEdit.declarations(" Color:red ; --a: 1"));
        for (String bad : List.of("", "color", "color:", "color: url(", "color: red; x", "a b: c", "} b { top: 0")) assertNull(CssEdit.declarations(bad), bad);
    }

    @Test
    @DisplayName("HTML の style=\"…\" は、替えた所だけを、引用符に合わせて書く")
    void writesAttributesTheWayTheyAreQuoted() {
        String html = "<p style=\"font: 1px &quot;A&quot;; content: '&lt;'; color: red\">x</p><style>a{}</style><i style='top: 0'>";
        List<PageText.Css> all = PageText.css(html);
        assertEquals("font: 1px \"A\"; content: '&lt;'; color: red", all.getFirst().css());
        assertEquals(html.replace("color: red", "color: &quot;b&quot;"), PageText.replaced(html, all.getFirst(), all.getFirst().css().replace("red", "\"b\"")));
        assertEquals(html.replace("&quot;A&quot;", "B &amp; C"), PageText.replaced(html, all.getFirst(), all.getFirst().css().replace("\"A\"", "B & C")));
        assertEquals(html.replace("a{}", "a{top:'&'}"), PageText.replaced(html, all.get(1), "a{top:'&'}"));
        assertEquals(html.replace("top: 0", "top: &#39;"), PageText.replaced(html, all.get(2), "top: '"));
        assertEquals(html, PageText.replaced(html, all.getFirst(), all.getFirst().css()));
    }
}
