package com.nishiyu.enderframelib.dom.control;

import io.github.bulixengine.web.DOMRect;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 部品を置く所の計算（EF15-1）。 */
class PlacementTest {

    @Test
    @DisplayName("点から開くものは、入らない向きだけ反対へ開く")
    void opensAwayFromTheEdge() {
        assertEquals(new Placement(10, 20), Placement.at(10, 20, 50, 60, 400, 300));
        assertEquals(new Placement(330, 20), Placement.at(380, 20, 50, 60, 400, 300));
        assertEquals(new Placement(10, 230), Placement.at(10, 290, 50, 60, 400, 300));
    }

    @Test
    @DisplayName("どちらへ開いても入らなければ、ページの端に寄せる。ページより大きければ、左上から")
    void fallsBackToTheEdge() {
        assertEquals(new Placement(40, 0), Placement.at(50, 0, 60, 10, 100, 100));
        assertEquals(new Placement(0, 0), Placement.at(50, 50, 120, 130, 100, 100));
    }

    @Test
    @DisplayName("要素の下に置き、入らなければ上、どちらも入らなければ広い方")
    void standsBesideTheElement() {
        assertEquals(new Placement(20, 54), Placement.beside(new DOMRect(20, 30, 40, 20), 4, 80, 60, 400, 300));
        assertEquals(new Placement(320, 186), Placement.beside(new DOMRect(350, 250, 40, 20), 4, 80, 60, 400, 300));
        assertEquals(new Placement(0, 0), Placement.beside(new DOMRect(0, 70, 40, 20), 4, 40, 95, 400, 100)); // 上が広い
        assertEquals(new Placement(0, 5), Placement.beside(new DOMRect(0, 10, 40, 20), 4, 40, 95, 400, 100)); // 下が広い
    }

    @Test
    @DisplayName("ページより大きい窓は、どの端も見える所まで動かせる")
    void largerThanThePage() {
        assertEquals(0, Placement.within(30, 150, 100));
        assertEquals(-20, Placement.within(-20, 150, 100));
        assertEquals(-50, Placement.within(-80, 150, 100));
        assertEquals(60, Placement.within(90, 40, 100));
    }
}
