package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** CSS を、行の付いた宣言と規則に分ける（EF13-2）。 */
class CssReaderTest {
    private static List<String> sheet(String css) { return shown(CssReader.sheet(css)); }

    private static List<String> shown(List<CssReader.Piece> pieces) { return pieces.stream().map(p -> p.line() + " " + p.kind() + " " + p.text()).toList(); }

    @Test
    void namesTheLineOfEveryDeclaration() {
        assertEquals(List.of("1 SELECTOR .a, .b > i", "2 DECLARATION color: red", "4 DECLARATION background:\n    blue", "7 SELECTOR p", "7 DECLARATION margin:0"),
                sheet(".a, .b > i {\n  color: red;\n\n  background:\n    blue\n}\np{margin:0}"));
    }

    /** 記号は、コメント・文字列・かっこの中では区切りでない。 */
    @Test
    void marksInsideTextDoNotEndADeclaration() {
        assertEquals(List.of("1 SELECTOR a", "3 DECLARATION content: \"};{\"", "4 DECLARATION background: url(data:x;y,{z})", "5 DECLARATION --x: {a:b;c}", "6 DECLARATION color : red"),
                sheet("a{ /* ; } \n */\ncontent: \"};{\";\nbackground: url(data:x;y,{z});\n--x: {a:b;c};\ncolor /* { */: red}"));
        assertEquals(List.of("1 SELECTOR a", "2 DECLARATION width:{{w}}px", "3 DECLARATION {{more}}:0"), sheet("a{\nwidth:{{w}}px;\n{{more}}:0}"));
        assertEquals(List.of("1 SELECTOR .\\{a", "1 DECLARATION top:0"), sheet(".\\{a{top:0}"));
    }

    @Test
    void readsRulesInsideRules() {
        assertEquals(List.of("1 AT_RULE @import \"a.css\"", "2 AT_RULE @media (min-width: 9px)", "3 SELECTOR a", "3 DECLARATION top:0", "3 NESTED &:hover", "3 DECLARATION left:0",
                        "3 DECLARATION right:0", "5 AT_RULE @keyframes k", "5 DECLARATION top:0", "6 AT_RULE @font-face", "7 SELECTOR b"),
                sheet("@import \"a.css\";\n@media (min-width: 9px) {\n a{top:0;&:hover{left:0} right:0}\n}\n@keyframes k{ 50% {top:0} }\n@font-face{src:url(a.woff2);x}\nb{}"));
    }

    @Test
    void saysWhereTheMarksDoNotMatch() {
        assertEquals(List.of("1 SELECTOR a", "1 BROKEN color red", "2 BROKEN }", "3 SELECTOR b", "3 DECLARATION top:0"), sheet("a{color red}\n}\nb{top:0}"));
        assertEquals(List.of("1 SELECTOR a", "1 DECLARATION color: red\n b"), sheet("a{color: red\n b"));
        assertEquals(List.of("1 DECLARATION top:0", "2 DECLARATION left : 1px", "2 BROKEN x"), shown(CssReader.declarations("top:0;\nleft : 1px; x")));
    }

    /** どこで切れた本文でも、終わりまで進む。 */
    @Test
    void anyPieceOfASheetEnds() {
        String css = "@media (x){a{b:c;&:hover{d:'e'}}} @keyframes k{0%{f:g}} /* h */ .\\{i[j='k']{l:url(m)}} @font-face{n:o}";
        for (int from = 0; from < css.length(); from++) for (int to = from; to <= css.length(); to++) {
            CssReader.sheet(css.substring(from, to));
            CssReader.declarations(css.substring(from, to));
        }
    }
}
