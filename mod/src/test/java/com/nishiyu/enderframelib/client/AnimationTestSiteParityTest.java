package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.CSSRule;
import io.github.bulixengine.web.CSSStyleRule;
import io.github.bulixengine.web.CSSStyleSheet;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * animation_test.html を Web 標準ブラウザ（Chrome 等）の挙動・見た目と照らし合わせて検証するテストスイート。
 * （M6f-7T で公開の {@link View} / DOM / CSSOM / 画素のみを使用するように書き換え。
 * 純エンジンの {@code testExplicitColorBlocksInheritedAnimation} と {@code testRunnerGradientClipFollowsRunner} は
 * :core の {@code InteractionPipelineTest} へ移設）
 */
public class AnimationTestSiteParityTest {

    private static final Path ANIMATION_TEST_PATH = Path.of("mod/src/main/resources/data/enderframelib/enderframe_ui/animation_test.html");
    private static final int VIEWPORT_W = 1280;
    private static final int VIEWPORT_H = 800;

    private static String html;
    private static View view;
    private static Window win;
    private static Document doc;

    @BeforeAll
    static void setUp() throws Exception {
        assertTrue(Files.exists(ANIMATION_TEST_PATH), "animation_test.html が存在すること");
        html = Files.readString(ANIMATION_TEST_PATH, StandardCharsets.UTF_8);
        assertFalse(html.isBlank());

        view = BulixEngine.html(html).size(VIEWPORT_W, VIEWPORT_H).manualTime().build();
        view.frame(1_000_000L, true);
        win = view.window();
        doc = win.getDocument();
        assertNotNull(doc);
    }

    @AfterAll
    static void tearDown() {
        if (view != null) view.close();
    }

    private static Element first(String selector) {
        Element el = doc.querySelector(selector);
        assertNotNull(el, selector + " が存在すること");
        return el;
    }

    private static Set<String> styleSelectors() {
        Set<String> out = new HashSet<>();
        for (CSSStyleSheet sheet : doc.getStyleSheets()) {
            for (CSSRule rule : sheet.getCssRules()) {
                if (rule instanceof CSSStyleRule sr && sr.getSelectorText() != null) {
                    out.add(sr.getSelectorText().trim());
                }
            }
        }
        return out;
    }

    private static double parsePx(String value) {
        if (value == null || value.isEmpty()) return 0;
        String num = value.endsWith("px") ? value.substring(0, value.length() - 2) : value;
        return Double.parseDouble(num.trim());
    }

    private static int[] parseRgb(String cssColor) {
        if (cssColor == null) return new int[]{-1, -1, -1};
        String s = cssColor.trim();
        if (s.startsWith("#")) {
            int hex = Integer.parseInt(s.substring(1), 16);
            return new int[]{(hex >> 16) & 0xFF, (hex >> 8) & 0xFF, hex & 0xFF};
        }
        int open = s.indexOf('('), close = s.indexOf(')');
        if (open >= 0 && close > open) {
            String[] parts = s.substring(open + 1, close).split(",");
            if (parts.length >= 3) {
                return new int[]{
                        (int) Math.round(Double.parseDouble(parts[0].trim())),
                        (int) Math.round(Double.parseDouble(parts[1].trim())),
                        (int) Math.round(Double.parseDouble(parts[2].trim()))
                };
            }
        }
        return new int[]{-1, -1, -1};
    }

    private static double parseTx(String transform) {
        if (transform == null || "none".equals(transform)) return 0;
        int open = transform.indexOf('('), close = transform.indexOf(')');
        if (open < 0 || close <= open) return 0;
        String[] parts = transform.substring(open + 1, close).split(",");
        if (parts.length == 6) return Double.parseDouble(parts[4].trim());
        return 0;
    }

    // =========================================================================
    // 1. スタイルシート完全ロード検証（16KB 切り捨て問題の検出）
    // =========================================================================
    @Nested
    @DisplayName("1. スタイルシート完全ロード検証（CSS カバレッジ）")
    class StylesheetLoadingCoverageTest {

