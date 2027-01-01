package com.nishiyu.enderframelib.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 手引きの Java の例は、全て組める（EF13-6）。書いてあるとおりに動くかは {@link GuideRunsTest} が見る。 */
class GuideCodeTest {
    private static final Pattern INTERNAL = Pattern.compile("com\\.nishiyu\\.enderframelib\\.(?!api\\.)[\\w.]+");

    @Test
    @DisplayName("手引きの Java の例は、配布 JAR と、公開の API だけで組める")
    void everyExampleCompiles(@TempDir Path folder) throws IOException {
        List<GuideJava> examples = GuideJava.all();
        Map<String, String> files = new HashMap<>();
        for (GuideJava example : examples) {
            assertFalse(INTERNAL.matcher(example.code()).find(), example.guide() + ": api の外の型を使っている\n" + example.code());
            String before = files.put(example.type(), example.file());
            assertTrue(before == null || before.equals(example.file()), example.type() + " が 2 つあり、中身が違う");
        }
        assertTrue(files.size() > 30, "例が少なすぎる: " + files.keySet());
        assertEquals("", String.join("\n", GuideJava.errors(folder, examples)));
    }
}
