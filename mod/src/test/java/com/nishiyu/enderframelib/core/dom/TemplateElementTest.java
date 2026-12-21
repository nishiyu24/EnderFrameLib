package com.nishiyu.enderframelib.core.dom;

import com.nishiyu.enderframelib.content.McHostElements;
import com.nishiyu.enderframelib.dom.VirtualList;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MOD 固有の {@code <template>} 連携テスト（ネットワーク直列化の往復・仮想リストの雛形描画）。
 * 純エンジンの {@code <template>} 試験は M6f-7T で :core の {@code TemplateElementTest} へ移設した。
 */
public class TemplateElementTest {

    @Test
    public void networkSerializersRoundTripContent() {
        var parser = McHostElements.documentParser();
        Document server = parser.parseFromString(
                "<template id=t><div id=inside>hi</div></template>", "text/html");
        Document client = parser.parseFromString("", "text/html");

        var children = HtmlNodeSerializer.deserializeChildren(HtmlNodeSerializer.serialize(server), client);
        assertEquals(1, children.size());
        client.replaceChildren(children.toArray(new Node[0]));
        HTMLTemplateElement restored = (HTMLTemplateElement) client.getElementById("t");
        assertNull(client.getElementById("inside"), "中身は文書の木に入らない");
        assertEquals(0, restored.getChildren().getLength());
        assertEquals(1, restored.getContent().getChildren().getLength());
        Element inside = restored.getContent().getChildren().item(0);
        assertEquals("div", inside.getLocalName());
        assertEquals("inside", inside.getId());
        assertEquals("hi", inside.getTextContent());

        HTMLTemplateElement restoredByMutation = (HTMLTemplateElement) HtmlNodeSerializer.deserializeSubtree(
                HtmlNodeSerializer.serializeSubtree(server.getElementById("t")), client);
        assertEquals(0, restoredByMutation.getChildren().getLength());
        assertEquals(1, restoredByMutation.getContent().getChildren().getLength());
        assertEquals("inside", restoredByMutation.getContent().getChildren().item(0).getId());
    }

    @Test
    public void virtualListRendersRowsFromTemplateContent() {
        Document doc = McHostElements.documentParser().parseFromString(
                "<div id=list data-list=items><template><span>{{name}}</span></template></div>", "text/html");
        Element target = doc.getElementById("list");
        HTMLTemplateElement template = (HTMLTemplateElement) target.getChildren().item(0);

        target.setAttribute("data-visible-rows", "5");
        VirtualList.render(target, template,
                List.of(Map.of("name", "A"), Map.of("name", "B")), 100, 20);
        long templates = 0;
        List<Element> rows = new java.util.ArrayList<>();
        for (int i = 0; i < target.getChildren().getLength(); i++) {
            Element c = target.getChildren().item(i);
            if ("template".equals(c.getLocalName())) templates++;
            else if ("span".equals(c.getLocalName())) rows.add(c);
        }
        assertEquals(1, templates);
        assertEquals(2, rows.size());
        assertEquals("A", rows.get(0).getTextContent());
        assertEquals("B", rows.get(1).getTextContent());
        assertTrue(template.getContent().getChildren().item(0).getTextContent().contains("{{name}}"),
                "描画は雛形ではなく複製を書き換える");
    }
}
