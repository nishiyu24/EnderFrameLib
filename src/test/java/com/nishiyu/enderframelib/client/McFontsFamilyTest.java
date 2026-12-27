package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minecraft の書体の名前の判定と、ビューの書体の口（{@link McHostFont}。M6f-7F）が答える名前。 */
class McFontsFamilyTest {

    @Test
    @DisplayName("minecraft の書体名と資源の場所の形は Minecraft の書体、システムの書体名は違う")
    void minecraftFamilies() {
        for (String name : new String[]{"minecraft:default", "minecraft:uniform", "minecraft:alt", "pixel", "uniform", "alt", "enchant", "minecraft", "mymod:runes"}) {
            assertTrue(McFonts.names(name), name);
        }
        assertFalse(McFonts.names("arial"));
        assertFalse(McFonts.names(":x"), "名前空間の無い形は資源の場所でない");
    }

    @Test
    void theHostFontAnswersOnlyMinecraftNamesAndIsSharedPerName() {
        assertNotNull(McHostFont.of("Minecraft"), "大文字小文字を区別しない");
        assertSame(McHostFont.of("minecraft"), McHostFont.of("MINECRAFT"), "同じ名前は同じ書体（字の送り幅の表を共有）");
        assertSame(McHostFont.of("minecraft"), McHostFont.of("minecraft:default"), "別の名前でも、同じ書体なら表は 1 つ");
        assertNull(McHostFont.of("sans-serif"), "ほかの名前はエンジンの書体へ回す");
        assertNull(McHostFont.of(null));
        var f = McHostFont.of("minecraft");
        assertTrue(f.unitsPerEm() == 9f && f.ascent() == 7f && f.descent() == 2f, "Minecraft の字の単位");
    }
}
