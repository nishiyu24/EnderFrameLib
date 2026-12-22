package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 品物・液体の画像の名前のツールチップ（M6f-7D でエンジン独自の {@code data-tooltip} と MOD の描いた画像の部品からの名前引きをやめ、画像に
 * {@code title} を付けてエンジンの標準のツールチップで出す）。
 */
class ImageTitlesTest {

    private static final Map<String, String> NAMES = Map.of("item:minecraft:diamond", "Diamond", "fluid:minecraft:water", "Water");

    @Test
    void itemImagesGetTheirNameAsTitleUnlessTheAuthorWroteOne() {
        try (View v = BulixEngine.html("<html><body><img id=a src='item:minecraft:diamond'><img id=b src='item:minecraft:diamond' title=''>"
                + "<img id=c src='fluid:minecraft:water'><img id=d src='item:unknown:x'><img id=e src='pic.png'></body></html>")
                .size(200, 100).manualTime().build()) {
            v.frame(0, true);
            Document doc = v.window().getDocument();
            ImageTitles.attach(doc, NAMES::get);
            assertEquals("Diamond", doc.getElementById("a").getAttribute("title"));
            assertEquals("", doc.getElementById("b").getAttribute("title"), "作者の title（空を含む）は残す");
            assertEquals("Water", doc.getElementById("c").getAttribute("title"));
            assertFalse(doc.getElementById("d").hasAttribute("title"), "名前の無い品物には付けない");
            assertFalse(doc.getElementById("e").hasAttribute("title"));
        }
    }

    @Test
    void imagesAddedOrChangedLaterAreNamedToo() {
        try (View v = BulixEngine.html("<html><body><div id=box></div><img id=x src='pic.png'></body></html>")
                .size(200, 100).manualTime().build()) {
            v.frame(0, true);
            Document doc = v.window().getDocument();
            ImageTitles.attach(doc, NAMES::get);
            Element img = doc.createElement("img");
            img.setAttribute("src", "item:minecraft:diamond");
            Element wrap = doc.createElement("span");
            wrap.appendChild(img);
            doc.getElementById("box").appendChild(wrap);
            doc.getElementById("x").setAttribute("src", "fluid:minecraft:water");
            v.frame(16, true); // MutationObserver の知らせはフレームの初めのマイクロタスクで届く
            assertEquals("Diamond", img.getAttribute("title"), "足した部分木の中の画像");
            assertEquals("Water", doc.getElementById("x").getAttribute("title"), "src を替えた画像");
        }
    }
}
