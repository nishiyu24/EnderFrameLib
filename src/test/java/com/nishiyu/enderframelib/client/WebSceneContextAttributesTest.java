package com.nishiyu.enderframelib.client;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code <mc-scene>} の場面の指定は、エンジンが描く項目に載せた要素の属性のコピー（{@code <mc-scene>} のレンダラーの枠の属性。M6f-7F）から MOD が読む。
 * 以前はコアの部品の生成器が {@code slice-y} を {@code data-slice-y} へコピーし直して項目の属性の表へ入れていた（属性の名前を MOD だけが知る形にした）。
 */
class WebSceneContextAttributesTest {

    @Test
    @org.junit.jupiter.api.DisplayName("自動で回る場面の向きは、ページの時刻だけで決まる（同じ時刻のページは、いつ描いても同じ。EF13-4）")
    void autoRotateFollowsTheClockOfThePage() throws InterruptedException {
        WebSceneContext scene = new WebSceneContext();
        Map<String, String> rotating = Map.of("auto-rotate", "true");
        float start = scene.shown(rotating, 100, 100, 0).yaw();
        Thread.sleep(20); // PC の時計は進む
        assertEquals(start, scene.shown(rotating, 100, 100, 0).yaw());
        assertEquals(start + 20, scene.shown(rotating, 100, 100, 1000).yaw(), 1e-3);
        assertEquals(start, scene.shown(rotating, 100, 100, 36_000).yaw(), 1e-3, "長く動いたページでも、向きが粗くならない");
        assertEquals(start, scene.shown(Map.of("auto-rotate", "false"), 100, 100, 1000).yaw());
    }

    @Test
    void sliceYPrefersTheShortAttributeAndFallsBackToTheDataAttribute() {
        WebSceneContext both = new WebSceneContext();
        both.syncFromHtmlAttributes(Map.of("slice-y", "3", "data-slice-y", "9"));
        assertEquals(3, both.getMaxVisibleY(), "slice-y が data-slice-y より強い（以前のコピーし直しと同じ）");

        WebSceneContext data = new WebSceneContext();
        data.syncFromHtmlAttributes(Map.of("data-slice-y", " 7 "));
        assertEquals(7, data.getMaxVisibleY());

        WebSceneContext bad = new WebSceneContext();
        bad.syncFromHtmlAttributes(Map.of("slice-y", "x"));
        assertEquals(Integer.MAX_VALUE, bad.getMaxVisibleY(), "読めない値は切らない");

        WebSceneContext none = new WebSceneContext();
        none.syncFromHtmlAttributes(Map.of());
        none.syncFromHtmlAttributes(null);
        assertEquals(Integer.MAX_VALUE, none.getMaxVisibleY());
    }
}
