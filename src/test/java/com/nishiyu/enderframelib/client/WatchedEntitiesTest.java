package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーに頼んだ実体の値。サーバーは変わったものだけを送る（EF2-10・EF3-3）。 */
class WatchedEntitiesTest {
    private final List<WatchEntitiesC2SPacket> sent = new ArrayList<>();
    private java.util.function.Consumer<WatchEntitiesC2SPacket> before;

    @BeforeEach
    void open() {
        before = WatchedEntities.sender;
        WatchedEntities.sender = sent::add;
    }

    @AfterEach
    void clean() {
        WatchedEntities.leaveWorld();
        WatchedEntities.sender = before;
    }

    private static void receive(boolean fresh, Map<String, String> target, Map<Integer, Map<String, String>> entities) {
        WatchedEntities.receive(new EntityValuesS2CPacket(fresh, Optional.ofNullable(target), entities));
    }

    @Test
    @DisplayName("実体の値だけが届いても、照準の値は消えない。届いた実体だけが変わり、空で届いた実体だけが消える")
    void onlyWhatArrivesChanges() {
        receive(true, Map.of("Health", "20"), Map.of(7, Map.of("Health", "5"), 8, Map.of("Health", "6")));
        receive(false, null, Map.of(7, Map.of("Health", "4")));
        assertEquals(Map.of("Health", "20"), WatchedEntities.target());
        assertEquals(Map.of("Health", "4"), WatchedEntities.of(7));
        assertEquals(Map.of("Health", "6"), WatchedEntities.of(8));

        receive(false, null, Map.of(8, Map.of()));
        assertEquals(Map.of(), WatchedEntities.of(8));
        assertEquals(Map.of("Health", "4"), WatchedEntities.of(7));

        receive(false, Map.of(), Map.of());
        assertEquals(Map.of(), WatchedEntities.target());
        receive(true, null, Map.of(9, Map.of("Health", "1")));
        assertEquals(Map.of(), WatchedEntities.of(7), "頼みが替わった後の初めの 1 回は、前の値を全て捨てる");
    }

    @Test
    @DisplayName("同じ頼みは 1 度だけ送り、ワールドを離れた後は頼み直す")
    void theSameRequestIsSentOnce() {
        WatchEntitiesC2SPacket cows = new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(TrackedKind.ANIMAL, 24, List.of("Age"))));
        WatchedEntities.want(WatchEntitiesC2SPacket.NOTHING);
        WatchedEntities.want(cows);
        WatchedEntities.want(cows);
        assertEquals(List.of(cows), sent);

        receive(true, null, Map.of(7, Map.of("Age", "0")));
        WatchedEntities.want(WatchEntitiesC2SPacket.NOTHING);
        assertEquals(Map.of(), WatchedEntities.of(7), "頼むのをやめたら、古い値を残さない");
        WatchedEntities.want(cows);
        WatchedEntities.leaveWorld();
        WatchedEntities.want(cows);
        assertEquals(List.of(cows, WatchEntitiesC2SPacket.NOTHING, cows, cows), sent);
    }
}
