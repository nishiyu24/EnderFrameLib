package com.nishiyu.enderframelib.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 購読の流れの数の上限。 */
class ServerPubSubManagerTest {
    private static final int MOST = 256;

    @BeforeEach
    @AfterEach
    void clear() { ServerPubSubManager.clearAll(); }

    private static void publish(String channel) { ServerPubSubManager.publish(channel, Map.of("a", 1)); }

    /** 次の時刻になるまで待つ（最後に出した時刻は、ミリ秒で比べる）。 */
    private static void nextMoment() {
        long now = System.currentTimeMillis();
        while (System.currentTimeMillis() == now) Thread.onSpinWait();
    }

    @Test
    @DisplayName("チャンネルが上限に達したら、最も長く publish されていないものから追い出す")
    void theChannelPublishedLongestAgoGoesFirst() {
        publish("mymod:first");
        publish("mymod:second");
        nextMoment();
        for (int i = 2; i < MOST; i++) publish("mymod:c" + i);
        publish("mymod:first"); // もう一度出したので、2 番目が最も古い
        assertEquals(MOST, ServerPubSubManager.channelCount());
        publish("mymod:new");
        Set<String> names = ServerPubSubManager.channelNames();
        assertEquals(MOST, names.size());
        assertFalse(names.contains("mymod:second"));
        assertTrue(names.contains("mymod:first") && names.contains("mymod:new"));
    }
}
