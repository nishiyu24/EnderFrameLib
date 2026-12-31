package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 場面の絵を覚えておく鍵（EF13-4・EF13-13）。 */
class McContentKeyTest {
    @Test
    @DisplayName("同じ ID で開き直したページの場面は、閉じたページの絵を使わない")
    void aReopenedPageDoesNotShowTheOldScene() {
        McContent closed = new McContent("quarry"), reopened = new McContent("quarry");
        assertEquals(closed.sceneKey("pit"), closed.sceneKey("pit"));
        assertNotEquals(closed.sceneKey("pit"), reopened.sceneKey("pit"));
    }

    @Test
    @DisplayName("止めて撮った絵を、画面で回っている場面に出さない")
    void aStillPictureIsKeptApart() {
        McContent page = new McContent("quarry");
        Object turning = page.sceneKey("pit");
        McDrawing.still(true);
        try {
            assertNotEquals(turning, page.sceneKey("pit"));
            assertEquals(0, McDrawing.now());
        } finally {
            McDrawing.still(false);
        }
        assertEquals(turning, page.sceneKey("pit"));
    }
}
