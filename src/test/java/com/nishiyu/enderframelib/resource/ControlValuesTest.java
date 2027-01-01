package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** ページの部品が、ページの値として運べること（EF15-1）。 */
class ControlValuesTest {
    private static final List<PageControl> ALL = List.of(PageControl.colorPicker("input[type=color]"), PageControl.menu(".row:not(.a, .b)", "#menu"),
            PageControl.tooltip("#a > b", ".tip"), PageControl.window("#bag", ".title"));

    @Test
    @DisplayName("値にして読むと、同じ部品に戻る。ほかの値は混ざらない")
    void roundTrip() {
        Map<String, String> values = new HashMap<>(Map.of("title", "Shop", "@entity:guard", "0 0 1 still"));
        for (PageControl each : ALL) values.put(ControlValues.key(each), ControlValues.text(each));
        assertEquals(ALL, ControlValues.read(values));
    }

    @Test
    @DisplayName("読めない値は、無いものとする")
    void brokenValues() {
        assertEquals(List.of(), ControlValues.read(Map.of("@control:", "", "@control:window:", ".a", "@control:menu:.row", " ", "@control:later:.a", ".b", "@control:tooltip:" + "a".repeat(201), ".b")));
        assertThrows(IllegalArgumentException.class, () -> PageControl.window("", ".title"));
        assertThrows(IllegalArgumentException.class, () -> PageControl.menu(".row", null));
        assertThrows(IllegalArgumentException.class, () -> PageControl.colorPicker("a".repeat(201)));
    }

    @Test
    @DisplayName("サーバーの値として入り、同じ要素への同じ種類は後の方になり、外せば消える")
    void onTheServer() {
        UIStateImpl state = (UIStateImpl) UIStateManager.getOrCreateState("mymod:panel", "mymod:controls");
        state.addControl(PageControl.menu(".row", "#old")).addControl(PageControl.menu(".row", "#menu"));
        assertEquals("#menu", state.get(ControlValues.key(PageControl.menu(".row", "#menu"))));
        state.removeControl(PageControl.menu(".row", "#any"));
        assertNull(state.get(ControlValues.key(PageControl.menu(".row", "#menu"))));
    }
}
