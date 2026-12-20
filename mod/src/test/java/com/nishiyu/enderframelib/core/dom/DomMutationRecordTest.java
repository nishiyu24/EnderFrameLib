package com.nishiyu.enderframelib.core.dom;

import static org.junit.jupiter.api.Assertions.*;

import com.nishiyu.enderframelib.client.ServerTrees;
import com.nishiyu.enderframelib.network.DomMutationRecord;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/**
 * DOM の変異の記録（{@link DomMutationRecord}）を公開の DOM の文書へ当てる（M6f-7E。以前は内部の節の木へ当て、innerHTML の解析を
 * プロセスに 1 つの差し込み口で替えていた）。返す要素は変えた要素（変わらなければ null）。
 */
public class DomMutationRecordTest {

    private static Document doc(String body) {
        return ServerTrees.parse("<html><body><div id=root>" + body + "</div></body></html>");
    }

    private static String shape(Element parent) {
        StringBuilder sb = new StringBuilder();
        for (Element c = parent.getFirstElementChild(); c != null; c = c.getNextElementSibling()) {
            if (!sb.isEmpty()) sb.append(",");
            sb.append(c.getLocalName()).append("#").append(c.getId());
        }
        return sb.toString();
    }

    @Test
    public void testTextMutation() {
        Document d = doc("<p id=p1>before</p>");
        Element p = d.getElementById("p1");

        DomMutationRecord record = DomMutationRecord.text("p1", "after");
        assertSame(p, record.applyTo(d));
        assertEquals("after", p.getTextContent());

        assertNull(record.applyTo(d), "同値なら変更なし");
        assertNull(DomMutationRecord.text("missing", "x").applyTo(d), "無い要素は飛ばす");
        assertNull(record.applyTo(null));
    }

    @Test
    public void testAttributeMutation() {
        Document d = doc("<span id=s1></span>");
        Element span = d.getElementById("s1");

        assertSame(span, DomMutationRecord.attribute("s1", "title", "hello", false).applyTo(d));
        assertEquals("hello", span.getAttribute("title"));
        assertSame(span, DomMutationRecord.attribute("s1", "title", "world", false).applyTo(d));
        assertEquals("world", span.getAttribute("title"));
        assertNull(DomMutationRecord.attribute("s1", "title", "world", false).applyTo(d), "同値なら変更なし");
        assertSame(span, DomMutationRecord.attribute("s1", "title", null, true).applyTo(d));
        assertFalse(span.hasAttribute("title"));
        assertNull(DomMutationRecord.attribute("s1", "title", null, true).applyTo(d), "無い属性の削除は変更なし");
    }

    @Test
    public void testStyleMutation() {
        Document d = doc("<div id=d1></div>");
        Element div = d.getElementById("d1");

        assertSame(div, DomMutationRecord.style("d1", "color", "red").applyTo(d));
        assertEquals("red", div.getStyle().getPropertyValue("color"));
        DomMutationRecord.style("d1", "color", "").applyTo(d);
        assertEquals("", div.getStyle().getPropertyValue("color"), "空の値は宣言を消す");
    }

    @Test
    public void testClassMutation() {
        Document d = doc("<div id=d1></div>");
        Element div = d.getElementById("d1");

        assertNotNull(DomMutationRecord.className("d1", "active", "add").applyTo(d));
        assertTrue(div.getClassList().contains("active"));
        assertNull(DomMutationRecord.className("d1", "active", "add").applyTo(d), "既にあれば変更なし");
        assertNotNull(DomMutationRecord.className("d1", "active", "toggle").applyTo(d));
        assertFalse(div.getClassList().contains("active"));
        assertNotNull(DomMutationRecord.className("d1", "active", "toggle").applyTo(d));
        assertTrue(div.getClassList().contains("active"));
        assertNotNull(DomMutationRecord.className("d1", "active", "remove").applyTo(d));
        assertFalse(div.getClassList().contains("active"));
    }

    @Test
    public void testInsertChildMutation() {
        Document d = doc("<span id=a></span><span id=c></span>");
        Element root = d.getElementById("root");

        assertSame(root, DomMutationRecord.insertChild("root", "c", ServerTrees.subtree("<span id=b></span>")).applyTo(d));
        assertEquals("span#a,span#b,span#c", shape(root));
        DomMutationRecord.insertChild("root", null, ServerTrees.subtree("<span id=d></span>")).applyTo(d);
        assertEquals("span#a,span#b,span#c,span#d", shape(root));
        assertNotNull(d.getElementById("d"), "挿した要素は文書の id で引ける");
    }