        @Test
        @DisplayName("1-1. <style> タグ内の CSS 全文（約20KB）が切り捨てられずに保持されていること")
        void testAuthorCssNotTruncated() {
            int styleStart = html.indexOf("<style>");
            int styleEnd = html.indexOf("</style>");
            assertTrue(styleStart >= 0 && styleEnd > styleStart);
            int expectedCssLength = html.substring(styleStart + 7, styleEnd).replace("\r\n", "\n").length();
            String styleText = first("style").getTextContent();
            assertTrue(styleText.length() >= expectedCssLength - 100,
                    String.format("<style> テキストが途中で切り捨てられています (実際: %d chars, 期待値: 約 %d chars)",
                            styleText.length(), expectedCssLength));
        }

        @Test
        @DisplayName("1-2. 16KB 以降に定義された重要ルール（.trans-button, .mc-item-card 等）がスタイルシートに登録されていること")
        void testLateRulesParsedIntoStyleSheet() {
            Set<String> selectors = styleSelectors();
            assertAll("16KB 以降のルールがスタイルシートに存在すること",
                    () -> assertTrue(selectors.contains(".trans-button"), "Rule '.trans-button' がスタイルシートに登録されていること"),
                    () -> assertTrue(selectors.contains(".trans-lift-card"), "Rule '.trans-lift-card' がスタイルシートに登録されていること"),
                    () -> assertTrue(selectors.contains(".mc-item-card"), "Rule '.mc-item-card' がスタイルシートに登録されていること"),
                    () -> assertTrue(selectors.contains(".toast-pill"), "Rule '.toast-pill' がスタイルシートに登録されていること")
            );
        }

        @Test
        @DisplayName("1-3. CSS Keyframes（15定義）がすべてパース・保持されていること")
        void testAllKeyframesPresent() {
            String[] expectedKeyframes = {
                    "kfSpin", "kfSpinReverse", "kfBob", "kfPulse", "kfSwing",
                    "kfBounceHop", "kfBeacon", "kfColorCycle", "kfTextFlash",
                    "kfSlideLane", "kfPingPong", "kfStaggerIn", "kfFillStep", "kfShimmer", "kfItemHover"
            };
            String styleText = first("style").getTextContent();
            for (String kf : expectedKeyframes) {
                assertTrue(styleText.contains("@keyframes " + kf), "@keyframes " + kf + " が存在すること");
            }
            assertTrue(doc.getStyleSheets().getLength() >= 1, "スタイルシートが読み込まれていること");
        }
    }

    // =========================================================================
    // 2. レイアウト寸法・Flexbox 幾何の Web パリティ検証
    // =========================================================================
    @Nested
    @DisplayName("2. レイアウト寸法・Flexbox 幾何の Web パリティ検証")
    class LayoutGeometryParityTest {

        @Test
        @DisplayName("2-1. .trans-button がパディング（10px）を保持し、Chrome 同等（約 34px）の高さを持つこと")
        void testTransButtonHeight() {
            Element btn = first(".trans-button");
            DOMRect r = btn.getBoundingClientRect();
            double padTop = parsePx(win.getComputedStyle(btn).getPropertyValue("padding-top"));
            assertEquals(34.0, r.getHeight(), 4.0,
                    String.format(".trans-button の高さが Web（34px）と乖離しています (実際: %.1fpx)", r.getHeight()));
            assertEquals(10.0, padTop, 1.0, ".trans-button の paddingTop が 10px であること");
        }

