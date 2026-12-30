package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * カスタムタグのマクロ展開が、DOM の部分木差し替えで同じ構造を作ることの確認。
 * （M6f-7T で公開の {@link McHostElements#documentParser()} と {@code web.Document} のみを使用）
 */
public class McTagMacrosTest {

    private static Document expanded(String html) {
        return McHostElements.documentParser().parseFromString(html, "text/html");
    }

    private static NodeList slots(Document doc) {
        return doc.querySelectorAll(".mc-slot");
    }

    @Test
    public void testSlotKeepsIndexClassStyleAndId() {
        Document doc = expanded("<mc-slot id=\"s1\" index=\"7\" class=\"big\" style=\"margin:2px\"></mc-slot>");
        Element slot = doc.getBody().getChildren().item(0);

        assertEquals("div", slot.getLocalName());
        assertEquals("s1", slot.getId());
        assertEquals("7", slot.getAttribute("data-slot"));
        assertTrue(slot.getClassList().contains("mc-slot"));
        assertTrue(slot.getClassList().contains("big"));
        assertEquals("margin:2px", slot.getAttribute("style"));
    }

    /** 部品の設定に使わない属性は、展開しても残る（ブラウザーのプレビューと同じ）。捨てると、{@code data-if} も {@code id} も黙って効かない。 */
    @Test
    public void attributesOfTheTagStayOnTheElement() {
        for (String tag : new String[]{"mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar", "mc-energy", "mc-tank"}) {
            Element root = expanded("<" + tag + " id='x' class='big' style='margin:2px' data-if='ready' title='a \"b\"' value='1' start='2' index='3' fluid='water'></" + tag + ">")
                    .getBody().getChildren().item(0);
            assertEquals("x", root.getId(), tag);
            assertTrue(root.getClassList().contains("big"), tag);
            assertTrue(root.getAttribute("style").endsWith("margin:2px"), tag);
            assertEquals("ready", root.getAttribute("data-if"), tag);
            assertEquals("a \"b\"", root.getAttribute("title"), tag);
        }
        Element bar = expanded("<mc-bar value='30' max='60' label='HP'></mc-bar>").getBody().getChildren().item(0);
        for (String setting : new String[]{"value", "max", "label"}) assertNull(bar.getAttribute(setting), setting + " は、部品の設定");
    }

    @Test
    public void testSlotFallsBackToSlotAttributeThenZero() {
        assertEquals("3", expanded("<mc-slot slot=\"3\"></mc-slot>").getBody().getChildren().item(0).getAttribute("data-slot"));
        assertEquals("0", expanded("<mc-slot></mc-slot>").getBody().getChildren().item(0).getAttribute("data-slot"));
    }

    @Test
    public void testSlotGridProducesRowsAndSequentialIndices() {
        Document doc = expanded("<mc-slot-grid cols=\"3\" rows=\"2\" start=\"10\" gap=\"4\"></mc-slot-grid>");
        Element container = doc.getBody().getChildren().item(0);

        assertEquals(2, container.getChildren().getLength(), "行数が合わない");
        assertTrue(container.getAttribute("style").contains("gap:4px"));

        NodeList all = slots(doc);
        assertEquals(6, all.getLength());
        for (int i = 0; i < all.getLength(); i++) {
            assertEquals(String.valueOf(10 + i), ((Element) all.item(i)).getAttribute("data-slot"));
        }
    }

    @Test
    public void testInventoryHasThirtySixSlotsWithHotbarLast() {
        Document doc = expanded("<mc-inventory start=\"9\"></mc-inventory>");
        NodeList all = slots(doc);

        assertEquals(36, all.getLength());
        assertEquals("9", ((Element) all.item(0)).getAttribute("data-slot"));
        assertEquals("35", ((Element) all.item(26)).getAttribute("data-slot"));
        assertEquals("36", ((Element) all.item(27)).getAttribute("data-slot"));
    }

    @Test
    public void testInventoryHotbarFirstReordersIndices() {
        Document doc = expanded("<mc-inventory start=\"0\" hotbar-first=\"true\"></mc-inventory>");
        NodeList all = slots(doc);

        assertEquals("9", ((Element) all.item(0)).getAttribute("data-slot"), "メイン領域は start+9 から");
        assertEquals("0", ((Element) all.item(27)).getAttribute("data-slot"), "ホットバーは start から");
    }

    @Test
    public void testBarProducesProgressAndLabel() {
        Document doc = expanded("<mc-bar value=\"30\" max=\"60\" color=\"#ff0000\" label=\"HP\"></mc-bar>");
        Element bar = doc.getBody().getChildren().item(0);

        assertTrue(bar.getClassList().contains("mc-bar"));
        Element progress = bar.getChildren().item(0);
        assertEquals("progress", progress.getLocalName());
        assertEquals("30", progress.getAttribute("value"));
        assertEquals("60", progress.getAttribute("max"));
        assertTrue(progress.getAttribute("style").contains("#ff0000"));

        Element label = bar.getChildren().item(1);
        assertEquals("span", label.getLocalName());
        assertEquals("HP", label.getTextContent());
    }

    @Test
    public void testBarWithoutLabelHasNoSpan() {
        Element bar = expanded("<mc-bar value=\"1\"></mc-bar>").getBody().getChildren().item(0);
        assertEquals(1, bar.getChildren().getLength());
    }

    @Test
    public void testNestedCustomTagsAndAngleBracketInAttributeValue() {
        Document doc = expanded(
                "<div><section><mc-slot index=\"1\" style=\"content:'a>b'\"></mc-slot></section></div>");

        NodeList all = slots(doc);
        assertEquals(1, all.getLength());
        Element slot = (Element) all.item(0);
        assertEquals("1", slot.getAttribute("data-slot"));
        assertNotNull(slot.getParentElement());
        assertEquals("section", slot.getParentElement().getLocalName());
    }

    @Test
    public void testExpansionIsStableAcrossReparse() {
        String html = "<div><mc-slot-grid cols=\"2\" rows=\"2\"></mc-slot-grid></div>";
        assertEquals(expanded(html).getBody().getOuterHTML(), expanded(html).getBody().getOuterHTML(),
                "同じ入力から同じ DOM（ID を含む）が得られない");
    }

    @Test
    public void testEnergyBarKeepsBindingsAndDefaultsLabel() {
        Document doc = expanded("<mc-energy value=\"{{energy}}\" max=\"{{cap}}\"></mc-energy>");
        Element bar = doc.getBody().getChildren().item(0);
        assertTrue(bar.getClassList().contains("mc-bar"));
        Element progress = doc.querySelector("progress");
        assertEquals("{{energy}}", progress.getAttribute("value"));
        assertTrue(progress.getAttribute("style").contains("#d62828"));
        assertEquals("{{energy}} / {{cap}} FE", doc.querySelector("span").getTextContent());
    }

    @Test
    public void testFluidBarColorFollowsFluidAndLabelCanBeHidden() {
        Document doc = expanded("<mc-tank value=\"5\" max=\"10\" fluid=\"minecraft:lava\" label=\"none\"></mc-tank>");
        Element progress = doc.querySelector("progress");
        assertTrue(progress.getAttribute("style").contains("#ff7a00"));
        assertEquals(0, doc.querySelectorAll("span").getLength());
    }
}
