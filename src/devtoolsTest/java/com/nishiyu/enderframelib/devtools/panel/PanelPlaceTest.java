package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** パネルの幅と場所（EF13-12）。 */
class PanelPlaceTest {
    @Test
    @DisplayName("窓の 37% を 380〜590 px の間で使い、小さい窓でもページに半分を残す")
    void takesAShareOfTheWindow() {
        assertEquals(590, PanelPlace.width(1920, 0));
        assertEquals(590, PanelPlace.width(1600, 0));
        assertEquals(555, PanelPlace.width(1500, 0));
        assertEquals(380, PanelPlace.width(854, 0));
        assertEquals(320, PanelPlace.width(640, 0));
    }

    @Test
    @DisplayName("使う人が決めた幅は、パネルが読める幅と、ページに残す幅の間に収める")
    void keepsTheChosenWidthInside() {
        assertEquals(700, PanelPlace.width(1920, 700));
        assertEquals(280, PanelPlace.width(1920, 10));
        assertEquals(1680, PanelPlace.width(1920, 5000));
        assertEquals(200, PanelPlace.width(400, 5000));
    }

    @Test
    @DisplayName("OS の拡大率が違っても、パネルは窓の右の端まで届く。GUI の 1 単位が何画素でも、点が合う")
    void reachesTheRightEdge() {
        for (double gui : new double[]{1, 2, 3, 4}) for (float density : new float[]{1, 1.25f, 1.5f, 2}) {
            PanelPlace at = PanelPlace.of(1920, 1080, density, 0, 1 / gui, 1 / gui);
            assertEquals(1920, at.left() + at.width() * density, 1.01 * density, "density " + density);
            double edge = at.left() / gui;
            assertEquals(edge, at.edge(), 1e-9);
            assertEquals(at.width(), at.pageX(1920 / gui), 1.01);
            assertEquals(at.height(), at.pageY(1080 / gui), 1.01);
            assertTrue(at.over(edge));
            assertFalse(at.over(edge - 1 / gui));
            assertTrue(at.grip(edge));
            assertEquals(at.width() + 100, at.widthTo(edge - 100 * density / gui), 1);
        }
    }
}
