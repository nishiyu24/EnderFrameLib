package com.nishiyu.enderframelib.core.dom;

import com.nishiyu.enderframelib.dom.McHostElements;
import com.nishiyu.enderframelib.dom.VirtualList;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MOD 固有の {@code <template>} 連携テスト（仮想リストの雛形描画）。
 * 純エンジンの {@code <template>} 試験は M6f-7T で :core の {@code TemplateElementTest} へ移設した。
 */
public class TemplateElementTest {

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
