package com.nishiyu.enderframelib.dom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import java.util.Map;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** アイテム・液体の画像の名前（M6f-7D・EF11-2）。{@code title} は、エンジンの標準のツールチップで出る。 */
class ImageTitlesTest {
    private static final Map<String, String> NAMES = Map.of("item:minecraft:diamond", "Diamond", "item:minecraft:emerald", "Emerald", "fluid:minecraft:water", "Water");

    /** 画面が、アイテムのツールチップを自分で出しているか。 */
    private boolean tipped;
    private ImageTitles titles;

    private void page(String body, BiConsumer<Document, View> check) {
        try (View v = BulixEngine.html("<html><body>" + body + "</body></html>").size(200, 100).manualTime().build()) {
            v.frame(0, true);
            Document doc = v.window().getDocument();
            titles = ImageTitles.attach(doc, NAMES::get, src -> tipped && src.startsWith("item:"));
            check.accept(doc, v);
        }
    }

    @Test
    @DisplayName("名前の分かる画像に付ける。作者の title と、名前の無い画像には触らない")
    void itemImagesGetTheirNameAsTitleUnlessTheAuthorWroteOne() {
        page("<img id=a src='item:minecraft:diamond'><img id=b src='item:minecraft:diamond' title='' alt='mine'>"
                + "<img id=c src='fluid:minecraft:water'><img id=d src='item:unknown:x'><img id=e src='pic.png'>", (doc, v) -> {
            assertEquals("Diamond", doc.getElementById("a").getAttribute("title"));
            assertEquals("Diamond", doc.getElementById("a").getAttribute("alt"));
            assertEquals("", doc.getElementById("b").getAttribute("title"), "作者の title（空を含む）は残す");
            assertEquals("mine", doc.getElementById("b").getAttribute("alt"));
            assertEquals("Water", doc.getElementById("c").getAttribute("title"));
            assertFalse(doc.getElementById("d").hasAttribute("title"), "名前の無いアイテムには付けない");
            assertFalse(doc.getElementById("e").hasAttribute("title"));
        });
    }

    @Test
    @DisplayName("アイテムのツールチップを画面が出す間は、title を付けない（名前は alt に残る）。画面が閉じれば付け直す")
    void aScreenShowsItsOwnTooltip() {
        tipped = true;
        page("<img id=a src='item:minecraft:diamond'><img id=c src='fluid:minecraft:water'><img id=b title='mine' src='item:minecraft:diamond'>", (doc, v) -> {
            Element a = doc.getElementById("a");
            assertFalse(a.hasAttribute("title"));
            assertEquals("Diamond", a.getAttribute("alt"));
            assertEquals("Water", doc.getElementById("c").getAttribute("title"));
            tipped = false;
            titles.again();
            assertEquals("Diamond", a.getAttribute("title"));
            tipped = true;
            titles.again();
            assertFalse(a.hasAttribute("title"));
            assertEquals("mine", doc.getElementById("b").getAttribute("title"));
        });
    }

    @Test
    @DisplayName("後から足した画像にも付け、src が替わると、付けた名前も替わる")
    void imagesAddedOrChangedLaterAreNamedToo() {
        page("<div id=box></div><img id=x src='pic.png'><img id=y src='item:minecraft:diamond'><img id=z title='mine' src='item:minecraft:diamond'>", (doc, v) -> {
            Element img = doc.createElement("img"), wrap = doc.createElement("span");
            img.setAttribute("src", "item:minecraft:diamond");
            wrap.appendChild(img);
            doc.getElementById("box").appendChild(wrap);
            doc.getElementById("x").setAttribute("src", "fluid:minecraft:water");
            for (String id : new String[] {"y", "z"}) doc.getElementById(id).setAttribute("src", "item:minecraft:emerald");
            v.frame(16, true); // MutationObserver の知らせはフレームの初めのマイクロタスクで届く
            assertEquals("Diamond", img.getAttribute("title"), "足した部分木の中の画像");
            assertEquals("Water", doc.getElementById("x").getAttribute("title"), "src を替えた画像");
            assertEquals("Emerald", doc.getElementById("y").getAttribute("title"), "アイテムが替わった画像");
            assertEquals("mine", doc.getElementById("z").getAttribute("title"));

            doc.getElementById("y").setAttribute("src", "item:unknown:x");
            v.frame(32, true);
            assertFalse(doc.getElementById("y").hasAttribute("title"), "名前の分からないアイテムに、前のアイテムの名前を残さない");
            assertFalse(doc.getElementById("y").hasAttribute("alt"));
        });
    }
}
