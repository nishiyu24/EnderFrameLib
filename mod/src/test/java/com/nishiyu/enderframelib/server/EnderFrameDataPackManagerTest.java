package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * データパックの Markdown の頁（{@link EnderFrameDataPackManager#markdownPage}）: 見出し・強調・リストが標準の HTML になり、MOD のテーマの
 * パネルに入る。M6f-1 の台帳でエンジンの {@code MarkdownParser} は M6f-5 の {@code view.load(source, transform)} の変換へ移すので、
 * そのときこの試験で同じ頁になることを確かめる。
 */
class EnderFrameDataPackManagerTest {

    @Test
    void markdownBecomesStandardHtmlInsideTheThemePanel() {
        String page = EnderFrameDataPackManager.markdownPage("# 手引き\n\n**太字** の段落\n\n- 一つ目\n- 二つ目\n");
        assertTrue(page.contains("<link rel=\"stylesheet\" href=\"enderframelib:dark.css\">"), page);
        assertTrue(page.contains("<article class=\"mc-panel markdown-body\""), page);
        assertTrue(page.matches("(?s).*<h1[^>]*>手引き</h1>.*"), page);
        assertTrue(page.contains("<strong>太字</strong>"), page);
        assertTrue(page.matches("(?s).*<ul>\\s*<li>一つ目</li>\\s*<li>二つ目</li>\\s*</ul>.*"), page);
        assertTrue(page.indexOf("<h1") > page.indexOf("<article") && page.indexOf("</article>") > page.indexOf("</ul>"), "中身はパネルの中");
    }
}
