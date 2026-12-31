package com.nishiyu.enderframelib.dom;

import static org.junit.jupiter.api.Assertions.*;

import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Minecraft ホストの独自タグが、公開の拡張（{@link McHostElements}）の口だけでエンジンへ届くこと。
 * （M6f-7T で公開 API のみを使用するように書き換え）
 */
class McHostElementsTest {

    @Test
    void engineSeesTheMinecraftTags() {
        String html = "<body style='margin:0'>"
                + "<mc-fluid id='f' fluid='minecraft:water' style='display:block'></mc-fluid>"
                + "<mc-entity id='e' entity='minecraft:pig' style='display:block'></mc-entity>"
                + "<mc-scene id='s' data-blocks='0,0,0:minecraft:stone' style='display:block;width:80px;height:60px'></mc-scene>"
                + "</body>";
        try (View v = BulixEngine.html(html).size(200, 200).withoutDefaultExtensions()
                .extension(new McHostElements()).manualTime().build()) {
            v.frame(0, true);
            Document doc = v.window().getDocument();
            DOMRect scene = doc.getElementById("s").getBoundingClientRect();
            assertEquals(80, scene.getWidth(), 0.01);
            assertEquals(60, scene.getHeight(), 0.01);
            DOMRect entity = doc.getElementById("e").getBoundingClientRect();
            assertEquals(48, entity.getWidth(), 0.01, "<mc-entity> は 48x48 の固有寸法");
            assertEquals(48, entity.getHeight(), 0.01);
        }

        // 独自の空要素は無い（M6f-5B）: 自己終了の印は標準どおり無視し、後ろの文字は子に入る
        try (BulixEngine e = BulixEngine.builder().workerThreads(1).build();
             View v = e.createView().size(100, 100).withoutDefaultExtensions().manualTime().build()) {
            for (String t : new String[]{"mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar"}) {
                v.load("<div id='box'><" + t + "/>after</div>");
                v.frame(0, true);
                var box = v.window().getDocument().getElementById("box");
                assertEquals(1, box.getChildren().getLength(), t + " は空要素にしない");
                assertEquals("after", box.getChildren().item(0).getTextContent(), t + " の後ろの文字が子に入る");
            }
        }
    }

    /** {@code data-if} は {@code hidden} を付けて隠す。既定の {@code display} が、それに勝ってはいけない（EF11-4 のサンプルで見つけた）。 */
    @Test
    void hiddenElementsTakeNoSpace() {
        List<String> tags = List.of("mc-fluid", "mc-entity", "mc-scene", "mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar", "mc-energy", "mc-tank");
        StringBuilder html = new StringBuilder("<body style='margin:0'>");
        for (String tag : tags) html.append("<div id='").append(tag).append("'><").append(tag).append(" hidden></").append(tag).append("></div>");
        try (View v = BulixEngine.html(html.toString()).size(400, 400).withoutDefaultExtensions().extension(new McHostElements()).manualTime().build()) {
            v.frame(0, true);
            List<String> shown = tags.stream().filter(tag -> v.window().getDocument().getElementById(tag).getBoundingClientRect().getHeight() > 0).toList();
            assertEquals(List.of(), shown, "hidden を付けても出ている要素");
        }
    }

    @Test
    void srcResolutionKeepsTheLegacyRules() {
        List<String> requested = new ArrayList<>();
        String html = "<body style='margin:0'>"
                + "<mc-fluid fluid='minecraft:water'></mc-fluid>"
                + "<mc-fluid></mc-fluid>"
                + "<mc-fluid src='fluid:x'></mc-fluid>"
                + "</body>";
        try (View v = BulixEngine.html(html).size(100, 100).withoutDefaultExtensions()
                .extension(new McHostElements())
                .images(uri -> {
                    requested.add(uri);
                    return (HostImage) null;
                })
                .manualTime().build()) {
            v.frame(0, true);
            assertTrue(requested.contains("fluid:minecraft:water"), requested.toString());
            assertTrue(requested.contains("fluid:x"), requested.toString());
        }
        assertEquals("fluid:minecraft:water", McHostElements.prefixed("fluid:", "fluid", "").resolve(java.util.Map.of("fluid", "minecraft:water"), ""));
        assertEquals("fluid:", McHostElements.prefixed("fluid:", "fluid", "").resolve(java.util.Map.of(), ""));
        assertEquals("fluid:x", McHostElements.prefixed("fluid:", "fluid", "").resolve(java.util.Map.of(), "fluid:x"));
    }

    @Test
    void theGlobalContextDoesNotKnowTheMinecraftTags() {
        String html = "<body style='margin:0'><mc-scene id='s' style='display:block'></mc-scene></body>";
        try (View v = BulixEngine.html(html).size(200, 200).withoutDefaultExtensions().manualTime().build()) {
            v.frame(0, true);
            DOMRect r = v.window().getDocument().getElementById("s").getBoundingClientRect();
            assertEquals(0, r.getHeight(), 0.01, "拡張を入れていないビューは mc-scene を知らない");
        }
    }

    @Test
    void anEngineDefaultExtensionReachesEveryView() {
        try (BulixEngine engine = BulixEngine.builder().workerThreads(1).extension(McHostElements::new).build();
             View v = engine.createView().size(80, 40).build()) {
            v.load("<html><body><mc-bar value='5' max='10'></mc-bar></body></html>");
            v.frame(0, true);
            assertNull(v.window().getDocument().querySelector("mc-bar"));
            assertNotNull(v.window().getDocument().querySelector("progress"));
        }
    }

    @Test
    void theSameExtensionInstallsIntoAPublicView() {
        String html = "<html><body style='margin:0'><mc-bar value='5' max='10'></mc-bar></body></html>";
        try (View v = BulixEngine.html(html).size(80, 40).withoutDefaultExtensions().extension(new McHostElements()).build()) {
            v.frame(0, true);
            assertNull(v.window().getDocument().querySelector("mc-bar"), "ビューの拡張で展開される");
            assertNotNull(v.window().getDocument().querySelector("progress"));
        }
    }
}
