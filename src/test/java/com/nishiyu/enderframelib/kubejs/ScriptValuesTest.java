package com.nishiyu.enderframelib.kubejs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.latvian.mods.rhino.Undefined;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** スクリプトの値をページの値にする（EF12-2）。スクリプトから渡る本物の値は、KubeScriptGameTest が見る。 */
class ScriptValuesTest {

    @Test
    @DisplayName("JavaScript の数は全て小数なので、整数は整数に戻す")
    void wholeNumbersStayWhole() {
        assertEquals(3, ScriptValues.plain("n", 3.0));
        assertEquals(-5_000_000_000L, ScriptValues.plain("n", -5e9));
        assertEquals(0.5, ScriptValues.plain("n", 0.5));
        assertEquals(1e300, ScriptValues.plain("n", 1e300));
        assertEquals(Double.POSITIVE_INFINITY, ScriptValues.plain("n", Double.POSITIVE_INFINITY));
        assertEquals(0, ScriptValues.plain("n", -0.0));
        assertTrue(Double.isNaN((Double) ScriptValues.plain("n", Double.NaN)));
        assertEquals(7L, ScriptValues.plain("n", 7L));
    }

    @Test
    @DisplayName("表と一覧は中身までコピーし、undefined は値が無いのと同じ")
    void nestedValuesAreCopied() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("price", 2.0);
        row.put("name", new StringBuilder("Bread"));
        row.put("none", Undefined.INSTANCE);
        Map<String, Object> plain = new LinkedHashMap<>();
        plain.put("price", 2);
        plain.put("name", "Bread");
        plain.put("none", null);
        assertEquals(List.of(plain, 1), ScriptValues.plain("goods", Arrays.asList(row, 1.0)));
        assertEquals(Arrays.asList("a", null), ScriptValues.plain("array", new Object[] {"a", null}));
        assertArrayEquals(new int[] {1, 2}, (int[]) ScriptValues.plain("ints", new int[] {1, 2}));
        assertNull(ScriptValues.plain("gone", null));
    }

    @Test
    @DisplayName("ページに出せない値は、鍵の名前つきで断る。自分を含む表で、サーバーを止めない")
    void whatCannotBeShownIsRefusedByName() {
        String said = assertThrows(IllegalArgumentException.class, () -> ScriptValues.plain("goods", List.of(Map.of("made", new Thread())))).getMessage();
        assertTrue(said.contains("'goods[0].made' is a Thread"), said);
        List<Object> itself = new ArrayList<>();
        itself.add(itself);
        said = assertThrows(IllegalArgumentException.class, () -> ScriptValues.plain("itself", itself)).getMessage();
        assertTrue(said.contains("contains itself"), said);
    }
}
