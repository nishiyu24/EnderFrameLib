package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 追跡表示の、出すエンティティと値の選び方（EF3-3・EF3-12）。 */
class TrackerRendererTest {

    @AfterEach
    void close() {
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
    }

    private static void page(String id, String html) {
        ClientWebManager.initOrBindSession(id, html, null, 100, 100, false);
        SessionTesting.step(ClientWebManager.getSession(id));
    }

    @Test
    @DisplayName("近い順に上限まで。同じくらいの距離なら、もう板を出している方を残す")
    void theNearestAreChosen() {
        List<Integer> distances = List.of(90, 10, 50, 40, 60);
        assertEquals(List.of(10, 40, 50), TrackerRenderer.nearest(distances, d -> d, d -> false, 3));
        assertEquals(List.of(10, 40, 60), TrackerRenderer.nearest(distances, d -> d, Set.of(60)::contains, 3));
        assertEquals(List.of(10, 40, 50), TrackerRenderer.nearest(distances, d -> d, Set.of(90)::contains, 3), "ずっと近いものが来たら譲る");
        assertEquals(List.of(10, 40, 50, 60, 90), TrackerRenderer.nearest(distances, d -> d, d -> false, 9));
    }

    @Test
    @DisplayName("種類の違う追跡表示が 2 つあれば、どちらの分も頼む。同じ種類は広い方の範囲で 1 つにまとめる")
    void everyKindIsAskedFor() {
        page("a", "<div data-tracker data-tracker-type='player' data-tracker-radius='10' data-tracker-require-nbt='Health'>{{name}}</div>");
        page("b", "<div data-tracker data-tracker-type='Animal' data-tracker-radius='40' data-tracker-require-nbt='nbt.Age, Health'>{{name}}</div>");
        page("c", "<div data-tracker data-tracker-type='animal' data-tracker-radius='20' data-tracker-require-nbt='Color'>{{name}}</div>");
        page("d", "<div data-tracker>{{name}}</div>");
        assertEquals(new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(TrackedKind.PLAYER, 10, List.of("Health")),
                new EntitiesAround(TrackedKind.ANIMAL, 40, List.of("Age", "Health", "Color")))), WebHudRenderer.wanted(List.of("a", "b", "c", "d")));
    }

    @Test
    @DisplayName("見えていないページの分は頼まない")
    void hiddenPagesAskForNothing() {
        page("hud", "<div data-hud data-hud-require-nbt='Health'>{{name}}</div>");
        page("screen", "<div data-hud data-hud-require-nbt='Energy'>{{name}}</div><div data-tracker data-tracker-require-nbt='Age'>{{name}}</div>");
        assertEquals(new WatchEntitiesC2SPacket(List.of("Health"), List.of()), WebHudRenderer.wanted(List.of("hud")));
        assertEquals(WatchEntitiesC2SPacket.NOTHING, WebHudRenderer.wanted(List.of()));
    }

    @Test
    @DisplayName("効果の残り時間は秒。使わない雛形には渡さないので、毎 tick の書き直しにならない")
    void effectTimesAreInSeconds() {
        assertEquals("{\"id\":\"minecraft:poison\",\"amplifier\":1,\"duration\":7}", HudValues.effect("minecraft:poison", 1, 121).toString());
        assertEquals("{\"id\":\"minecraft:glowing\",\"amplifier\":0,\"duration\":-1}", HudValues.effect("minecraft:glowing", 0, -1).toString());
        assertEquals("{\"id\":\"minecraft:poison\",\"amplifier\":1}", HudValues.effect("minecraft:poison", 1, null).toString());
    }
}
