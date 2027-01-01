package com.nishiyu.enderframelib.dom.control;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 色の選択の計算（EF15-1）。 */
class PickedColorTest {

    @Test
    @DisplayName("16 進から読んだ色は、同じ 16 進に戻る")
    void hexRoundTrip() {
        for (int r = 0; r < 256; r += 15) for (int g = 0; g < 256; g += 15) for (int b = 0; b < 256; b += 15) {
            String hex = String.format("#%02x%02x%02x", r, g, b);
            assertEquals(hex, PickedColor.parse(hex).hex());
        }
        assertEquals("#ffaa00", PickedColor.parse(" FFAA00 ").hex());
        for (String wrong : new String[] {"", "#", "#12", "#80c", "#12345", "red", "#gggggg", "#1234567"}) assertNull(PickedColor.parse(wrong), wrong);
    }

    @Test
    @DisplayName("黒にしてから明るくしても、元の色合いに戻る")
    void blackKeepsTheHue() {
        PickedColor blue = PickedColor.parse("#3c44aa"), black = blue.with(blue.saturation(), 0);
        assertEquals("#000000", black.hex());
        assertEquals("#3c44aa", black.become(PickedColor.parse("#000000")).with(blue.saturation(), blue.brightness()).hex());
    }
}
