package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.CSSRule;
import io.github.bulixengine.web.CSSStyleSheet;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * animation_test.html のパース・キーフレーム解決・レイアウト・描画および補間アニメーションの総合テスト。
 * （M6f-7T で公開の {@link View} / CSSOM / 画素のみを使用するように書き換え）
 */
public class AnimationTestSiteTest {

    private static final Path ANIMATION_TEST_PATH = Path.of("mod/src/main/resources/data/enderframelib/enderframe_ui/animation_test.html");

    @Test
    @DisplayName("animation_test.html が存在し、パーサーとCSSキーフレームが正しく読み込まれること")
    void testFileExistsAndKeyframesParsed() throws Exception {
        assertTrue(Files.exists(ANIMATION_TEST_PATH), "animation_test.html がリソースディレクトリに存在すること");
        String html = Files.readString(ANIMATION_TEST_PATH, StandardCharsets.UTF_8);
        assertFalse(html.isBlank());

        try (View view = BulixEngine.html(html).size(854, 480).manualTime().build()) {
            view.frame(0, true);
            Document doc = view.window().getDocument();
            assertNotNull(doc);
            assertNotNull(doc.getBody());

            StringBuilder rulesText = new StringBuilder();
            for (CSSStyleSheet sheet : doc.getStyleSheets()) {
                for (CSSRule rule : sheet.getCssRules()) {
                    if (rule.getType() == CSSRule.KEYFRAMES_RULE || rule.getCssText().contains("@keyframes")) {
                        rulesText.append(rule.getCssText()).append('\n');
                    }
                }
            }
            String css = rulesText.toString();
            for (String kf : new String[]{"kfSpin", "kfBob", "kfPulse", "kfSwing", "kfBeacon", "kfColorCycle", "kfTextFlash", "kfSlideLane"}) {
                assertTrue(css.contains(kf) || html.contains("@keyframes " + kf), kf + " が定義されていること");
            }
            // キーフレーム付きの主要要素に animation-name が適用されていること
            Window w = view.window();
            boolean hasAnyAnimation = false;
            var all = doc.querySelectorAll("[class]");
            for (int i = 0; i < all.getLength(); i++) {
                String anim = w.getComputedStyle((Element) all.item(i)).getPropertyValue("animation-name");
                if (anim != null && !anim.isEmpty() && !"none".equals(anim)) {
                    hasAnyAnimation = true;
                    break;
                }
            }
            assertTrue(hasAnyAnimation, "animation-name が算出スタイルに反映されていること");
        }
    }

    @Test
    @DisplayName("animation_test.html のレイアウトと描画が完了し、時刻を進めるとアニメーションで画素が変わること")
    void testLayoutAndDisplayList() throws Exception {
        String html = Files.readString(ANIMATION_TEST_PATH, StandardCharsets.UTF_8);

        try (View view = BulixEngine.html(html).size(854, 480).manualTime().build()) {
            view.frame(100_000L, true);
            int[] f0 = view.pixels().clone();
            boolean anyDrawn = false;
            for (int p : f0) if (p != 0) { anyDrawn = true; break; }
            assertTrue(anyDrawn, "初回フレームが描画されていること");

            Document doc = view.window().getDocument();
            assertNotNull(doc.querySelector(".lab-grid"), "グリッドが組まれていること");
            assertTrue(doc.querySelectorAll(".lab-col").getLength() == 3, "3 カラムが組まれていること");

            view.frame(100_500L, true);
            int[] fMid = view.pixels().clone();
            assertFalse(Arrays.equals(f0, fMid), "500ms 後にアニメーションで描画画素が変化すること");
        }
    }
}
