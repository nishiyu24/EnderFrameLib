package com.nishiyu.enderframelib.kubejs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** スクリプトへ渡す操作（EF12-2）。 */
class PageActionTest {
    @Test
    @DisplayName("event.type は、ページのイベントの名前（click）。属性の名前（onclick）ではない")
    void theTypeIsTheEventOfThePage() {
        assertEquals("click", new PageAction(null, null, "buy", "3", "", "onclick").getType());
        assertEquals("change", new PageAction(null, null, "buy", "3", "", "change").getType());
    }
}