        @Test
        @DisplayName("2-2. .mc-item-card が横並び Flexbox（高さ約 66px）として描画され、アイコン枠が 36x36px の正方形を維持すること")
        void testMcItemCardFlexLayout() {
            DOMRect card = first(".mc-item-card").getBoundingClientRect();
            DOMRect itemBox = first(".mc-item-box").getBoundingClientRect();
            assertEquals(66.5, card.getHeight(), 6.0,
                    String.format(".mc-item-card の高さが Web（約66.5px）と乖離しています (実際: %.1fpx)", card.getHeight()));
            assertEquals(36.0, itemBox.getWidth(), 2.0,
                    String.format(".mc-item-box の幅が 36px ではありません (実際: %.1fpx)", itemBox.getWidth()));
            assertEquals(36.0, itemBox.getHeight(), 2.0,
                    String.format(".mc-item-box の高さが 36px ではありません (実際: %.1fpx)", itemBox.getHeight()));
        }

        @Test
        @DisplayName("2-3. .toast-pill が横並び Flexbox（高さ約 30px）としてレイアウトされること")
        void testToastPillFlexLayout() {
            DOMRect toast = first(".toast-pill").getBoundingClientRect();
            assertEquals(30.4, toast.getHeight(), 4.0,
                    String.format(".toast-pill の高さが Web（約30.4px）と乖離しています (実際: %.1fpx)", toast.getHeight()));
        }

        @Test
        @DisplayName("2-4. ヘッダー (.lab-header) の高さが Web（56px）と一致し、テキストの予期せぬ 2 行折り返しが発生しないこと")
        void testHeaderHeightAndNoWrapping() {
            DOMRect header = first(".lab-header").getBoundingClientRect();
            DOMRect brandName = first(".brand-name").getBoundingClientRect();
            assertEquals(56.0, header.getHeight(), 6.0,
                    String.format(".lab-header の高さが Web（56px）より大幅に肥大化しています (実際: %.1fpx)", header.getHeight()));
            assertEquals(20.9, brandName.getHeight(), 3.0,
                    String.format(".brand-name が 1 行に収まらず 2 行に折り返しています (実際: %.1fpx)", brandName.getHeight()));
        }
    }

    // =========================================================================
    // 3. グリッドとスクロール制約の Web パリティ検証
    // =========================================================================
    @Nested
    @DisplayName("3. グリッドとスクロール制約の Web パリティ検証")
    class GridAndScrollParityTest {

        @Test
        @DisplayName("3-1. .lab-grid の 3 カラム (.lab-col) が均等に分割されていること")
        void testGridColumnsEqual() {
            NodeList cols = doc.querySelectorAll(".lab-col");
            assertEquals(3, cols.getLength(), ".lab-col が 3 列存在すること");
            double w0 = ((Element) cols.item(0)).getBoundingClientRect().getWidth();
            for (int i = 1; i < cols.getLength(); i++) {
                double wi = ((Element) cols.item(i)).getBoundingClientRect().getWidth();
                assertEquals(w0, wi, 1.0,
                        String.format("カラム #%d の幅 (%.1f) がカラム #0 の幅 (%.1f) と一致しません", i, wi, w0));
            }
        }

        @Test
        @DisplayName("3-2. .lab-col がグリッドの行（ビューポートから決まる高さ）に制約され、フッターが画面外に押し出されないこと")
        void testColHeightBoundedByViewport() {
            Element col0El = first(".lab-col");
            DOMRect col0 = col0El.getBoundingClientRect();
            DOMRect grid = first(".lab-grid").getBoundingClientRect();
            DOMRect footer = first(".lab-footer").getBoundingClientRect();

            assertEquals(grid.getHeight(), col0.getHeight(), 0.5,
                    String.format(".lab-col の高さがグリッドの行に制約されずに突き抜けています (実際: %.1fpx, グリッド: %.1fpx)",
                            col0.getHeight(), grid.getHeight()));
            assertEquals(659.6, col0.getHeight(), 1.0, String.format(".lab-col の高さ (実際: %.1fpx)", col0.getHeight()));
            assertTrue(col0El.getScrollHeight() > col0.getHeight(), ".lab-col の中身はスクロールで見えること");
            assertTrue(footer.getY() >= grid.getY() + grid.getHeight(), ".lab-footer がグリッドの下にあること");
            assertTrue(footer.getY() + footer.getHeight() <= VIEWPORT_H,
                    String.format(".lab-footer がビューポート (800px) の外にはみ出しています (実際下端: %.1fpx)",
                            footer.getY() + footer.getHeight()));
        }

