package com.nishiyu.enderframelib.wpt;
import io.github.bulixengine.wpt.WptHarness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.wpt.WptHarness.WptCase;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * uievents/ の移植（{@link WptUiEventsBehaviorTest}。MOD の入力の層を通す）と manifest の対応。:core の {@code WptManifestTest} は
 * MOD のソースを読まないので、uievents/ のケースはここで照合する（M6a-2）。manifest は :core の testFixtures の資料をクラスパスで読む。
 */
class WptUiEventsManifestTest {
    private static final String MANIFEST_RESOURCE = "/wpt/manifest.json";
    /** manifest の 1 ケース（入れ子のオブジェクトを持たない）のうち kind が uievents のものの id。 */
    private static final Pattern UIEVENTS_CASE = Pattern.compile("\\{[^{}]*\"id\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"kind\"\\s*:\\s*\"uievents\"[^{}]*}");

    @Test
    void uieventsCasesMatchTheManifest() throws IOException {
        String json;
        try (InputStream is = WptUiEventsManifestTest.class.getResourceAsStream(MANIFEST_RESOURCE)) {
            assertNotNull(is, "manifest がクラスパスに無い（:core の testFixtures の資料）: " + MANIFEST_RESOURCE);
            json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        Set<String> manifest = new TreeSet<>();
        Matcher m = UIEVENTS_CASE.matcher(json);
        while (m.find()) manifest.add(m.group(1));
        assertFalse(manifest.isEmpty(), "manifest に uievents のケースが無い");

        Set<String> ported = new TreeSet<>();
        for (Method method : WptUiEventsBehaviorTest.class.getDeclaredMethods()) {
            WptCase wptCase = method.getAnnotation(WptCase.class);
            if (wptCase == null) continue;
            assertTrue(ported.add(wptCase.path()), "同じ WPT パスが複数のテストメソッドにある: " + wptCase.path());
            assertEquals(WptHarness.PINNED_SHA, wptCase.sha(), method.getName() + " は固定 SHA を使う");
            assertTrue(wptCase.path().startsWith("uievents/"), "uievents/ 以外の移植は :core に置く: " + wptCase.path());
        }
        assertEquals(manifest, ported, "manifest の uievents のケースと WptUiEventsBehaviorTest の @WptCase が食い違う");
    }
}
