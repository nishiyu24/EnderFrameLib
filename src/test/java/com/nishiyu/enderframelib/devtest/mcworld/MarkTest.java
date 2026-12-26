package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MarkTest {
    private static final Mark.Box BOX = new Mark.Box(10, 20, 30, 40);

    @Test
    void 四角形の重なりと切り抜き() {
        assertTrue(BOX.meets(new Mark.Box(39, 59, 5, 5)));
        assertFalse(BOX.meets(new Mark.Box(40, 20, 5, 5)), "辺が接するだけなら重ならない");
        assertEquals(new Mark.Box(20, 20, 20, 10), BOX.cut(new Mark.Box(20, 0, 100, 30)));
        assertNull(BOX.cut(new Mark.Box(40, 20, 5, 5)));
        assertTrue(BOX.within(BOX));
        assertFalse(BOX.within(new Mark.Box(11, 20, 100, 100)));
    }

    @Test
    void 塗りは画素の場所をCSSの長さに直して書く() {
        Mark.Fill f = new Mark.Fill(BOX, 0x80123456, 0x80123456, Mark.Mix.OVER);
        assertEquals("div", f.tag());
        assertEquals("left:10px;top:20px;width:30px;height:40px;background:#12345680;", f.style(1));
        assertEquals("left:5px;top:10px;width:15px;height:20px;background:#12345680;", f.style(0.5f));
        assertEquals("left:3.333px;top:6.667px;width:10px;height:13.333px;background:#12345680;", f.style(1 / 3f));
    }

    @Test
    void 色と不透明さが両方変わるグラデーションだけ間を刻む() {
        assertEquals("linear-gradient(#000000ff,#ffffffff)", gradient(0xFF000000, 0xFFFFFFFF));
        assertEquals("linear-gradient(#10101000,#101010ff)", gradient(0x00101010, 0xFF101010));
        assertEquals(9, gradient(0x00000000, 0xFFFFFFFF).split("#").length - 1);
        assertEquals(0x80808080, Mark.between(0, 0xFFFFFFFF, 0.5f));
        assertEquals(0xFF010203, Mark.between(0xFF010203, 0x00FFFFFF, 0));
    }

    private static String gradient(int from, int to) {
        String s = new Mark.Fill(BOX, from, to, Mark.Mix.OVER).style(1);
        return s.substring(s.indexOf("linear"), s.length() - 1);
    }

    @Test
    void 絵は混ぜ方と不透明さと切り抜きを書く() {
        assertEquals("left:10px;top:20px;width:30px;height:40px;", new Mark.Image(BOX, "mcgui:1", 1, Mark.Mix.OVER, null).style(1));
        assertEquals("left:10px;top:20px;width:30px;height:40px;opacity:0.5;mix-blend-mode:exclusion;clip-path:inset(5px 20px 0px 0px);",
                new Mark.Image(BOX, "mcgui:1", 0.5f, Mark.Mix.INVERT, new Mark.Box(0, 25, 20, 100)).style(1));
    }

    @Test
    void 文字は大きさと影と書体を書く() {
        assertEquals("left:10px;top:20px;font-size:18px;color:#ffffffff;text-shadow:2px 2px #3f3f3fff;", new Mark.Text(new Mark.Box(10, 20, 50, 18), "あ", Mark.Text.PLAIN, -1, 2, null).style(1));
        assertEquals("left:10px;top:20px;font-size:18px;color:#404040ff;font-family:'minecraft:alt';", new Mark.Text(new Mark.Box(10, 20, 50, 18), "あ", "minecraft:alt", 0xFF404040, 0, null).style(1));
    }

    @Test
    void 照準より下の物は照準と同じ紙へ順のまま移す() {
        Mark totem = image("mcgui:1", Mark.Mix.OVER), cross = image("mcgui:2", Mark.Mix.INVERT), hearts = image("mcgui:3", Mark.Mix.OVER);
        assertEquals(new InnerGui.Drawn(List.of(totem, cross), List.of(hearts), List.of()), InnerGui.Drawn.of(List.of(totem, cross, hearts), List.of()));
        assertEquals(new InnerGui.Drawn(List.of(), List.of(totem, hearts), List.of(cross)), InnerGui.Drawn.of(List.of(totem, hearts), List.of(cross)), "照準が無ければ移さない");
    }

    private static Mark image(String src, Mark.Mix mix) { return new Mark.Image(BOX, src, 1, mix, null); }

    @Test
    void 読み戻した画素の直し方() {
        assertEquals(0, Stamps.divided(0x00123456));
        assertEquals(0xFF123456, Stamps.divided(0xFF123456));
        assertEquals(0x80FF8000, Stamps.divided(0x80804000), "掛かった不透明さを割り戻す");
        assertEquals(0x80FFFFFF, Stamps.divided(0x80FFFFFF), "はみ出さない");
        assertEquals(0x40000000, Stamps.shade(0xFF402010), "一番濃い色を不透明さにする");
    }
}
