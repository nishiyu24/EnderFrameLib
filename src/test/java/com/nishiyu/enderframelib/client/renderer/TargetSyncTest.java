package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 照準と追跡の差分（{@code ar_sync}）。サーバーは変わった鍵だけを送り、無くなった鍵は null で送る（EF2-10）。 */
class TargetSyncTest {

    @AfterEach
    void clean() {
        WebHudRenderer.leaveWorld();
    }

    private static Map<String, Object> removed(String key) {
        Map<String, Object> map = new HashMap<>();
        map.put(key, null);
        return map;
    }

    @Test
    @DisplayName("追跡のデータだけが届いても、照準の情報は消えない。どちらも null で届いたときだけ、その方だけが消える")
    void aTrackerOnlyUpdateKeepsTheTarget() {
        WebHudRenderer.applyTargetSync(Map.of("target", Map.of("Health", 20)));
        WebHudRenderer.applyTargetSync(Map.of("tracker_data", Map.of("7", Map.of("Health", 5))));
        assertEquals("20", WebHudRenderer.syncedTarget().get("Health").getAsString());
        assertEquals(1, WebHudRenderer.syncedTrackerCount());

        WebHudRenderer.applyTargetSync(removed("tracker_data"));
        assertEquals(0, WebHudRenderer.syncedTrackerCount());
        assertEquals("20", WebHudRenderer.syncedTarget().get("Health").getAsString(), "追跡が空になっても照準は残る");

        WebHudRenderer.applyTargetSync(removed("target"));
        assertNull(WebHudRenderer.syncedTarget());
    }
}
