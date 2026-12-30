package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.HostStageTimes.Stage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minecraft の側の段の時間（{@code /ef dev profile} の表の元）。 */
class HostStageTimesTest {

    @Test
    @DisplayName("ゲームに 1 つの計測器が、全ての段を数え、消せる")
    void theTimerOfTheGameCountsEveryStage() {
        HostStageTimes times = HostStageTimes.GAME;
        times.reset();
        times.enable(true);
        try {
            for (Stage stage : Stage.values()) times.record(stage, 2_000_000);
            for (Stage stage : Stage.values()) {
                assertEquals(2_000_000, times.totalNanos(stage), stage.name());
                assertTrue(times.report().contains(stage.label), times.report());
            }
        } finally {
            times.enable(false);
            times.reset();
        }
        assertEquals("", times.report());
    }
}
