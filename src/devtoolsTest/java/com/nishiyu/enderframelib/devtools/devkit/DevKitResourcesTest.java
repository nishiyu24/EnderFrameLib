package com.nishiyu.enderframelib.devtools.devkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.CSSRule;
import io.github.bulixengine.web.CSSStyleRule;
import io.github.bulixengine.web.CSSStyleSheet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** ブラウザーで試すための書き出しの資源。欠けても例外は出ず、書き出したページの見た目が崩れるだけなので、ここで止める。 */
class DevKitResourcesTest {

    private static final String PREVIEW = "/assets/enderframelib_devtools/preview/";
    private static final String DEV_KIT = PREVIEW + "enderframe-devkit.css";

    @Test
    public void testDevKitPreviewStyleSheetLoads() {
        String css = WebDevKitExporter.readResource(DEV_KIT);
        assertFalse(css.isEmpty(), "enderframe-devkit.css が見つからない");
    }

    /**
     * プレビュー CSS に要素セレクタが無いこと。
     * 要素の既定値は ua.css が唯一の出所で、プレビュー側はクラス / id / 属性セレクタだけを持つ。
     */
    @Test
    public void testDevKitPreviewStyleSheetHasNoUserAgentDeclarations() {
        List<String> typeSelectors = new ArrayList<>();
        try (View view = BulixEngine.empty().manualTime().build()) {
            CSSStyleSheet sheet = view.window().newCSSStyleSheet();
            sheet.replaceSync(WebDevKitExporter.readResource(DEV_KIT));
            for (CSSRule rule : sheet.getCssRules()) {
                if (!(rule instanceof CSSStyleRule styleRule)) continue;
                String selector = styleRule.getSelectorText();
                for (String simple : selector.split("[\\s,>+~]+")) {
                    if (simple.isEmpty()) continue;
                    char head = simple.charAt(0);
                    if (head != '.' && head != '#' && head != '[' && head != '*' && head != ':') {
                        typeSelectors.add(selector);
                    }
                }
            }
        }
        assertTrue(typeSelectors.isEmpty(),
                "プレビュー CSS が要素の既定値を上書きしている（ua.css に寄せる）: " + typeSelectors);
    }

    /**
     * プレビューページがゲーム内と同じ順序で Minecraft の要素のスタイル・テーマを読むこと。UA シートはブラウザーのもの（エンジンの ua.css は
     * HTML 標準の既定値だけを持つ。M6f-7E でエンジンの内部の UA シートと忠実度の採取のページを書き出すのをやめた）。
     */
    @Test
    public void testPlaygroundLinksTheMinecraftSheetBeforeTheTheme() {
        String html = WebDevKitExporter.readResource(PREVIEW + "preview-playground.html");
        int minecraft = html.indexOf("enderframe-minecraft.css");
        int theme = html.indexOf("theme-dark.css");
        int devkit = html.indexOf("enderframe-devkit.css");
        assertFalse(html.contains("enderframe-ua.css") || html.contains("fidelity-dump.html"), "書き出さないページを指している");
        assertTrue(minecraft >= 0, "Minecraft の要素のスタイルを読んでいない");
        assertTrue(minecraft < theme, "Minecraft の要素のスタイルはテーマより先に読む（テーマは作者の層）");
        assertTrue(theme < devkit, "テーマはプレビュー CSS より先に読む");
    }
}
