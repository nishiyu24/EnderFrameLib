package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** パネルの幅と場所（EF13-12）。 */
class PanelPlaceTest {
    @Test
    @DisplayName("窓の 3 割を 380〜560 px の間で使い、小さい窓でも頁に半分を残す")
    void takesAShareOfTheWindow() {
        assertEquals(560, PanelPlace.width(1920, 0));
        assertEquals(450, PanelPlace.width(1500, 0));
        assertEquals(380, PanelPlace.width(854, 0));
        assertEquals(320, PanelPlace.width(640, 0));
    }

    @Test
    @DisplayName("使う人が決めた幅は、パネルが読める幅と、頁に残す幅の間に収める")
    void keepsTheChosenWidthInside() {
        assertEquals(700, PanelPlace.width(1920, 700));
        assertEquals(280, PanelPlace.width(1920, 10));
        assertEquals(1680, PanelPlace.width(1920, 5000));
        assertEquals(200, PanelPlace.width(400, 5000));
    }

    @Test
    @DisplayName("GUI の倍率と OS の拡大率が違っても、パネルは窓の右の端まで届き、点が合う")
    void reachesTheRightEdge() {
        for (double gui : new double[]{1, 2, 3, 4}) for (float density : new float[]{1, 1.5f, 2}) {
            int guiWidth = (int) Math.ceil(1920 / gui), guiHeight = (int) Math.ceil(1080 / gui);
            PanelPlace at = PanelPlace.of(guiWidth, guiHeight, gui, density, 0);
            assertEquals(guiWidth, at.left() + at.width() * at.scale(), 1.01 * at.scale(), "gui " + gui + " density " + density);
            assertEquals(at.width(), at.pageX(guiWidth), 1.01);
            assertTrue(at.over(at.left()));
            assertFalse(at.over(at.left() - 1));
            assertTrue(at.grip(at.left()));
            assertEquals(at.width() + 100, at.widthTo(at.left() - 100 * at.scale()), 1);
        }
    }
}
