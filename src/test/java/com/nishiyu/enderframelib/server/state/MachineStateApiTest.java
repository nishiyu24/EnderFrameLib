package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * フェーズ H3: 機械向け高水準 API のテスト。
 * EnderFrameAPI.stateOf / open(Ui.template()) / open(Ui.template().at()) の動作を検証。
 */
public class MachineStateApiTest {

    private final Map<ServerPlayer, List<CustomPacketPayload>> sentPackets = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        EnderFrameServerState.init(new com.nishiyu.enderframelib.loader.ServerEvents(), NoCommands.none());
        EnderFrameServerState.clearAll();
        sentPackets.clear();
    }

    @AfterEach
    void tearDown() {
        EnderFrameServerState.clearAll();
        sentPackets.clear();
    }

    private List<CustomPacketPayload> getPackets(ServerPlayer player) {
        return sentPackets.computeIfAbsent(player, k -> Collections.synchronizedList(new ArrayList<>()));
    }

    @Test
    @DisplayName("stateOf: BlockEntity のディメンションと座標から決まる instanceId で UIState が取得・作成されること")
    void testCreateBlockEntityState() {
        EnderFrameAPI api = EnderFrameAPI.get();
        BlockPos posA = new BlockPos(100, 64, 200);
        BlockEntity beA = TestBlockEntityHelper.createMockBlockEntity(posA);

        String templateId = "mymod:crusher";
        UIState stateA = api.stateOf(beA, templateId);

        assertNotNull(stateA, "UIState が生成されること");
        assertEquals(templateId, stateA.templateId(), "templateId が一致すること");
        assertEquals("block:minecraft:overworld/100,64,200", stateA.instanceId(), "instanceId がディメンションと座標から決まること");

        // 状態を設定
        stateA.set("energy", 10000);
        assertEquals(10000, stateA.getInt("energy", 0));

        // 同一 BlockEntity で再度取得した場合、既存の UIState インスタンスおよび値が保持されること
        UIState stateA2 = api.stateOf(beA, templateId);
        assertSame(stateA, stateA2, "同一 BlockEntity の場合は同じ UIState が返ること");
        assertEquals(10000, stateA2.getInt("energy", 0), "設定済みの状態値が維持されていること");

        // 異なる座標の BlockEntity の場合は別インスタンスとなり干渉しないこと
        BlockPos posB = new BlockPos(105, 64, 200);
        BlockEntity beB = TestBlockEntityHelper.createMockBlockEntity(posB);
        UIState stateB = api.stateOf(beB, templateId);

        assertNotSame(stateA, stateB, "別座標の BlockEntity は別インスタンスとなること");
        assertEquals("block:minecraft:overworld/105,64,200", stateB.instanceId());
        assertNull(stateB.get("energy"), "別インスタンスの状態値は独立していること");
    }

    @Test
    @DisplayName("stateOf: 別のディメンションの同じ座標は別の状態になること")
    void sameCoordinatesInAnotherDimensionAreAnotherState() {
        EnderFrameAPI api = EnderFrameAPI.get();
        BlockPos pos = new BlockPos(100, 64, 200);
        UIState overworld = api.stateOf(TestBlockEntityHelper.createMockBlockEntity(Level.OVERWORLD, pos), "mymod:crusher");
        overworld.set("energy", 10000);
        UIState nether = api.stateOf(TestBlockEntityHelper.createMockBlockEntity(Level.NETHER, pos), "mymod:crusher");

        assertNotSame(overworld, nether);
        assertEquals("block:minecraft:the_nether/100,64,200", nether.instanceId());
        assertNull(nether.get("energy"), "先に開いた機械の値が見えないこと");
    }

    @Test
    @DisplayName("stateOf: 引数が null の場合に例外を送出すること")
    void testCreateBlockEntityStateNullChecks() {
        EnderFrameAPI api = EnderFrameAPI.get();
        BlockEntity be = TestBlockEntityHelper.createMockBlockEntity(new BlockPos(0, 0, 0));

        assertThrows(RuntimeException.class, () -> api.stateOf((net.minecraft.world.level.block.entity.BlockEntity) null, "mymod:crusher"));
        assertThrows(RuntimeException.class, () -> api.stateOf(be, null));
    }

    @Test
    @DisplayName("open(Ui.template()): プレイヤーが viewer に追加され初期状態パケットが送信されること")
    void testOpenUi() {
        EnderFrameAPI api = EnderFrameAPI.get();
        String templateId = "mymod:generator";
        String instanceId = "block:10,20,30";

        UIState state = UIStateManager.createState(templateId, instanceId);
        ((UIStateImpl) state).setPacketSender((player, packet) -> getPackets(player).add(packet));
        state.set("power", 500);

        ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Alice");

        api.open(player, Ui.template(templateId).instance(instanceId).state(state));

        assertTrue(state.viewers().contains(player), "プレイヤーが viewer に追加されていること");

        List<CustomPacketPayload> packets = getPackets(player);
        assertEquals(1, packets.size(), "OpenUiS2CPacket が 1 件送信されていること");
        assertTrue(packets.get(0) instanceof OpenUiS2CPacket);

        OpenUiS2CPacket openPkt = (OpenUiS2CPacket) packets.get(0);
        assertEquals(templateId, openPkt.page().templateId());
        assertEquals(instanceId, openPkt.instanceId());
        assertEquals(500, openPkt.initialState().getInt("power"));
    }

    @Test
    @DisplayName("open(Ui.template().at()): BlockEntity 経由で open(Ui.template()) が実行されパケット配信と差分同期が行われること")
    void testOpenBlockEntityUiAndFlush() {
        EnderFrameAPI api = EnderFrameAPI.get();
        BlockPos pos = new BlockPos(12, 64, 48);
        BlockEntity be = TestBlockEntityHelper.createMockBlockEntity(pos);
        String templateId = "mymod:smelter";

        UIState state = api.stateOf(be, templateId);
        ((UIStateImpl) state).setPacketSender((player, packet) -> getPackets(player).add(packet));
        state.set("temperature", 200);

        ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Bob");

        // open(Ui.template().at()) の呼び出し
        api.open(player, Ui.template(templateId).at(be).state(state));

        assertTrue(state.viewers().contains(player));
        assertEquals(1, getPackets(player).size());

        OpenUiS2CPacket openPkt = (OpenUiS2CPacket) getPackets(player).get(0);
        assertEquals("block:minecraft:overworld/12,64,48", openPkt.instanceId());
        assertEquals(200, openPkt.initialState().getInt("temperature"));

        // 稼働中の状態更新と flush
        state.set("temperature", 350);
        state.set("progress", 0.45);
        state.flush();

        assertEquals(2, getPackets(player).size());
        assertTrue(getPackets(player).get(1) instanceof StateDeltaS2CPacket);

        StateDeltaS2CPacket deltaPkt = (StateDeltaS2CPacket) getPackets(player).get(1);
        assertEquals("block:minecraft:overworld/12,64,48", deltaPkt.instanceId());
        assertEquals(350, deltaPkt.deltas().getInt("temperature"));
        assertEquals(0.45, deltaPkt.deltas().getDouble("progress"), 0.0001);
    }
}
