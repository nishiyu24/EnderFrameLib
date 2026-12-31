package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** CSS の値の中の、色を書いた所（EF13-9）。 */
class CssColorsTest {
    @Test
    @DisplayName("名前・#・関数の色を探す。url と引用符の中や、似た語は拾わない")
    void findsColors() {
        assertEquals("red", CssColors.first("1px solid red"));
        assertEquals("#fff", CssColors.first("#fff"));
        assertEquals("#A0b1C2d3", CssColors.first("0 0 4px #A0b1C2d3, 0 0 1px #000"));
        assertEquals("rgba(1, 2, 3, .5)", CssColors.first("linear-gradient(to right, rgba(1, 2, 3, .5), blue)"));
        assertEquals("hsl(10deg 20% 30% / 50%)", CssColors.first("hsl(10deg 20% 30% / 50%)"));
        assertEquals("Tan", CssColors.first("Tan"));
        for (String none : new String[] {"", "1px", "none", "var(--red)", "url(red.png)", "url('#fff')", "\"red\"", "#ggg", "#12345", "infrared", "red-hot", "tan(1deg)", "auto"}) assertEquals("", CssColors.first(none), none);
    }

    @Test
    @DisplayName("色がいくつもあれば、カーソルのある所の色")
    void prefersTheCaret() {
        String value = "linear-gradient(red, #00f)";
        assertEquals(new ColorSpan(16, 19), CssColors.find(value, 0));
        assertEquals(new ColorSpan(21, 25), CssColors.find(value, 23));
        assertEquals(new ColorSpan(21, 25), CssColors.find(value, 25));
    }
}
