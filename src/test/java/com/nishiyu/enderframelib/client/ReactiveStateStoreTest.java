package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.McHostElements;
import com.nishiyu.enderframelib.dom.TemplateVariables;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MutationObserver;
import io.github.bulixengine.web.MutationObserverInit;
import io.github.bulixengine.web.MutationRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * R3: ReactiveStateStore の宣言的バインディング載せ替え（実 DOM 直接変更、
 * テンプレート文字列保持、data-for のキーによるノード再利用）を検証するテスト。
 * （M6f-7T で公開 DOM のみを使用するように書き換え。{@code Bindings.applyI18nAttributes} と
 * {@code inlineOverlay} の直接検査は :core の {@code BindingsMutationAndPatchTableTest} へ移設）
 */
public class ReactiveStateStoreTest {

    private static final String SESSION_ID = "test_store_session";

    @BeforeEach
    public void setup() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    @AfterEach
    public void teardown() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    private static SessionContext session() {
        return ClientWebManager.getOrCreateSession(SESSION_ID);
    }

    private static DOMRect rect(String id) {
        SessionContext s = session();
        SessionTesting.step(s);
        return SessionTesting.read(s, () -> {
            Element el = s.dom().getElementById(id);
            return el == null ? null : el.getBoundingClientRect();
        });
    }

    private static boolean hasRendered(String id) {
        DOMRect r = rect(id);
        return r != null && r.getWidth() > 0 && r.getHeight() > 0;
    }

    @Test
    public void testTextPlaceholderMultipleUpdates() {
        String html = "<div id='root'><p id='msg'>Hello {{name}}, count is {{count}}</p></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.set("name", "Alice").set("count", 1);
        store.syncToDom();

        Element msg = session().dom().getElementById("msg");
        assertNotNull(msg);
        assertEquals("Hello Alice, count is 1", msg.getTextContent());

        store.set("name", "Bob").set("count", 42);
        store.syncToDom();
        assertEquals("Hello Bob, count is 42", msg.getTextContent());
    }

    @Test
    public void testAttributePlaceholderUpdates() {
        String html = "<div id='root'><a id='link' href='{{url}}' title='{{tooltip}}'>Click</a></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.set("url", "https://example.com").set("tooltip", "Example Site");
        store.syncToDom();

        Element link = session().dom().getElementById("link");
        assertNotNull(link);
        assertEquals("https://example.com", link.getAttribute("href"));
        assertEquals("Example Site", link.getAttribute("title"));

        store.set("url", "https://google.com").set("tooltip", "Google");
        store.syncToDom();
        assertEquals("https://google.com", link.getAttribute("href"));
        assertEquals("Google", link.getAttribute("title"));
    }

    /** アイテムの文字（EF11-2）には、引用符・括弧・{@code {{…}}} の形が入り得る（名前を付けたアイテム。名前はプレイヤーが決める）。 */
    @Test
    public void anItemWithAnyNameStaysOneAttribute() {
        String sword = "minecraft:diamond_sword[minecraft:custom_name='{\"text\":\"{{gold}} }} \\\\\\' <b> &amp; \"}',minecraft:damage=12]*3";
        session().loadLocalHtml("<img id='one' src='item:{{tool}}'><div data-for='t in tools' data-row-key='id'><img class='row' src='item:{{t.item}}'></div>", 800, 600);
        ReactiveStateStore store = session().stateStore();
        store.set("gold", "SECRET").set("tool", sword).setList("tools", List.of(Map.of("id", "a", "item", sword)));
        for (int i = 0; i < 2; i++) {
            store.syncToDom();
            assertEquals("item:" + sword, session().dom().getElementById("one").getAttribute("src"));
            assertEquals("item:" + sword, session().dom().querySelector(".row").getAttribute("src"));
        }
    }

    @Test
    public void testDataModelTwoWayBinding() {
        String html = "<div id='root'><input id='username' type='text' data-model='user' value='initial' /></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.syncToDom();

        assertEquals("initial", store.get("user"));

        store.set("user", "changedFromStore");
        store.syncToDom();
        Element input = session().dom().getElementById("username");
        assertEquals("changedFromStore", input.getAttribute("value"));

        store.fieldChanged(input, "userInputText");
        assertEquals("userInputText", store.get("user"));
    }

