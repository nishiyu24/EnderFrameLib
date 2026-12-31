package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.devtest.mcworld.GuiView.Place;
import org.junit.jupiter.api.Test;

/** 中の窓の場所を、ページの長さから画面の画素に直す計算。 */
class PlaceTest {
    @Test
    void ページが画面より1px広くても画素の大きさは変わらない() {
        // 1280 画素の画面で GUI が 3 倍なら、ページの幅は 427 目盛り × 3 = 1281px
        assertEquals(new Place(0, 0, 1280, 720), Place.of(0, 0, 1281, 720, 1, 1280, 720));
        assertEquals(896, Place.of(192.15, 86.4, 896.7, 504, 1, 1280, 720).width());
        assertEquals(504, Place.of(192.15, 86.4, 896.7, 504, 1, 1280, 720).height());
    }

    @Test
    void 拡大率のある画面では画素に直す() {
        assertEquals(new Place(192, 87, 1344, 756), Place.of(128, 58, 896, 504, 1.5, 1920, 1080));
        assertEquals(new Place(0, 0, 1, 1), Place.of(0, 0, 0, 0, 1, 0, 0));
    }

    @Test
    void マウスは画素の境目へ寄せた左上から数える() {
        Place p = Place.of(192.6, 86.4, 896, 504, 1, 1280, 720);
        assertEquals(0, p.x(193));
        assertEquals(0, p.y(86));
        assertTrue(p.has(0, 0));
        assertTrue(p.has(895.5, 503.5));
        assertFalse(p.has(896, 0));
        assertFalse(p.has(-0.5, 0));
    }
}
