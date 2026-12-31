package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 仮の値の読み方と、ページを開くコード（EF13-3）。 */
class PageCodeTest {
    private static Map<String, Object> values() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("gold", 12);
        values.put("big", 9_000_000_000L);
        values.put("open", true);
        values.put("rate", 0.5);
        values.put("said", "It's \"fine\" \\ {{x}}\n次");
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", "A");
        row.put("max-count", 3);
        values.put("goods", List.of(row));
        return values;
    }

    @Test
    @DisplayName("数・真偽・一覧はその値に、ほかは字のまま読む。空は渡さない。一覧の書き間違いは断る")
    void readsWhatIsTyped() {
        assertEquals(12, GivenValue.read(" 12 "));
        assertEquals(-0.5, GivenValue.read("-0.5"));
        assertEquals(true, GivenValue.read("true"));
        assertEquals("007", GivenValue.read("007"), "番号は、数にすると字が変わる");
        assertEquals("1e9", GivenValue.read("1e9"));
        assertEquals("a b ", GivenValue.read("a b "));
        assertNull(GivenValue.read("  "));
        assertEquals(List.of(Map.of("name", "A", "price", 3)), GivenValue.read("[{\"name\": \"A\", \"price\": 3}]"));
        assertThrows(JsonParseException.class, () -> GivenValue.read("[{\"name\": "));
    }

    @Test
    @DisplayName("サンプルの値は、項目の名前から作り、読むと一覧になる")
    void samplesCanBeRead() {
        Set<String> fields = new LinkedHashSet<>(List.of("name", "price"));
        assertEquals("[{\"name\": \"…\", \"price\": \"…\"}]", GivenValue.shape(fields));
        assertEquals("", GivenValue.shape(Set.of()));
        assertEquals("gold", GivenValue.sample("gold", Set.of()));
        List<?> rows = (List<?>) GivenValue.read(GivenValue.sample("goods", fields));
        assertEquals(3, rows.size());
        assertEquals(Map.of("name", "name 2", "price", "price 2"), rows.get(1));
    }

    @Test
    @DisplayName("KubeJS の形は、手引きと同じ")
    void writesKubeJs() {
        assertEquals("EnderFrame.open(player, 'mymod:shop')\n", new PageCode("mymod:shop", 0, 0, Map.of()).kubejs());
        assertEquals("EnderFrame.open(player, { page: 'mymod:shop', width: 320, height: 200 }).set({ gold: 12, big: 9000000000, open: true, rate: 0.5, said: 'It\\'s \"fine\" \\\\ {{x}}\\n次', "
                + "goods: [{ name: 'A', 'max-count': 3 }] })\n", new PageCode("mymod:shop", 320, 200, values()).kubejs());
    }

    @Test
    @DisplayName("コピーした Java は、そのままコンパイルできる（字の中の引用符・改行と、10 組を越える表も）")
    void writesJavaThatCompiles(@TempDir Path out) {
        assertEquals("EnderFrameAPI.get().open(player, Ui.datapack(\"mymod:shop\"));\n", new PageCode("mymod:shop", 0, 0, Map.of()).java());
        Map<String, Object> values = values(), large = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) large.put("k" + i, i);
        values.put("large", large);
        String code = new PageCode("mymod:shop", 320, 200, values).java();
        assertTrue(code.startsWith("UIState page = EnderFrameAPI.get().open(player, Ui.datapack(\"mymod:shop\").size(320, 200));\nif (page != null) page.set(\"gold\", 12)\n"), code);
        String type = "import com.nishiyu.enderframelib.api.*; import com.nishiyu.enderframelib.api.state.UIState; import java.util.*;\n"
                + "class Pasted { void open(net.minecraft.server.level.ServerPlayer player) {\n" + code + "} }";
        JavaFileObject source = new SimpleJavaFileObject(URI.create("string:///Pasted.java"), JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignore) { return type; }
        };
        StringWriter said = new StringWriter();
        assertTrue(ToolProvider.getSystemJavaCompiler().getTask(said, null, null, List.of("-proc:none", "-d", out.toString(), "-cp", System.getProperty("java.class.path")), null, List.of(source)).call(),
                () -> said + "\n" + code);
    }
}
