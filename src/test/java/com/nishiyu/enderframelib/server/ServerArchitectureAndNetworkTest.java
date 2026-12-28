package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.EnderFrameScriptingBridge;
import com.nishiyu.enderframelib.client.ClientPubSubManager;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * サーバーとネットワークに、同じことの持ち主を 2 つ作らない（S11・EF8-2）: UI の登録簿は 1 つで、閲覧者・持ち主は状態が自分で持つ。
 */
public class ServerArchitectureAndNetworkTest {

    @BeforeEach
    void setUp() {
        UIStateManager.clearAll();
        ClientPubSubManager.clearAll();
    }

    @AfterEach
    void tearDown() {
        UIStateManager.clearAll();
        ClientPubSubManager.clearAll();
    }

    @Test
    @DisplayName("UI の登録簿は 1 つで、属性ごとの並行した static マップを持たない（S11）")
    void theRegistryIsASingleMap() {
        long maps = Arrays.stream(UIStateManager.class.getDeclaredFields())
                .filter(f -> Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())).count();
        assertEquals(1, maps, "閲覧者・持ち主・頁は UIStateImpl が持つ");
    }

    @Test
    @DisplayName("EnderFrameScriptingBridge は static マップ等の状態を持たない（S11）")
    void testScriptingBridgeHasNoStaticMaps() {
        for (Field field : EnderFrameScriptingBridge.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && Map.class.isAssignableFrom(field.getType())) {
                fail("EnderFrameScriptingBridge が状態マップを持っています: " + field.getName());
            }
        }
    }
}
