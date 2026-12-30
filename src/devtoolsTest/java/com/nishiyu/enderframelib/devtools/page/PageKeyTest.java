package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.bulixengine.host.KeyMods;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 名前で書いたキー（EF13-4）。 */
class PageKeyTest {
    @Test
    @DisplayName("名前と、一緒に押すキーを読む")
    void readsNames() {
        assertEquals(new PageKey("Enter", "Enter", 0), PageKey.of("enter"));
        assertEquals(new PageKey("a", "KeyA", 0), PageKey.of("a"));
        assertEquals(new PageKey("Z", "KeyZ", KeyMods.CONTROL | KeyMods.SHIFT), PageKey.of("Ctrl+Shift+z"));
        assertEquals("", PageKey.of("Ctrl+a").typed(), "文字は入らない");
        assertEquals("7", PageKey.of("7").typed());
        assertEquals(" ", PageKey.of("Space").typed());
    }

    @Test
    @DisplayName("知らない名前は断る")
    void refusesOtherNames() {
        for (String written : List.of("", "+", "Entr", "Hyper+a", "あ")) assertThrows(IllegalArgumentException.class, () -> PageKey.of(written), written);
    }
}
