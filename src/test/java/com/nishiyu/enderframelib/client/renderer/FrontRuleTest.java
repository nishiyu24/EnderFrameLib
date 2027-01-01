package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.HudOptions;
import org.junit.jupiter.api.Test;

/** HUD のページを、画面の手前に出すかの決まり（EF14-3）。サーバーのページは、プレイヤーの画面を塞ぎ続けられない。 */
class FrontRuleTest {
    private static final HudOptions FRONT = HudOptions.front();
    private static final long LIMIT = FrontRule.SERVER_LIMIT_MS;
    private final FrontRule rule = new FrontRule();
    private final Object chest = "chest", other = "other", menu = "menu", options = "options";

    @Test
    void onlyAPageMadeForItIsInFrontAndOnlyOfAScreen() {
        rule.frame(null, false, 0);
        assertFalse(rule.inFront(FRONT, false), "画面が無ければ、ふつうの HUD の所に描く");
        rule.frame(chest, false, 10);
        assertTrue(rule.inFront(FRONT, false));
        assertTrue(rule.inFront(FRONT, true));
        assertFalse(rule.inFront(HudOptions.DEFAULT, false));
        assertFalse(rule.inFront(HudOptions.DEFAULT.forSeconds(5), true));
    }

    @Test
    void aPageOfTheServerGoesBehindAfterAWhile() {
        rule.frame(chest, false, 1000);
        rule.frame(chest, false, 1000 + LIMIT - 1);
        assertTrue(rule.inFront(FRONT, true));
        rule.frame(chest, false, 1000 + LIMIT);
        assertFalse(rule.inFront(FRONT, true), "1 つの画面の手前に、時間の上限より長くいる");
        assertTrue(rule.inFront(FRONT, false), "入れた MOD のページは、切らない");
        rule.frame(other, false, 1100 + LIMIT);
        assertTrue(rule.inFront(FRONT, true), "次の画面では、また手前に出る");
    }

    /** 切断・設定・キー割り当ては、サーバーが何を送っても見える。 */
    @Test
    void aPageOfTheServerIsNeverInFrontOfTheGameMenu() {
        rule.frame(menu, true, 0);
        assertFalse(rule.inFront(FRONT, true));
        assertTrue(rule.inFront(FRONT, false));
        rule.frame(options, false, 50);
        assertFalse(rule.inFront(FRONT, true), "メニューから開いた設定の画面を塞ぐ");
        rule.frame(menu, true, 90);
        rule.frame(null, false, 100);
        rule.frame(options, false, 150);
        assertTrue(rule.inFront(FRONT, true), "メニューを閉じた後の画面は、メニューの続きではない");
    }
}
