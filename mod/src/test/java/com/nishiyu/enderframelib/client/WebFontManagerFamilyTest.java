package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minecraft の書体の名前の判定（以前は :core の FontFaceRules が持っていた表。M6a-3）。 */
class WebFontManagerFamilyTest {

    @Test
    @DisplayName("minecraft の書体名と資源の場所の形は Minecraft の書体、システムの書体名は違う")
    void minecraftFamilies() {
        for (String name : new String[]{"minecraft:default", "minecraft:uniform", "minecraft:alt", "pixel", "uniform", "alt", "enchant", "minecraft", "mymod:runes"}) {
            assertTrue(WebFontManager.isMinecraftFamily(name), name);
        }
        assertFalse(WebFontManager.isMinecraftFamily("arial"));
        assertTrue(WebFontManager.prefersMinecraftFont("minecraft:default"));
    }
}
