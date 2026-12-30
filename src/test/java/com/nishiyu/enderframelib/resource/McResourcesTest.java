package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 組み込みテーマと、同梱の UI の名前の解決。資源が欠けると UI が無スタイルで描かれ、例外も出ないため、ここで止める。 */
class McResourcesTest {

    @Test
    public void testBuiltInThemesResolveFromResources() {
        for (String name : new String[]{"dark", "vanilla", "brass"}) {
            String css = McResources.readClasspath(McResources.themePath(name));
            assertFalse(css == null || css.isEmpty(), name + ".css が見つからない");
            assertTrue(css.contains(".mc-panel"), name + " にテーマの中核クラスが無い");
        }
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
