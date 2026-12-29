package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.nishiyu.enderframelib.network.Traffic;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code /ef debug server} の文（EF0-2）。 */
class DebugCommandsTest {
    @BeforeEach
    @AfterEach
    void clean() { EnderFrameServerState.clearAll(); }

    @Test
    @DisplayName("状態・見ている人・送った量を出し、値の中身は出さない")
    void theStatesAndTheTraffic() {
        UIStateImpl state = (UIStateImpl) UIStateManager.createState("mymod:crusher", "block:1,2,3");
        SentPackets.of(state);
        state.set("password", "hunter2");
        state.addViewer(TestServerPlayerHelper.createMockPlayer("Alice"));
        String report = DebugCommands.report(Map.of("state_delta", new Traffic.Sent(4, 2048)), 1.25);
        assertEquals(String.join("\n", "EnderFrameLib server: tick 1.3 ms, 1 state(s), 0 with a page, 1 viewer(s), 0 action(s) dropped", "sent state_delta  4 packet(s)  2.0 KB",
                "block:1,2,3  template mymod:crusher  viewers 1"), report);
        assertFalse(report.contains("hunter2"));
    }
}