    @Test
    public void testDataIfAndDataShow() {
        String html = "<div id='root'>"
                + "<div id='if_target' data-if='ready'>Ready</div>"
                + "<div id='show_target' data-show='count > 0' style='display: block;'>Count</div>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.set("ready", false).set("count", 0);
        store.syncToDom();

        Element ifTarget = session().dom().getElementById("if_target");
        Element showTarget = session().dom().getElementById("show_target");

        assertTrue(ifTarget.hasAttribute("hidden"), "data-if が false の場合 hidden 属性が付く");
        assertTrue(showTarget.getAttribute("style").contains("display: none"), "data-show が false の場合 display: none になる");

        store.set("ready", true).set("count", 5);
        store.syncToDom();

        assertFalse(ifTarget.hasAttribute("hidden"), "data-if が true の場合 hidden 属性が外れる");
        assertFalse(showTarget.getAttribute("style").contains("display: none"), "data-show が true の場合 display: none が解除される");
    }

    @Test
    public void testBoundStyleChangesReachLayoutWithoutOtherInvalidation() {
        String html = "<style>#mover{position:absolute;width:10px;height:10px;background:red}"
                + "#overlay{display:none;position:absolute;width:20px;height:20px;background:blue}"
                + "#mover.wide{width:40px}</style>"
                + "<div id='mover' data-bind='style.left:x' data-class='wide:isWide'></div>"
                + "<div id='overlay' data-show='shown' data-orig-display='block'></div>";
        session().loadLocalHtml(html, 200, 200);
        ReactiveStateStore store = session().stateStore();
        store.set("x", "5px").set("isWide", false).set("shown", false);
        store.syncToDom();
        assertEquals(5, rect("mover").getX(), 0.01, "初回のバインディングが反映される");
        assertFalse(hasRendered("overlay"));

        store.set("x", "50px").set("isWide", true).set("shown", true);
        store.syncToDom();
        assertEquals(50, rect("mover").getX(), 0.01, "style.left の変更が反映される");
        assertEquals(40, rect("mover").getWidth(), 0.01, "data-class の変更が反映される");
        assertTrue(hasRendered("overlay"), "スタイルシートで display:none の要素を data-show で表示できる");
    }

    @Test
    public void testNumericStyleBindingsReachLayoutThroughThePatchTable() {
        String html = "<style>#bar{position:absolute;left:0;top:0;height:10px;background:red}"
                + "#pct{position:absolute;left:0;top:20px;height:10px;background:blue}</style>"
                + "<div id='bar' style='width: {{w}}px'></div>"
                + "<div id='pct' style='width: {{p}}%'></div>";
        session().loadLocalHtml(html, 200, 200);
        ReactiveStateStore store = session().stateStore();
        store.set("w", "30").set("p", "25");
        store.syncToDom();
        assertEquals(30, rect("bar").getWidth(), 0.01, "初回の値が反映される");
        assertEquals(50, rect("pct").getWidth(), 0.01, "% も反映される（200 の 25%）");
        Element bar = session().dom().getElementById("bar");
        assertEquals("width: 30px", bar.getAttribute("style"), "値は DOM の API と同じ口で書く（属性に見える）");

        for (int w = 31; w <= 60; w += 7) {
            store.set("w", String.valueOf(w));
            store.syncToDom();
            assertEquals(w, rect("bar").getWidth(), 0.01, "更新ごとに追随する w=" + w);
        }
        store.set("p", "50");
        store.syncToDom();
        assertEquals(100, rect("pct").getWidth(), 0.01);
        assertEquals(59, rect("bar").getWidth(), 0.01, "無関係のキーの更新で他の値は変わらない");

        store.set("w", "80");
        store.syncToDom();
        assertEquals(80, rect("bar").getWidth(), 0.01);
    }

    @Test
    public void testDataShowRestoresOriginalDisplayInsteadOfForcingFlex() {
        String html = "<div id='root'>"
                + "<div class='page' data-show='a'><h2>A</h2><p>a</p></div>"
                + "<div class='page' data-show='b' style='display: grid; color: red;'><h2>B</h2></div>"
                + "<div class='page' data-show='c' data-orig-display='inline-block'>C</div>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);
        Element root = session().dom().getElementById("root");
        Element a = root.getChildren().item(0);
        Element b = root.getChildren().item(1);
        Element c = root.getChildren().item(2);

        ReactiveStateStore store = session().stateStore();
        store.set("a", false).set("b", false).set("c", false);
        store.syncToDom();
        assertEquals("none", a.getStyle().getPropertyValue("display"));
        assertEquals("none", b.getStyle().getPropertyValue("display"));
        assertEquals("none", c.getStyle().getPropertyValue("display"));

        store.set("a", true).set("b", true).set("c", true);
        store.syncToDom();
        assertEquals("", a.getStyle().getPropertyValue("display"),
                "インライン display が無い要素は display を外してスタイルシートに委ねる");
        assertEquals("grid", b.getStyle().getPropertyValue("display"), "元のインライン display を復元する");
        assertEquals("red", b.getStyle().getPropertyValue("color"), "他のインライン宣言は残す");
        assertEquals("inline-block", c.getStyle().getPropertyValue("display"), "data-orig-display の指定を優先する");

        store.set("a", false).set("b", false);
        store.syncToDom();
        store.set("a", true).set("b", true);
        store.syncToDom();
        assertEquals("", a.getStyle().getPropertyValue("display"), "切り替えを繰り返しても元に戻る");
        assertEquals("grid", b.getStyle().getPropertyValue("display"));
    }

