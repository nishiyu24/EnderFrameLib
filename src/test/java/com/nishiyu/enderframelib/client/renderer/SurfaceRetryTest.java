package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 描けない面を毎フレーム作り直さないこと（EF1-10）。 */
class SurfaceRetryTest {

    private static final double FRAME = 1000 / 60.0;

    @Test
    @DisplayName("描けない面を 60 fps で 60 秒見続けても、試すのは 8 回まで")
    void attemptsBackOff() {
        SurfaceRetry retry = new SurfaceRetry();
        int attempts = 0, reports = 0;
        for (double now = 0; now < 60_000; now += FRAME) {
            if (!retry.due("doc1", now)) continue;
            attempts++;
            if (retry.failed("doc1", now, new IllegalStateException("no GL"))) reports++;
        }
        assertTrue(attempts >= 6 && attempts <= 8, "試した回数 " + attempts); // 0・0.5・1.5・3.5・7.5・15.5・31.5 秒
        assertEquals(1, reports, "同じ理由は 1 度だけ記録する");
    }

    @Test
    @DisplayName("間は 30 秒より空かず、文書が替わればすぐ試す")
    void retriesAtOnceWhenTheSubjectChanges() {
        SurfaceRetry retry = new SurfaceRetry();
        double now = 0;
        for (int i = 0; i < 20; i++) {
            assertTrue(retry.failed("doc1", now, new RuntimeException("r" + i)), "違う理由は記録する");
            now += SurfaceRetry.MAX_DELAY_MS;
            assertTrue(retry.due("doc1", now));
        }
        retry.failed("doc1", now, new RuntimeException("x"));
        assertFalse(retry.due("doc1", now + FRAME));
        assertTrue(retry.due("doc2", now + FRAME));
        assertTrue(retry.failed("doc2", now, new RuntimeException("x")));
        assertFalse(retry.due("doc2", now + SurfaceRetry.FIRST_DELAY_MS - 1));
        assertTrue(retry.due("doc2", now + SurfaceRetry.FIRST_DELAY_MS), "間は初めから数え直す");
    }
}
