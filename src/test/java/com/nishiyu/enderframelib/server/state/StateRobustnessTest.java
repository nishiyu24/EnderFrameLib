package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.StateNbtConverter;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 利用者の MOD が入れた値のせいでサーバーが止まらないこと（EF1-1）と、誰も見ていない間の変更も保存に回ること（EF1-8）。 */
class StateRobustnessTest {

    @BeforeEach
    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    private static Object roundTrip(Object value) {
        CompoundTag tag = new CompoundTag();
        StateNbtConverter.putValue(tag, "v", value);
        return StateNbtConverter.fromTag(tag.get("v"));
    }

    @Test
    @DisplayName("整数と小数の混ざった一覧は、広い方の型にそろって往復する")
    void mixedNumbersWiden() {
        assertEquals(List.of(1.0, 2.5), roundTrip(List.of(1, 2.5)));
        assertEquals(List.of(1L, 5_000_000_000L), roundTrip(List.of(1, 5_000_000_000L)));
        assertEquals(List.of(1.0, 2.0), roundTrip(List.of(1, 2f)), "int と float は、どちらも崩れない double");
        assertEquals(List.of(1, 2), roundTrip(List.of(1, 2)), "そろっている一覧は型を変えない");
    }

    @Test
    @DisplayName("数以外が混ざった一覧も、要素の型のまま往復する")
    void mixedKindsKeepTheirTypes() {
        List<Object> rows = List.of(1, "two", 3.5, Map.of("name", "iron"), List.of(1, "x"));
        assertEquals(rows, roundTrip(rows));
        // 包みと同じ形（空の名前だけの表）が元からあっても取り違えない
        List<Object> lookalike = List.of(Map.of("", 1), Map.of("", "a", "b", 2));
        assertEquals(lookalike, roundTrip(lookalike));
        assertEquals(List.of(1, 2), roundTrip(Arrays.asList(1, null, 2)), "null は今までどおり落とす");
    }

    @Test
    @DisplayName("混ざった一覧を入れても tick が落ちず、差分が届く")
    void tickSurvivesAMixedList() {
        List<CustomPacketPayload> sent = new ArrayList<>();
        UIStateImpl state = (UIStateImpl) UIStateManager.createState("mymod:t", "inst:mixed");
        state.setPacketSender((p, packet) -> sent.add(packet));
        state.addViewer(TestServerPlayerHelper.createMockPlayer("Alice"));
        state.set("rows", List.of(1, 2.5));
        assertDoesNotThrow(UIStateManager::tickAll);
        StateDeltaS2CPacket delta = (StateDeltaS2CPacket) sent.get(sent.size() - 1);
        assertEquals(List.of(1.0, 2.5), StateNbtConverter.fromTag(delta.deltas().get("rows")));
    }

    @Test
    @DisplayName("書けない値を持つ状態があっても、その鍵だけを飛ばし、ほかの鍵とほかの状態は届く")
    void oneBrokenValueDoesNotStopTheOthers() {
        List<StateDeltaS2CPacket> sent = new ArrayList<>();
        for (String id : List.of("inst:a", "inst:b", "inst:c")) {
            UIStateImpl state = (UIStateImpl) UIStateManager.createState("mymod:t", id);
            state.setPacketSender((p, packet) -> {
                if (packet instanceof StateDeltaS2CPacket d) sent.add(d);
            });
            state.addViewer(TestServerPlayerHelper.createMockPlayer("Alice"));
            state.set("ok", 1);
        }
        UIStateManager.findState("inst:b").set("bad", new AbstractList<>() {
            @Override
            public Object get(int index) {
                throw new IllegalStateException("the mod's list is broken");
            }

            @Override
            public int size() {
                return 1;
            }
        });
        List<Object> cyclic = new ArrayList<>();
        cyclic.add(cyclic); // 自分を含む一覧はスタックがあふれる（Error）
        UIStateManager.findState("inst:c").set("cyclic", cyclic);

        assertDoesNotThrow(UIStateManager::tickAll);
        assertEquals(3, sent.size(), "3 つとも届く");
        for (StateDeltaS2CPacket d : sent) assertEquals(1, d.deltas().getInt("ok"), d.instanceId());
        assertFalse(sent.stream().anyMatch(d -> d.deltas().contains("bad") || d.deltas().contains("cyclic")));
        // 保存（ブロックエンティティの NBT）も、書けない鍵だけを飛ばす
        CompoundTag saved = assertDoesNotThrow(() -> UIStateManager.findState("inst:b").toCompoundTag());
        assertTrue(saved.contains("ok") && !saved.contains("bad"));
    }

    /** 以前は前の値と同じ物なので「変わっていない」と判定し、例外も警告も無く送らなかった（EF6-4）。 */
    @Test
    @DisplayName("同じ一覧・表に足してから入れ直した値が届く")
    void mutatedCollectionsAreSentAgain() {
        List<StateDeltaS2CPacket> sent = new ArrayList<>();
        UIStateImpl state = (UIStateImpl) UIStateManager.createState("mymod:t", "inst:mutable");
        state.setPacketSender((p, packet) -> {
            if (packet instanceof StateDeltaS2CPacket d) sent.add(d);
        });
        state.addViewer(TestServerPlayerHelper.createMockPlayer("Alice"));
        List<Object> rows = new ArrayList<>(List.of("a"));
        Map<String, Object> row = new java.util.HashMap<>(Map.of("rows", rows));
        state.set("list", rows).set("map", row);
        UIStateManager.tickAll();

        rows.add("b");
        assertEquals(List.of("a"), state.get("list"), "入れた後の書き換えは、入れ直すまで値に入らない");
        state.set("list", rows).set("map", row);
        UIStateManager.tickAll();
        assertEquals(2, sent.size());
        assertEquals(List.of("a", "b"), StateNbtConverter.fromTag(sent.get(1).deltas().get("list")));
        assertEquals(Map.of("rows", List.of("a", "b")), StateNbtConverter.fromTag(sent.get(1).deltas().get("map")));
        state.set("list", rows);
        UIStateManager.tickAll();
        assertEquals(2, sent.size(), "変わっていなければ送らない");
        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class, () -> ((List<Object>) state.get("list", List.class)).add("c"),
                "取り出した一覧の書き換えは黙って捨てずに断る");
    }

    @Test
    @DisplayName("閲覧者がいなくても、変わったら持ち主へ保存が要ると伝える（tick に 1 度）")
    void ownerIsMarkedForSavingWithoutViewers() {
        BlockEntity be = TestBlockEntityHelper.createMockBlockEntity(new BlockPos(1, 2, 3));
        UIStateImpl state = (UIStateImpl) UIStateManager.getOrCreateBlockEntityState("mymod:t", be);
        UIStateManager.tickAll();
        assertEquals(0, TestBlockEntityHelper.changesOf(be), "変わっていなければ伝えない");
        state.set("progress", 1).set("energy", 2);
        UIStateManager.tickAll();
        assertEquals(1, TestBlockEntityHelper.changesOf(be));
        UIStateManager.tickAll();
        assertEquals(1, TestBlockEntityHelper.changesOf(be));
    }
}