        @Test
        @DisplayName("3-3. Chrome 実測（ウィンドウ内高さ 705px）と同じく .lab-col = 564.6px、フッター y = 656.6px になること")
        void testColHeightMatchesChromeMeasurement() {
            int chromeH = 705;
            try (View v = BulixEngine.html(html).size(VIEWPORT_W, chromeH).manualTime().build()) {
                v.frame(0, true);
                Document d = v.window().getDocument();
                DOMRect col0 = d.querySelector(".lab-col").getBoundingClientRect();
                DOMRect footer = d.querySelector(".lab-footer").getBoundingClientRect();
                assertEquals(564.6, col0.getHeight(), 1.0, String.format(".lab-col の高さ (実際: %.1fpx)", col0.getHeight()));
                assertEquals(656.6, footer.getY(), 1.0, String.format(".lab-footer の y (実際: %.1fpx)", footer.getY()));
            }
        }
    }

    // =========================================================================
    // 4. アニメーション仕様・補間モデルの検証
    // =========================================================================
    @Nested
    @DisplayName("4. アニメーション仕様・補間モデルの検証")
    class AnimationParityTest {

        @Test
        @DisplayName("4-1. 主要アニメーション要素に正しいアニメーション指定が算出されること")
        void testAnimationSpecsAssigned() {
            assertEquals("kfSpin", win.getComputedStyle(first(".anim-spinner")).getPropertyValue("animation-name"));
            NodeList runners = doc.querySelectorAll(".track-runner");
            assertTrue(runners.getLength() >= 6, "タイミング関数テスト用ランナー（6種）が存在すること");
            for (int i = 0; i < runners.getLength(); i++) {
                String name = win.getComputedStyle((Element) runners.item(i)).getPropertyValue("animation-name");
                assertEquals("kfSlideLane", name);
            }
            String styleText = first("style").getTextContent();
            assertTrue(styleText.contains("reverse"), "reverse 方向のアニメーション指定が存在すること");
            assertTrue(styleText.contains("alternate-reverse"), "alternate-reverse 方向のアニメーション指定が存在すること");
        }

        @Test
        @DisplayName("4-2. 複合 transform (translateY + scale) を持つ kfBounceHop が補間されること")
        void testCompoundTransformAnimation() {
            try (View v = BulixEngine.html(html).size(VIEWPORT_W, VIEWPORT_H).manualTime().build()) {
                long t0 = 1_000_000L;
                v.frame(t0, true);
                Element hop = v.window().getDocument().querySelector(".anim-bounce-hop");
                assertNotNull(hop);
                String at0 = v.window().getComputedStyle(hop).getPropertyValue("transform");
                v.frame(t0 + 300, true);
                String atMid = v.window().getComputedStyle(hop).getPropertyValue("transform");
                assertNotEquals("none", at0);
                assertNotEquals(at0, atMid, "複合 transform が時刻で補間されること");
            }
        }

        @Test
        @DisplayName("4-3. ★ DYNAMIC COLOR ★ の文字色が親 span の kfTextFlash（color）で #38bdf8 ↔ #f43f5e に変化すること")
        void testInheritedTextColorAnimation() {
            try (View v = BulixEngine.html(html).size(VIEWPORT_W, VIEWPORT_H).manualTime().build()) {
                long t0 = 1_000_000L;
                v.frame(t0, true);
                Element target = null;
                NodeList spans = v.window().getDocument().querySelectorAll("span");
                for (int i = 0; i < spans.getLength(); i++) {
                    Element s = (Element) spans.item(i);
                    if (s.getTextContent().contains("DYNAMIC")) { target = s; break; }
                }
                assertNotNull(target, "DYNAMIC COLOR の span が存在すること");
                int[] c0 = parseRgb(v.window().getComputedStyle(target).getPropertyValue("color"));
                v.frame(t0 + 375, true);
                int[] c25 = parseRgb(v.window().getComputedStyle(target).getPropertyValue("color"));
                v.frame(t0 + 750, true);
                int[] c50 = parseRgb(v.window().getComputedStyle(target).getPropertyValue("color"));

                assertArrayEquals(new int[]{0x38, 0xbd, 0xf8}, c0, "0% は #38bdf8");
                assertArrayEquals(new int[]{0xf4, 0x3f, 0x5e}, c50, "50% は #f43f5e");
                assertFalse(java.util.Arrays.equals(c0, c25), "途中の時刻では色が補間されていること");
                assertFalse(java.util.Arrays.equals(c50, c25), "途中の時刻では色が補間されていること");
            }
        }

