package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ページに書いてある相対の名前は、ページのファイルから見る（EF11-1）。 */
class PageNamesTest {
    private static final String AT = "mymod:enderframe_ui/shop/main.html";

    @Test
    @DisplayName("ブラウザで開いたときと同じファイルを指す")
    void relativeToThePage() {
        assertEquals("mymod:enderframe_ui/shop/shop.css", PageNames.from(AT, "shop.css"));
        assertEquals("mymod:enderframe_ui/shop/img/a.png", PageNames.from(AT, " ./img//a.png "));
        assertEquals("mymod:enderframe_ui/a.png", PageNames.from(AT, "../a.png"));
        assertEquals("mymod:a.png", PageNames.from(AT, "/a.png"));
        assertEquals("mymod:enderframe_ui/shop/shop.css", PageNames.from(AT, "shop.css?v=2#x"));
        assertEquals("pages:style.css", PageNames.from("pages:shop.html", "style.css"));
    }

    @Test
    @DisplayName("名前空間や https: の付いた名前、ファイルでないページの名前、外へ出る名前は、書いてあるまま")
    void otherNamesStay() {
        for (String name : new String[]{"othermod:a.css", "https://example.com/a.png", "//example.com/a.png", "data:image/png;base64,AA==", "item:minecraft:diamond", "#mask", "",
                "../../../a.css", "../../../../../x"}) {
            assertEquals(name, PageNames.from(AT, name));
        }
        assertEquals("shop.css", PageNames.from(null, "shop.css"));
    }
}
