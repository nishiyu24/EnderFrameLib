package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.HTMLElement;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * 頁に書いた動作（{@code data-forward}・{@code onclick="server:…"}）が、画面を開いていない所（世界の面・HUD）から何を送るか（R3・EF8-3）。
 * 画面を開いているときの経路は {@link ClientActionRoutingTest}。
 */
class ActionForwardingTest {

    private static final String SESSION = "action-forwarding";

    private final List<CustomPacketPayload> sent = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ClientWebManager.clearSession(SESSION);
        ClientScheduler.clearAll();
        ClientScreenInteractionManager.setServerSender(sent::add);
    }

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerSender(null);
        ClientWebManager.clearSession(SESSION);
        ClientScheduler.clearAll();
    }

    private static void load(String bodyHtml) {
        ClientWebManager.getOrCreateSession(SESSION).loadLocalHtml("<html><body>" + bodyHtml + "</body></html>", 400, 300);
    }

    private static Element node(String id) {
        Element found = ClientWebManager.getSession(SESSION).dom().getElementById(id);
        assertNotNull(found, "要素 #" + id + " が文書にあること");
        return found;
    }

    /** 本物のクリックと同じ {@code MouseEvent}（送る値に、的の ID と位置が入る）。 */
    private static void click(String id) {
        ((HTMLElement) node(id)).click();
    }

    private static UiActionC2SPacket packet(String action, String element, String event, String value) {
        return new UiActionC2SPacket(SESSION, action, element, event, value);
    }

    /** 以前は {@code server:} だけが付いたままの字句と、クリックの位置が届き、{@code sword} はどこにも無かった。 */
    @Test
    @DisplayName("onclick=\"server:名前:引数\" の引数が、値として届く")
    void theWrittenArgumentArrives() {
        load("<button id=\"go\" onclick=\"server:teleport:spawn\">Go</button>");
        click("go");
        assertEquals(List.of(packet("teleport", "go", "onclick", "spawn")), sent);
    }

    @Test
    @DisplayName("data-forward-action=\"名前:引数\" の引数も、値として届く")
    void theDeclaredArgumentArrives() {
        load("<button id=\"buy\" data-forward=\"click\" data-forward-action=\"buy:sword\"><span id=\"label\">Buy</span></button>");
        click("label");
        assertEquals(List.of(packet("buy", "buy", "onclick", "sword")), sent, "子孫から届いても、宣言した要素の id");
    }

    @Test
    @DisplayName("送る値を選んだ宣言では、選んだ値が届く")
    void theChosenPayloadArrives() {
        load("<button id=\"buy\" data-forward=\"click:target\" data-forward-action=\"buy:sword\"><span id=\"label\">Buy</span></button>");
        click("label");
        assertEquals(List.of(packet("buy", "buy", "onclick", "label")), sent, "target はイベントの対象要素の id");
    }

    /** テンプレートを世界の面に貼ると、以前は {@code buy:sword} が名前のまま届き、{@code onAction("buy")} に当たらなかった。 */
    @Test
    @DisplayName("テンプレートの面の動作も、名前と引数に分かれて届く")
    void aTemplateSurfaceSplitsItsActions() {
        com.nishiyu.enderframelib.client.template.ClientTemplateManager.registerTemplate("mymod:shop", "<button id='b' onclick='buy:sword'>b</button>");
        try {
            FromServer.openSurface("mymod:shop", SESSION, new net.minecraft.nbt.CompoundTag(), 200, 100);
            click("b");
            assertEquals(List.of(packet("buy", "b", "onclick", "sword")), sent);
        } finally {
            com.nishiyu.enderframelib.client.template.ClientTemplateManager.clearCache();
        }
    }

    @Test
    @DisplayName("クライアントのリスナーが preventDefault した宣言のイベントは、サーバーへ送られない")
    void preventDefaultKeepsADeclaredEventOffTheNetwork() {
        load("<button id=\"buy\" data-forward=\"click\" data-forward-action=\"buy\">Buy</button>");
        node("buy").addEventListener("click", Event::preventDefault);
        click("buy");
        assertEquals(List.of(), sent);
    }

    @Test
    @DisplayName("宣言していない種別のイベント・値の欄・server: の付かない動作は、サーバーへ送られない")
    void whatIsNotDeclaredStaysOnTheClient() {
        load("<button id=\"buy\" data-forward=\"dblclick\" data-forward-action=\"buy\">Buy</button>"
                + "<button id=\"local\" onclick=\"open_inventory\">Go</button><input id=\"name\">");
        click("buy");
        click("local");
        node("name").dispatchEvent(SessionTesting.event(node("name").getOwnerDocument(), "input"));
        assertEquals(List.of(), sent);
    }

    @Test
    @DisplayName("ローカルのルータが処理した server: アクションを、ここで重ねて送らない")
    void locallyRoutedServerActionIsNotSentTwice() {
        List<String> localActions = new ArrayList<>();
        ClientScreenInteractionManager.IClientEventCallback recorder = (session, elementId, eventName, action, value) -> {
            localActions.add(action);
            return true;
        };
        ClientScreenInteractionManager.setClientEventCallback(recorder);
        try {
            load("<button id=\"go\" onclick=\"server:teleport\">Go</button>");
            click("go");
            assertEquals(List.of("server:teleport"), localActions);
            assertEquals(List.of(), sent);
        } finally {
            ClientScreenInteractionManager.removeClientEventCallback(recorder);
        }
    }

    @Test
    @DisplayName("1 つのパケットに書けない長さの操作は、送らない（書くと例外で接続が切れる）")
    void anActionTooLongToWriteIsNotSent() {
        load("<p>x");
        SessionContext session = ClientWebManager.getSession(SESSION);
        session.input().sendUiEvent("e", "oninput", "note", "x".repeat(UiActionC2SPacket.MAX_VALUE + 1));
        assertEquals(List.of(), sent);
        session.input().sendUiEvent("e", "oninput", "note", "x");
        assertEquals(1, sent.size());
    }

    @Test
    @DisplayName("クライアントだけで開いた HUD を毎フレーム更新しても、パケットは 1 つも出ない")
    void clientOnlyHudUpdatedEveryFrameSendsNoPackets() {
        load("<div id=\"hud\"><span id=\"fps\">0</span><div id=\"bar\" style=\"width:10px;height:4px\"></div></div>");
        SessionContext session = ClientWebManager.getSession(SESSION);
        Document document = session.dom();
        int[] frame = {0};
        Runnable[] nextFrame = new Runnable[1];
        nextFrame[0] = () -> ClientScheduler.requestAnimationFrame(SESSION, timestamp -> {
            frame[0]++;
            document.getElementById("fps").setTextContent(String.valueOf(frame[0]));
            document.getElementById("bar").setAttribute("style", "width:" + (10 + frame[0]) + "px;height:4px");
            document.getElementById("hud").setAttribute("data-frame", String.valueOf(frame[0]));
            session.view().requestFrame();
            ClientScreenInteractionManager.ensureSynced(SESSION);
            nextFrame[0].run();
        });
        nextFrame[0].run();
        for (int i = 0; i < 240; i++) SessionTesting.step(session, 1000 + i * 16L);

        assertEquals(240, frame[0], "全フレームで更新が走ったこと");
        assertEquals("240", document.getElementById("fps").getTextContent());
        assertEquals(List.of(), sent, "クライアント駆動の文書の更新はネットワークに出ない");
    }
}
