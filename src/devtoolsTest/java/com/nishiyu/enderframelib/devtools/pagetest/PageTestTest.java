package com.nishiyu.enderframelib.devtools.pagetest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import com.nishiyu.enderframelib.devtools.page.Picture;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 試験のファイルの読み取りと、文書とサンプルに書いてある試験（EF13-4）。 */
class PageTestTest {
    private static final Path GUIDE = Path.of("docs/commands-and-devkit.html"), SAMPLE = Path.of("examples/tiny-quarry");

    private static String read(Path file) throws IOException { return Files.readString(file).replace("\r\n", "\n"); }

    /** 文書の、{@code language} の例。 */
    private static String example(String language) throws IOException {
        Matcher m = Pattern.compile("(?s)<h3 id=\"page-tests\">.*?<code class=\"language-" + language + "\">(.*?)</code>").matcher(read(GUIDE));
        assertTrue(m.find(), language);
        return m.group(1);
    }

    @Test
    @DisplayName("書かなければ 400×300、等倍、色の差は 2 まで。言語とフレームの数は決まった値")
    void hasDefaults() {
        PageTest test = PageTest.parse("a", "{\"page\": \"mymod:shop\", \"values\": {\"n\": 3, \"half\": 0.5, \"on\": true, \"list\": [1, {\"id\": \"x\"}], \"none\": null}, \"steps\": [{\"shot\": \"s\"}]}");
        assertEquals("400x300 1.0 2 0", test.width() + "x" + test.height() + " " + test.scale() + " " + test.tolerance() + " " + test.allow());
        assertEquals(Map.of("n", 3, "half", 0.5, "on", true, "list", List.of(1, Map.of("id", "x"))), test.values());
        assertEquals(Map.of("@lang", "en_us", "@fps", "60"), test.variables());
        assertEquals("ja_jp", PageTest.parse("a", "{\"page\": \"a:b\", \"variables\": {\"@lang\": \"ja_jp\"}, \"steps\": [{\"shot\": \"s\"}]}").variables().get("@lang"));
    }

    @Test
    @DisplayName("文書の例は、そのまま読める。表にある手順も全て読める")
    void theGuideIsRight() throws IOException {
        assertEquals("mymod:shop", PageTest.parse("shop", example("json")).page());
        Matcher steps = Pattern.compile("<tr><td>(<code>\\{\".*?)</td>").matcher(read(GUIDE));
        int count = 0;
        while (steps.find()) for (Matcher m = Pattern.compile("<code>(\\{.*?})</code>").matcher(steps.group(1)); m.find(); count++) {
            PageTest.parse("a", "{\"page\": \"a:b\", \"steps\": [" + m.group(1) + ", {\"shot\": \"last\"}]}");
        }
        assertTrue(count >= 11, "表の手順の数: " + count);
        assertThrows(JsonParseException.class, () -> PageTest.parse("a", "{\"page\": \"a:b\", \"steps\": []}"));
    }

    @Test
    @DisplayName("サンプルの MOD の試験は読めて、認めた絵が全て揃い、文書と同じ書き方で動かす")
    void theSampleIsComplete() throws IOException {
        Path folder = SAMPLE.resolve("src/pageTest");
        PageTest test = PageTest.parse("quarry", read(folder.resolve("quarry.json")));
        for (PageTest.Step step : test.steps()) if (step instanceof PageTest.Step.Shot shot) {
            Picture known = Picture.read(folder.resolve("quarry").resolve(shot.name() + ".png"));
            assertEquals(test.width() + "x" + test.height(), known.width() + "x" + known.height(), shot.name());
        }
        String build = read(SAMPLE.resolve("build.gradle"));
        for (String line : example("groovy").lines().skip(1).map(String::strip).toList()) assertTrue(build.contains(line), line);
    }
}
