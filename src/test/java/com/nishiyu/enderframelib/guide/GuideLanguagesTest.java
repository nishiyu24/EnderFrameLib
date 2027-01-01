package com.nishiyu.enderframelib.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 使い始め・よくある作り方・API の一覧は、英語・日本語・中国語で、同じことが書いてある（EF13-6）。 */
class GuideLanguagesTest {
    private static final Pattern TAG = Pattern.compile("<(h[1-4]|p|pre|ul|ol|li|table|tr|blockquote)(?=[\\s>])[^>]*?(?: id=\"([^\"]+)\")?>");
    private static final Pattern LINK = Pattern.compile("<a [^>]*href=\"([^\"]+)\"");
    /** ほかの言語へのリンクの行。ここだけは、言語ごとに違う。 */
    private static final Pattern LANGUAGES = Pattern.compile("<p class=\"languages\">.*?</p>", Pattern.DOTALL);

    private static String article(String name) throws IOException {
        String all = Guides.read(name);
        return all.substring(all.indexOf("<article>"), all.indexOf("</article>"));
    }

    /** 見出し・段落・箇条書き・表の行の並び（見出しは、リンクの先の名前も）。 */
    private static List<String> shape(String name) throws IOException {
        List<String> out = new ArrayList<>();
        for (Matcher m = TAG.matcher(article(name)); m.find(); ) out.add(m.group(2) == null ? m.group(1) : m.group(1) + "#" + m.group(2));
        return out;
    }

    private static List<String> links(String html) { return LINK.matcher(html).results().map(m -> m.group(1)).toList(); }

    @Test
    @DisplayName("見出し・段落・箇条書き・表の並びと、例のコードが、どの言語でも同じ")
    void sameInEveryLanguage() throws IOException {
        for (String guide : Guides.TRANSLATED) {
            for (String language : Guides.LANGUAGES) {
                String name = guide + "." + language + ".html";
                assertEquals(String.join("\n", shape(guide + ".html")), String.join("\n", shape(name)), name);
                assertEquals(Guides.examples(guide + ".html"), Guides.examples(name), name);
                assertTrue(Guides.read(name).contains("<html lang=\"" + language + "\">"), name + " の lang");
            }
        }
    }

    @Test
    @DisplayName("リンクの先は同じで、訳のある手引きへは同じ言語へ飛ぶ。初めの行から、ほかの 2 つの言語へ行ける")
    void linksStayInTheLanguage() throws IOException {
        for (String guide : Guides.TRANSLATED) {
            String english = article(guide + ".html");
            assertEquals(List.of(guide + ".ja.html", guide + ".zh.html"), links(LANGUAGES.matcher(english).results().findFirst().orElseThrow().group()), guide);
            for (String language : Guides.LANGUAGES) {
                String name = guide + "." + language + ".html", text = article(name);
                List<String> others = new ArrayList<>(List.of(guide + ".html", guide + ".ja.html", guide + ".zh.html"));
                others.remove(name);
                assertEquals(others, links(LANGUAGES.matcher(text).results().findFirst().orElseThrow().group()), name);
                List<String> wanted = links(LANGUAGES.matcher(english).replaceFirst("")).stream()
                        .map(link -> link.replaceFirst("^(" + String.join("|", Guides.TRANSLATED) + ")\\.html", "$1." + language + ".html")).sorted().toList();
                assertEquals(wanted, links(LANGUAGES.matcher(text).replaceFirst("")).stream().sorted().toList(), name); // 語の順が違うので、並びは見ない
            }
        }
    }
}
