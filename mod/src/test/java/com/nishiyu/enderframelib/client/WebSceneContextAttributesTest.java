package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.paint.model.HostSceneContent;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code <mc-scene>} の場面の指定は、エンジンが描く項目に載せた要素の属性の写し（{@link HostSceneContent}。M9-3B ②）から MOD が読む。
 * 以前はコアの部品の生成器が {@code slice-y} を {@code data-slice-y} へ写し直して項目の属性の表へ入れていた（属性の名前を MOD だけが知る形にした）。
 */
class WebSceneContextAttributesTest {

    @Test
    void sliceYPrefersTheShortAttributeAndFallsBackToTheDataAttribute() {
        WebSceneContext both = new WebSceneContext();
        both.syncFromHtmlAttributes(new HostSceneContent(Map.of("slice-y", "3", "data-slice-y", "9")));
        assertEquals(3, both.getMaxVisibleY(), "slice-y が data-slice-y より強い（以前の写し直しと同じ）");

        WebSceneContext data = new WebSceneContext();
        data.syncFromHtmlAttributes(new HostSceneContent(Map.of("data-slice-y", " 7 ")));
        assertEquals(7, data.getMaxVisibleY());

        WebSceneContext bad = new WebSceneContext();
        bad.syncFromHtmlAttributes(new HostSceneContent(Map.of("slice-y", "x")));
        assertEquals(Integer.MAX_VALUE, bad.getMaxVisibleY(), "読めない値は切らない");

        WebSceneContext none = new WebSceneContext();
        none.syncFromHtmlAttributes(new HostSceneContent(Map.of()));
        none.syncFromHtmlAttributes(null);
        assertEquals(Integer.MAX_VALUE, none.getMaxVisibleY());
    }
}
