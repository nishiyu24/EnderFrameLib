package com.nishiyu.enderframelib.guide;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/** 手引き（{@code docs/} の HTML と、AI 用の手引き {@code docs/ai-guide.md}）から、試験が使う物を取り出す（EF13-6）。 */
public final class Guides {
    /** 使い始め・よくある作り方・API の一覧。どれも 3 つの言語で置く。 */
    static final List<String> TRANSLATED = List.of("getting-started", "recipes", "api");
    /** 英語のほかの言語。ファイルの名前に入る。 */
    static final List<String> LANGUAGES = List.of("ja", "zh");
    /** Java の例のある手引き。言語が違っても例は同じなので（{@link GuideLanguagesTest}）、英語だけを見る。 */
    static final List<String> WITH_JAVA = List.of("getting-started.html", "recipes.html", "headless-state.html", "client-and-hybrid.html", "commands-and-devkit.html", "ai-guide.md");

    private static final Pattern HTML = Pattern.compile("<pre><code(?: class=\"language-([\\w-]+)\")?>(.*?)</code></pre>", Pattern.DOTALL);
    private static final Pattern MARKDOWN = Pattern.compile("^```(\\w*)\\n(.*?)^```$", Pattern.DOTALL | Pattern.MULTILINE);

    /** 例 1 つ。{@code language} は {@code java}・{@code html} など（書いていなければ空）。 */
    public record Example(String language, String text) {}

    private Guides() {}

    public static String read(String name) throws IOException { return Files.readString(Path.of("docs", name)).replace("\r\n", "\n"); }

    public static List<Example> examples(String name) throws IOException {
        boolean html = name.endsWith(".html");
        return (html ? HTML : MARKDOWN).matcher(read(name)).results()
                .map(m -> new Example(m.group(1) == null ? "" : m.group(1), html ? text(m.group(2)) : m.group(2))).toList();
    }

    /** 文字の参照を戻す。 */
    static String text(String html) {
        return html.replace("&quot;", "\"").replace("&#x27;", "'").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }
}
