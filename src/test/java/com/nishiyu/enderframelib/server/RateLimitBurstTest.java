package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーが詰まった後に同じ瞬間に処理される操作（EF1-7）。以前は 2 つ目から黙って捨て、文字とその後のクリックが失われた。 */
class RateLimitBurstTest {

    private static final long T0 = 1_000_000L;
    private final List<String> got = new ArrayList<>();
    private ServerPlayer player;

    @BeforeEach
    void open() {
        EnderFrameServerState.clearAll();
        player = TestServerPlayerHelper.createMockPlayer("Alice");
        var state = UIStateManager.createState("mymod:form", "inst:form");
        state.addViewer(player);
        state.onAction("name", (p, payload) -> got.add("name=" + payload.getString("Value")));
        state.onAction("note", (p, payload) -> got.add("note=" + payload.getString("Value")));
        state.onAction("send", (p, payload) -> got.add("send"));
    }

    @AfterEach
    void clean() {
        EnderFrameServerState.clearAll();
    }

    private void input(String field, String value, long now) {
        CompoundTag tag = new CompoundTag();
        tag.putString("ElementId", field);
        tag.putString("EventName", "oninput");
        tag.putString("Value", value);
        ServerPayloadHandler.uiAction(player, new UiActionC2SPacket("inst:form", field, tag), now);
    }

    private void click(long now) {
        CompoundTag tag = new CompoundTag();
        tag.putString("ElementId", "b");
        tag.putString("EventName", "onclick");
        ServerPayloadHandler.uiAction(player, new UiActionC2SPacket("inst:form", "send", tag), now);
    }

    @Test
    @DisplayName("1 秒ぶんの操作が同じ瞬間に届いても、全て順に届く")
    void aBacklogIsNotDropped() {
        for (int i = 1; i <= 20; i++) input("name", "x".repeat(i), T0);
        click(T0);
        assertEquals(21, got.size());
        assertEquals("name=" + "x".repeat(20), got.get(19));
        assertEquals("send", got.get(20));
        assertEquals(0, PlayerRateLimiter.droppedCount());
    }

    @Test
    @DisplayName("上限を超えても、欄ごとの最後の値は後で必ず届く")
    void theLastValueAlwaysArrives() {
        for (int i = 0; i < 200; i++) {
            input("name", "n" + i, T0);
            input("note", "m" + i, T0);
        }
        assertTrue(got.size() < 40, "上限は効いている: " + got.size());
        PlayerRateLimiter.runWaiting(T0 + 5_000);
        assertEquals(List.of("name=n199", "note=m199"), got.subList(got.size() - 2, got.size()));
        int n = got.size();
        PlayerRateLimiter.runWaiting(T0 + 10_000);
        assertEquals(n, got.size(), "2 度は届かない");
    }

    @Test
    @DisplayName("待っている値は、後のクリックより先に届く")
    void waitingValuesGoBeforeALaterClick() {
        for (int i = 0; i < 100; i++) input("name", "n" + i, T0);
        got.clear();
        click(T0 + 1_000);
        assertEquals(List.of("name=n99", "send"), got);
    }

    @Test
    @DisplayName("クリックの連打は長い平均で今までの上限に収まり、捨てた数が分かる")
    void clicksAreStillLimited() {
        for (int i = 0; i < 1000; i++) click(T0 + i); // 1 秒に 1,000 回
        assertTrue(got.size() <= 34 + 1000 / 30 + 1, "受けた回数 " + got.size());
        assertEquals(1000 - got.size(), PlayerRateLimiter.droppedCount());
        assertTrue(EnderFrameServerState.describeState().contains("droppedActions=" + (1000 - got.size())));
    }

    @Test
    @DisplayName("欄の名前を変え続けても、待つ値は増え続けない")
    void waitingValuesAreBounded() {
        for (int i = 0; i < 500; i++) input("name", "v", T0); // 使い切る
        got.clear();
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < 500; i++) {
            tag = tag.copy();
            tag.putString("ElementId", "e" + i);
            tag.putString("EventName", "oninput");
            tag.putString("Value", "v");
            ServerPayloadHandler.uiAction(player, new UiActionC2SPacket("inst:form", "note", tag), T0);
        }
        PlayerRateLimiter.runWaiting(T0 + 60_000);
        assertTrue(got.size() <= 16, "待っていた値 " + got.size());
    }
}
