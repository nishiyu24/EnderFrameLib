package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 場面の絵を覚えておく鍵（EF13-4）。 */
class McContentKeyTest {
    @Test
    @DisplayName("同じ ID で開き直した頁の場面は、閉じた頁の絵を使わない")
    void aReopenedPageDoesNotShowTheOldScene() {
        McContent closed = new McContent("quarry"), reopened = new McContent("quarry");
        assertEquals(closed.sceneKey("pit"), closed.sceneKey("pit"));
        assertNotEquals(closed.sceneKey("pit"), reopened.sceneKey("pit"));
    }
}
