package com.nishiyu.enderframelib.network;

import static org.junit.jupiter.api.Assertions.*;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ServerTrees;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * サーバーの文書の木の直列化（{@link HtmlNodeSerializer}。M6f-7E で公開の DOM の上に書き直した）: 要素・属性・文字・テンプレートの中身が
 * 往復で揃い、運ぶのは標準の木だけ（エンジンの節の番号や内部の印を運ばない）。
 */
public class HtmlNodeSerializerTest {

    private static Document roundTrip(Document server) {
        Document client = ServerTrees.parse("");
        List<Node> children = HtmlNodeSerializer.deserializeChildren(HtmlNodeSerializer.serialize(server), client);
        client.replaceChildren(children.toArray(new Node[0]));
        return client;
    }

    private static String fixture(String name) {
        try (InputStream is = HtmlNodeSerializerTest.class.getResourceAsStream("/fixtures/" + name)) {
            assertNotNull(is, "fixture がクラスパスに無い: " + name);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void showcaseRoundTripsToTheSameMarkup() {
        Document server = ServerTrees.parse(fixture("showcase.html"));
        Document client = roundTrip(server);
        assertEquals(server.getDocumentElement().getOuterHTML().replaceAll("<!--.*?-->", ""),
                client.getDocumentElement().getOuterHTML(), "注釈の節は運ばない。それ以外は同じ木");
        NodeList selects = client.querySelectorAll("select");
        assertTrue(selects.getLength() > 0, "showcase.html に <select> があること");
        for (int i = 0; i < selects.getLength(); i++) {
            Element select = (Element) selects.item(i);
            assertNotNull(select.querySelector("option"));
            assertFalse(select.querySelector("option").getTextContent().isBlank(), "<option> の文字が残る");
        }
    }

    @Test
    void onlyStandardTreeTravels() {
        Document server = ServerTrees.parse("<html><body><div id=a class='x y' data-k=v>t<b>u</b></div></body></html>");
        CompoundTag tag = HtmlNodeSerializer.serialize(server);
        assertEquals("#document", tag.getString("tag"), "根の印は要素の名前と重ならない");
        assertFalse(tag.contains("nid") || tag.contains("nstatic"), "節の番号は運ばない（M6f-7E。要素は id で指す）");
        CompoundTag div = find(tag, "div");
        assertNotNull(div);
        ListTag attrs = div.getList("attrs", Tag.TAG_STRING);
        assertEquals(List.of("id", "a", "class", "x y", "data-k", "v"),
                java.util.stream.IntStream.range(0, attrs.size()).mapToObj(attrs::getString).toList(), "名前と値を文書の順で");
    }

    @Test
    void anElementNamedRootSurvives() {
        Document client = roundTrip(ServerTrees.parse("<html><body><root id=r>x</root></body></html>"));
        assertNotNull(client.getElementById("r"), "利用者の <root> 要素は根の印と取り違えない");
    }

    @Test
    void textOfASessionSyncedFromTheServerIsLaidOut() {
        String id = "serializer-layout";
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(id);
            session.sync().applySync(ServerTrees.syncPacket(fixture("showcase.html"), "", 800, 600));
            SessionTesting.step(session);
            String title = SessionTesting.read(session, () -> {
                Element h = session.dom().querySelector("h1, .title, body");
                assertNotNull(h);
                DOMRect r = h.getBoundingClientRect();
                assertTrue(r.getWidth() > 0 && r.getHeight() > 0, "見出しが配置されていること");
                return session.dom().getBody().getTextContent();
            });
            assertTrue(title.contains("EnderFrame"), "サーバーから受けた showcase.html の見出しが文書にある");
            session.view().render(session.frame().committed(), session.nowMs());
            int[] pixels = session.view().pixels();
            boolean anyDrawn = false;
            for (int px : pixels) if (px != 0) { anyDrawn = true; break; }
            assertTrue(anyDrawn, "サーバーから受けた showcase.html が描かれている");
        } finally {
            ClientWebManager.clearSession(id);
        }
    }

    @Test
    void depthIsBounded() {
        CompoundTag leaf = new CompoundTag();
        leaf.putString("tag", "i");
        CompoundTag cur = leaf;
        for (int i = 0; i < 400; i++) {
            CompoundTag parent = new CompoundTag();
            parent.putString("tag", "div");
            ListTag kids = new ListTag();
            kids.add(cur);
            parent.put("children", kids);
            cur = parent;
        }
        Node built = HtmlNodeSerializer.deserializeSubtree(cur, ServerTrees.parse(""));
        assertNotNull(built);
        int depth = 0;
        for (Node n = built; n != null; n = n.getFirstChild()) depth++;
        assertTrue(depth <= 258, "深さの上限を超えて組まない: " + depth);
    }

    private static CompoundTag find(CompoundTag tag, String name) {
        if (name.equals(tag.getString("tag"))) return tag;
        ListTag kids = tag.getList("children", Tag.TAG_COMPOUND);
        for (int i = 0; i < kids.size(); i++) {
            CompoundTag f = find(kids.getCompound(i), name);
            if (f != null) return f;
        }
        return null;
    }
}
