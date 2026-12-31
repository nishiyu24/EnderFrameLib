package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 場面 G の回数と量（EF0-1。{@code docs/MOD_IMPROVEMENT_PLAN.md}）: 閲覧者 40 人のページで、毎 tick 50 個の値を変える。 */
class StateTrafficTest {
    private static final int VIEWERS = 40, VALUES = 50, TICKS = 20, LIMIT = 25 * 1024;

    @BeforeEach
    @AfterEach
    void clean() { EnderFrameServerState.clearAll(); }

    @Test
    @DisplayName("1 人に 1 tick 1 パケット、1 秒 25 KB まで")
    void fiftyValuesForFortyViewers() {
        UIStateImpl state = (UIStateImpl) UIStateManager.createState("mymod:busy", "block:1,2,3");
        SentPackets sent = SentPackets.of(state);
        change(state, 0);
        List<ServerPlayer> viewers = new ArrayList<>();
        for (int i = 0; i < VIEWERS; i++) {
            viewers.add(TestServerPlayerHelper.createMockPlayer("Viewer" + i));
            state.addViewer(viewers.get(i));
        }
        sent.clear();
        for (int tick = 1; tick <= TICKS; tick++) {
            change(state, tick);
            state.flush();
            state.flush(); // 変わっていなければ、もう送らない
        }
        for (ServerPlayer viewer : viewers) {
            List<StateDeltaS2CPacket> deltas = sent.deltasTo(viewer);
            assertEquals(TICKS, deltas.size());
            int bytes = deltas.stream().mapToInt(StateTrafficTest::size).sum();
            assertTrue(bytes <= LIMIT, bytes + " バイト/秒");
        }
        assertEquals(VIEWERS * TICKS, sent.count(), "差分のほかには何も送らない");
    }

    /** 整数 25・小数 20・短い文字 5 の全てを変える。 */
    private static void change(UIStateImpl state, int tick) {
        for (int i = 0; i < VALUES; i++) {
            String key = "machine_value_" + i;
            if (i < 25) state.set(key, i * 1000 + tick);
            else if (i < 45) state.set(key, i + tick / 20.0);
            else state.set(key, "running " + tick);
        }
    }

    private static int size(StateDeltaS2CPacket packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            StateDeltaS2CPacket.STREAM_CODEC.encode(buf, packet);
            return buf.readableBytes();
        } finally {
            buf.release();
        }
    }
}
