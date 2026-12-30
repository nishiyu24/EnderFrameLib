package com.nishiyu.enderframelib.devkit;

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

/**
 * MOD の組み込みテーマ・開発キットのプレビュー・名前空間の解決の資源（M6a-3 で :core の CssResourcesTest から分けた）。
 * 資源が欠けると UI が無スタイルで描画され、例外も出ないため、ここで止める。
 */
class DevKitResourcesTest {

    private static final String PREVIEW = "/assets/enderframelib/preview/";
    private static final String DEV_KIT = PREVIEW + "enderframe-devkit.css";

    @Test
    public void testBuiltInThemesResolveFromResources() {
        for (String name : new String[]{"dark", "vanilla", "brass"}) {
            String css = WebDevKitExporter.readResource(McResources.themePath(name));
            assertFalse(css.isEmpty(), name + ".css が見つからない");
            assertTrue(css.contains(".mc-panel"), name + " にテーマの中核クラスが無い");
        }
    }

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
     * HTML 標準の既定値だけを持つ。M6f-7E でエンジンの内部の UA シートと忠実度の採取の頁を書き出すのをやめた）。
     */
    @Test
    public void testPlaygroundLinksTheMinecraftSheetBeforeTheTheme() {
        String html = WebDevKitExporter.readResource(PREVIEW + "preview-playground.html");
        int minecraft = html.indexOf("enderframe-minecraft.css");
        int theme = html.indexOf("theme-dark.css");
        int devkit = html.indexOf("enderframe-devkit.css");
        assertFalse(html.contains("enderframe-ua.css") || html.contains("fidelity-dump.html"), "書き出さない頁を指している");
        assertTrue(minecraft >= 0, "Minecraft の要素のスタイルを読んでいない");
        assertTrue(minecraft < theme, "Minecraft の要素のスタイルはテーマより先に読む（テーマは作者の層）");
        assertTrue(theme < devkit, "テーマはプレビュー CSS より先に読む");
    }

    /** テーマは {@code enderframelib:<名前>.css}・{@code theme/<名前>.css} で引け、ほかの名前は引かない（以前は :core の既定の解決にあった）。 */
    @Test
    public void testThemeNamesResolveInTheMod() {
        for (String name : McResources.THEMES) {
            String css = McResources.theme("enderframelib:" + name + ".css");
            assertTrue(css != null && css.contains(".mc-panel"), name);
            assertEquals(css, McResources.theme("enderframelib:theme/" + name + ".css"));
        }
        assertNull(McResources.theme("enderframelib:missing.css"));
        assertEquals("x", McResources.around(path -> SourcedText.own("x"), true).apply("mymod:ui/a.html").text(), "テーマでない名前は次の読み口へ回す");
    }

    /** 同梱の UI（{@code /data/<ns>/enderframe_ui/}）は次の読み口の後にだけ引く（クライアントのリソースパックが先。以前の :core の既定の解決の順）。 */
    @Test
    public void testBundledUiComesAfterTheNextReader() {
        String bundled = McResources.bundledUi("enderframelib:hud_test.html");
        assertTrue(bundled != null && !bundled.isEmpty(), "MOD が同梱する UI を引ける");
        assertEquals("pack", McResources.around(path -> SourcedText.own("pack"), true).apply("enderframelib:hud_test.html").text(), "次の読み口が先");
        assertEquals(SourcedText.own(bundled, "enderframelib:hud_test.html"), McResources.around(path -> SourcedText.NONE, true).apply("enderframelib:hud_test.html"), "次の読み口に無ければ同梱の UI");
        assertEquals(SourcedText.NONE, McResources.around(path -> SourcedText.NONE, false).apply("enderframelib:hud_test.html"), "同梱の UI を引かない包み");
        assertNull(McResources.bundledUi("enderframelib:../secret.html"), "名前空間の外へ出る道は拒む");
    }
}