    /** 差分で挿入する部分木は文書全体と同じ再帰で戻す（節・属性・クラス・テンプレートの中身が揃う。M6a-7 C1）。 */
    @Test
    public void insertedSubtreeKeepsItsShape() {
        CompoundTag tag = ServerTrees.subtree("<div id=s><template id=t><b class='x y' title=q>t</b></template><p>p</p></div>");
        Document d = doc("<span id=a></span>");
        assertNotNull(DomMutationRecord.insertChild("root", null, tag).applyTo(d));
        assertEquals("span#a,div#s", shape(d.getElementById("root")));
        HTMLTemplateElement t = (HTMLTemplateElement) d.getElementById("t");
        assertNull(t.getFirstElementChild(), "テンプレートの中身は要素の子でない");
        Element b = t.getContent().getFirstElementChild();
        assertEquals("b", b.getLocalName());
        assertEquals("x y", b.getClassName());
        assertEquals("q", b.getAttribute("title"));
        assertSame(d, b.getOwnerDocument(), "中身も受け手の文書の節（文書をまたいだ節を挿さない）");
    }

    @Test
    public void testRemoveChildMutation() {
        Document d = doc("<span id=a></span><span id=b></span><span id=c></span>");
        Element root = d.getElementById("root");
        Element b = d.getElementById("b");

        assertSame(root, DomMutationRecord.removeChild("root", "b").applyTo(d), "変えたのは親");
        assertEquals("span#a,span#c", shape(root));
        assertNull(b.getParentNode(), "削除された要素は親を持たない");
        assertNull(DomMutationRecord.removeChild("root", "b").applyTo(d), "2 度目は何もしない");
    }

    /** innerHTML は受け手の文書の解析で入る（MOD の独自要素の展開も文書が覚えた表で。プロセスの差し込み口は無い。M6f-7E）。 */
    @Test
    public void testInnerHtmlMutation() {
        Document d = doc("<div id=content>old</div>");
        Element content = d.getElementById("content");
        assertSame(content, DomMutationRecord.innerHtml("content", "<strong id=bold>bold text</strong>").applyTo(d));
        Element bold = d.getElementById("bold");
        assertNotNull(bold);
        assertSame(content, bold.getParentElement());
        assertEquals("bold text", bold.getTextContent());
    }

    @Test
    public void testNbtSerializationRoundTrip() {
        DomMutationRecord orig = DomMutationRecord.attribute("target", "data-test", "val1", false);
        DomMutationRecord restored = DomMutationRecord.fromTag(orig.toTag());

        assertEquals(orig.getType(), restored.getType());
        assertEquals(orig.getTargetId(), restored.getTargetId());
        assertEquals(orig.getName(), restored.getName());
        assertEquals(orig.getValue(), restored.getValue());
        assertEquals(orig.getMode(), restored.getMode());
    }

    @Test
    public void testLegacyPatchFormatCompatibility() {
        CompoundTag legacyTag = new CompoundTag(); // 旧 dom_patch 形式
        legacyTag.putString("TargetId", "node1");
        legacyTag.putString("Op", "attr");
        legacyTag.putString("Key", "title");
        legacyTag.putString("Value", "tooltip");
        legacyTag.putBoolean("Remove", false);

        DomMutationRecord mut = DomMutationRecord.fromTag(legacyTag);
        assertEquals(DomMutationRecord.Type.ATTRIBUTE, mut.getType());
        assertEquals("node1", mut.getTargetId());
        assertEquals("title", mut.getName());
        assertEquals("tooltip", mut.getValue());

        Document d = doc("<div id=node1></div>");
        assertNotNull(mut.applyTo(d));
        assertEquals("tooltip", d.getElementById("node1").getAttribute("title"));
    }

    @Test
    public void appliedListIsInDocumentOrder() {
        Document d = doc("<i id=x></i>");
        List<Element> changed = new ArrayList<>();
        for (DomMutationRecord r : List.of(DomMutationRecord.text("x", "1"), DomMutationRecord.attribute("root", "data-a", "1", false))) {
            Element e = r.applyTo(d);
            if (e != null) changed.add(e);
        }
        assertEquals(List.of(d.getElementById("x"), d.getElementById("root")), changed);
    }
}