    @Test
    public void testDataClass() {
        String html = "<div id='root'><div id='box' data-class='active:isActive, alert:errorCount > 0'>Box</div></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.set("isActive", true).set("errorCount", 0);
        store.syncToDom();

        Element box = session().dom().getElementById("box");
        assertTrue(box.getClassList().contains("active"));
        assertFalse(box.getClassList().contains("alert"));

        store.set("isActive", false).set("errorCount", 2);
        store.syncToDom();

        assertFalse(box.getClassList().contains("active"));
        assertTrue(box.getClassList().contains("alert"));
    }

    @Test
    public void testDataForReusesNodesByKey() {
        String html = "<div id='root'>"
                + "<ul id='user_list' data-for='item in items'>"
                + "<li id='row' data-key='{{item.id}}'>{{item.title}}</li>"
                + "</ul>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = session().stateStore();
        store.setList("items", List.of(
                Map.of("id", "k1", "title", "First"),
                Map.of("id", "k2", "title", "Second")
        ));
        store.syncToDom();

        Element list = session().dom().getElementById("user_list");
        assertNotNull(list);
        assertEquals(2, list.getChildren().getLength());

        Element firstNode = list.getChildren().item(0);
        Element secondNode = list.getChildren().item(1);
        assertEquals("First", firstNode.getTextContent());
        assertEquals("Second", secondNode.getTextContent());

        store.setList("items", List.of(
                Map.of("id", "k2", "title", "Second Updated"),
                Map.of("id", "k1", "title", "First Updated"),
                Map.of("id", "k3", "title", "Third New")
        ));
        store.syncToDom();

        assertEquals(3, list.getChildren().getLength());
        assertSame(secondNode, list.getChildren().item(0), "k2 のノードインスタンスが再利用されること");
        assertSame(firstNode, list.getChildren().item(1), "k1 のノードインスタンスが再利用されること");

        assertEquals("Second Updated", list.getChildren().item(0).getTextContent());
        assertEquals("First Updated", list.getChildren().item(1).getTextContent());
        assertEquals("Third New", list.getChildren().item(2).getTextContent());
    }

    private static void observeAttributes(MutationObserver observer, Element target) {
        observer.observe(target, MutationObserverInit.builder()
                .attributes(true).attributeOldValue(true).subtree(true).build());
    }

    private static boolean hasAttributeRecord(List<MutationRecord> records, String name) {
        return records.stream().anyMatch(r -> "attributes".equals(r.getType()) && name.equals(r.getAttributeName()));
    }

    @Test
    public void testApplyLocalVariablesFiresMutationObserver() {
        Document doc = McHostElements.documentParser().parseFromString("<div id='live' title='Level {{@level}}'></div>", "text/html");
        Element live = doc.getElementById("live");
        List<MutationRecord> received = new ArrayList<>();
        MutationObserver observer = doc.getDefaultView().newMutationObserver((records, obs) -> received.addAll(records));
        observeAttributes(observer, live);

        TemplateVariables vars = new TemplateVariables((k, a) -> k);
        vars.collect(live);
        assertTrue(vars.apply(Map.of("@level", "7"), key -> null));
        received.addAll(observer.takeRecords());

        assertEquals("Level 7", live.getAttribute("title"));
        assertTrue(hasAttributeRecord(received, "title"), "テンプレート変数による属性変更が MutationObserver に届くこと");
    }

    @Test
    public void testInputValueSyncFiresMutationObserver() {
        session().loadLocalHtml("<div><input id='name' type='text' value='a'></div>", 800, 600);
        Element input = session().dom().getElementById("name");
        List<MutationRecord> received = new ArrayList<>();
        MutationObserver observer = input.getOwnerDocument().getDefaultView().newMutationObserver((records, obs) -> received.addAll(records));
        observeAttributes(observer, input);

        new com.nishiyu.enderframelib.api.client.AbstractEnderScreen(net.minecraft.network.chat.Component.literal("t"), SESSION_ID)
                .setInputValue("name", "typed");
        received.addAll(observer.takeRecords());

        assertEquals("typed", input.getAttribute("value"));
        assertTrue(hasAttributeRecord(received, "value"), "入力値の DOM 同期が MutationObserver に届くこと");
    }
}