        @Test
        @DisplayName("4-5. Easing Curves Parity の 6 本のランナーが、レーンの中で実際に横へ動くこと")
        void testEasingLaneRunnersMove() {
            String[] lanes = {"lane-linear", "lane-ease", "lane-ease-in", "lane-ease-out", "lane-ease-in-out", "lane-cubic"};
            try (View v = BulixEngine.html(html).size(VIEWPORT_W, VIEWPORT_H).manualTime().build()) {
                long t0 = 1_000_000L;
                v.frame(t0, true);
                Window w = v.window();
                double[] tx0 = new double[lanes.length];
                for (int i = 0; i < lanes.length; i++) {
                    tx0[i] = parseTx(w.getComputedStyle(w.getDocument().querySelector("." + lanes[i])).getPropertyValue("transform"));
                    assertEquals(0.0, tx0[i], 0.5, lanes[i] + " は開始時に左端 (0px)");
                }
                v.frame(t0 + 500, true);
                for (int i = 0; i < lanes.length; i++) {
                    double txMid = parseTx(w.getComputedStyle(w.getDocument().querySelector("." + lanes[i])).getPropertyValue("transform"));
                    assertNotEquals(tx0[i], txMid, lanes[i] + " は 0.5 秒後に動いていること");
                    assertTrue(txMid > 1.0 || lanes[i].equals("lane-cubic"), lanes[i] + " txMid=" + txMid);
                }
                v.frame(t0 + 2000, true);
                for (String lane : lanes) {
                    double txEnd = parseTx(w.getComputedStyle(w.getDocument().querySelector("." + lane)).getPropertyValue("transform"));
                    assertEquals(120.0, txEnd, 0.5, lane + " は 2 秒で右端 (120px)");
                }
                v.frame(t0 + 3500, true);
                for (String lane : lanes) {
                    double txBack = parseTx(w.getComputedStyle(w.getDocument().querySelector("." + lane)).getPropertyValue("transform"));
                    assertTrue(lane.equals("lane-cubic") ? txBack < 120.0 : txBack > 0.0 && txBack < 120.0,
                            lane + " は alternate で戻りの途中: " + txBack);
                }
            }
        }
    }

    // =========================================================================
    // 5. 特殊文字・HTML エンティティのデコード検証
    // =========================================================================
    @Nested
    @DisplayName("5. 特殊文字・HTML エンティティのデコード検証")
    class TextEntitiesParityTest {

        @Test
        @DisplayName("5-1. Unicode 特殊記号（▲, ·, ♦, ★, ✓）が文字化けせず保持されていること")
        void testUnicodeEntitiesDecoded() {
            String bodyText = doc.getBody().getTextContent();
            assertAll("主要な記号・エンティティがデコードされていること",
                    () -> assertTrue(bodyText.contains("▲"), "&#9650; (▲) が含まれること"),
                    () -> assertTrue(bodyText.contains("·"), "&middot; (·) が含まれること"),
                    () -> assertTrue(bodyText.contains("♦"), "&#9830; (♦) が含まれること"),
                    () -> assertTrue(bodyText.contains("★"), "&starf; (★) が含まれること"),
                    () -> assertTrue(bodyText.contains("✓"), "&#10003; (✓) が含まれること")
            );
        }
    }
}
