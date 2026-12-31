package com.nishiyu.enderframelib.resource;

import io.github.bulixengine.host.DocumentTransform;

/** Markdown（{@code .md}）のページ。変換はエンジンの公式の Markdown の変換（{@link DocumentTransform#markdown()}。M6f-5B）。 */
public final class MarkdownPage {
    private static final DocumentTransform MARKDOWN = DocumentTransform.markdown();

    private MarkdownPage() {}

    /** MOD のダークテーマのパネルに入れた、1 枚の HTML のページ。 */
    public static String html(String markdown) {
        return """
                <html>
                <head><link rel="stylesheet" href="enderframelib:dark.css"></head>
                <body style="padding: 16px;">
                    <article class="mc-panel markdown-body" style="max-width: 780px; margin: 0 auto;">
                """
                + MARKDOWN.toHtml(markdown)
                + """
                    </article>
                </body>
                </html>
                """;
    }
}
