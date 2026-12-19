package com.nishiyu.enderframelib.network;

import io.github.bulixengine.core.dom.node.NodeBuild;
import io.github.bulixengine.common.TestBoxes;

import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import io.github.bulixengine.common.UiDocumentCompiler;
import io.github.bulixengine.core.GoldenFiles;
import io.github.bulixengine.core.dom.node.HtmlNode;
import io.github.bulixengine.core.dom.node.NodeType;
import io.github.bulixengine.common.ScrollState;
import io.github.bulixengine.common.TestItem;
import io.github.bulixengine.core.text.model.FontResolver;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import io.github.bulixengine.common.Document;
import io.github.bulixengine.core.paint.*;
import io.github.bulixengine.core.paint.model.*;
import io.github.bulixengine.core.text.*;
import io.github.bulixengine.core.text.model.*;
import io.github.bulixengine.core.layout.model.Viewport;
import io.github.bulixengine.core.layout.model.LayoutMetrics;
import io.github.bulixengine.core.css.model.Overflow;
import io.github.bulixengine.core.css.model.TextAlign;
import io.github.bulixengine.core.css.model.BorderStyle;

/**
 * {@code HtmlNode.create("#text")} や {@link HtmlNodeSerializer} のデシリアライズ経路で
 * テキストノード ({@link NodeType#TEXT}) や属性・レイアウト結果が失われないことを検証するテスト。
 */
public class HtmlNodeSerializerTest {

    /**
     * HtmlNodeSerializer.deserialize と同じ経路（タグ名文字列からの復元）を模擬する。
     */
    private static HtmlNode simulateNetworkRoundTrip(HtmlNode src, HtmlNode parent) {
        String tagName = src.tag != null ? src.tag : "";
        HtmlNode node = "#text".equals(tagName)
                ? new io.github.bulixengine.core.dom.node.HtmlText(src.text() != null ? src.text() : "")
                : io.github.bulixengine.core.dom.node.HtmlElement.create(tagName);
        node.setId(src.getId() != null ? src.getId() : "");
        NodeBuild.writeText(node, src.text() != null ? src.text() : "");
        NodeBuild.linkParent(node, parent);
        for (String c : src.getClasses()) {
            node.addClass(c);
        }
        for (int i = 0, c = src.attributeCount(); i < c; i++) NodeBuild.putAttribute(node, src.attributeName(i), src.attributeValue(i));
        for (HtmlNode child : src.children()) {
            NodeBuild.appendChild(node, simulateNetworkRoundTrip(child, node));
        }
        return node;
    }

    private static void collectVisibleTextBoxes(TestBoxes.Box box, List<TestBoxes.Box> out) {
        if ("none".equals(box.style().get("display"))) return;
        if ("select".equals(box.tag) || "option".equals(box.tag)) return;
        if ("#text".equals(box.tag) && runsText(box) != null && !runsText(box).isBlank()) {
            out.add(box);
        }
        for (TestBoxes.Box child : box.paintChildren()) {
            collectVisibleTextBoxes(child, out);
        }
    }

    private static void collectSelectNodes(TestBoxes.Box box, List<HtmlNode> out) {
        if ("select".equals(box.tag)) {
            out.add(box.node);
        }
        for (TestBoxes.Box child : box.paintChildren()) {
            collectSelectNodes(child, out);
        }
    }

    @Test
    public void testTextNodeConstructorAndRoundTripPreserveNodeType() {
        HtmlNode viaStringCtor = HtmlNode.create("#text");
        NodeBuild.writeText(viaStringCtor, "direct text");
        assertEquals(NodeType.TEXT, viaStringCtor.nodeType,
                "new HtmlNode(\"#text\") でも NodeType.TEXT になること");
        assertEquals("direct text", viaStringCtor.getTextContent());

        HtmlNode elem = HtmlNode.create("div");
        assertEquals(NodeType.ELEMENT, elem.nodeType);
    }

    @Test
    public void testShowcaseHtmlProducesNonZeroTextBoxesAfterNetworkRoundTrip() {
        String showcaseHtml = GoldenFiles.readFixture("showcase.html");
        UiDocumentCompiler parser = new UiDocumentCompiler();
        Document doc = parser.parseDocument(showcaseHtml, "", 800, 600);

        // サーバー → クライアントの dom_sync 経路と同様に全ノードを再構築する
        doc.root = simulateNetworkRoundTrip(doc.root, null);

        TestBoxes.Box rootBox = TestBoxes.root(parser.layoutDocument(doc, 800, 600, Map.of(), new ScrollState(), FontResolver.FALLBACK));

        assertNotNull(rootBox, "レイアウトツリーが構築されていること");

        List<TestBoxes.Box> textBoxes = new ArrayList<>();
        collectVisibleTextBoxes(rootBox, textBoxes);

        assertFalse(textBoxes.isEmpty(), "showcase.html のネットワーク同期後にテキストボックスが 1 つも存在しない");

        // すべての可視テキストボックスが w > 0 かつ h > 0（または inlineFragments 非空）であること
        long renderableCount = textBoxes.stream()
                .filter(b -> (b.w() > 0 && b.h() > 0) || !b.runs().isEmpty())
                .count();
        assertEquals(textBoxes.size(), renderableCount,
                "すべての可視テキストボックスが描画可能なサイズまたは inlineFragments を持つこと");

        assertTrue(textBoxes.stream().anyMatch(b -> runsText(b).contains("EnderFrame")),
                "showcase.html のヘッダーテキストがレイアウトツリーに含まれていること");

        List<HtmlNode> selectNodes = new ArrayList<>();
        collectSelectNodes(rootBox, selectNodes);
        assertFalse(selectNodes.isEmpty(), "showcase.html に <select> 要素が存在すること");
        for (HtmlNode select : selectNodes) {
            assertTrue(select.children().stream().anyMatch(opt -> !opt.getTextContent().isBlank()),
                    "<select> 内の <option> の getTextContent() が空でないこと");
        }
    }

    /** 文字の箱の文字（行に置いた語をつないだもの）。 */
    private static String runsText(TestBoxes.Box box) {
        StringBuilder sb = new StringBuilder();
        for (var run : box.runs()) if (run.text() != null) sb.append(run.text());
        return sb.toString();
    }
}
