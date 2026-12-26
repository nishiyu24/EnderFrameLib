package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PartTest {
    @Test
    void 窓の画素と縦横の比は画面に占める割合から決まる() {
        assertEquals(720, Part.ALL.pixels(720));
        assertEquals(16 / 9f, Part.ALL.aspect(1280, 720), 1e-6f);
        assertEquals(504, new Part(0, 0, 0.7, 0.7).pixels(720));
        assertEquals(16 / 9f, new Part(0, 0, 0.7, 0.7).aspect(1280, 720), 1e-6f);
        assertEquals(1, new Part(0, 0, 0.5, 0.5).aspect(1000, 1000), 1e-6f);
        assertEquals(2, new Part(0, 0, 1, 0.5).aspect(1000, 1000), 1e-6f);
    }

    @Test
    void 画面が最小化されていても割り切れる値を返す() {
        assertEquals(1, new Part(0, 0, 0.7, 0.7).pixels(0));
        assertEquals(1, Part.ALL.aspect(0, 0), 1e-6f);
    }

    @Test
    void 窓の幅の画素も割合から決まる() {
        assertEquals(1280, Part.ALL.across(1280));
        assertEquals(896, new Part(0.15, 0.15, 0.7, 0.7).across(1280));
        assertEquals(1, new Part(0, 0, 0.7, 0.7).across(0));
    }
}
