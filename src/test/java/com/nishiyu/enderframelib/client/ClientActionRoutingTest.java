package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.gui.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import io.github.bulixengine.web.Element;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 頁の動作がサーバーへ届く形。テンプレートの状態でも、手元の HTML でも、同じ {@link UiActionC2SPacket} になる（EF8-2。以前は 2 種類の
 * パケットがあり、名前と引数の分け方も違っていた）。
 */
public class ClientActionRoutingTest {

    private static final String TEMPLATE_ID = "mymod:crusher_ctrl";
    private static final String INSTANCE_ID = "block:10,20,30";

    private final List<CustomPacketPayload> sent = new ArrayList<>();

    /** 最後に送った動作。 */
    private UiActionC2SPacket last() {
        assertFalse(sent.isEmpty(), "動作が送られていること");
        return assertInstanceOf(UiActionC2SPacket.class, sent.getLast());
    }

    @BeforeEach
    void setUp() {
        ClientScreenInteractionManager.setServerSender(sent::add);

        ClientTemplateManager.clearCache();
        ClientWebManager.clearSession(INSTANCE_ID);

        String html = """
                <html>
                <body>
                    <div id="controls">
                        <button id="power-btn" onclick="server:toggle_power">Power</button>
                        <button id="forward-btn" data-forward="click" data-forward-action="switch_mode">Mode</button>
                        <input id="name-input" type="text" oninput="server:rename">
                    </div>
                </body>
                </html>
                """;
        ClientTemplateManager.registerTemplate(TEMPLATE_ID, html);
    }

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerSender(null);
        ClientWebManager.clearSession(INSTANCE_ID);
        ClientTemplateManager.clearCache();
    }

    @Test
    @DisplayName("Headless State 上で server:action が UiActionC2SPacket にルーティングされること")
    void testHeadlessStateButtonActionRouting() {
        // 画面をオープン
        FromServer.open(TEMPLATE_ID, INSTANCE_ID, new CompoundTag());

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);
        assertEquals(SessionKind.TEMPLATE, session.kind());

        Element powerBtn = session.dom().getElementById("power-btn");
        assertNotNull(powerBtn);

        // クリックイベントを発火
        powerBtn.dispatchEvent(SessionTesting.clickEvent(session.dom()));

        assertEquals(List.of(new UiActionC2SPacket(INSTANCE_ID, "toggle_power", "power-btn", "onclick", "")), sent, "server: は外して送る");
    }

    /**
     * 画面を開いているときは画面のルータが {@code server:} アクションを受け取る。そこでイベントの文脈を捨てて
     * {@code rpc} と空の値で送っていたため、実機（runClient + 専用サーバー）でサーバーが入力値を受け取れなかった。
     */
    @Test
    @DisplayName("画面を開いた状態でも server:action に要素 ID・イベント名・入力値が付くこと")
    void testScreenRouterKeepsEventContext() {
        FromServer.open(TEMPLATE_ID, INSTANCE_ID, new CompoundTag());
        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);
        AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal("t"), INSTANCE_ID, 800, 600) {
            @Override
            protected String buildInitialHtml() {
                return null;
            }
        };
        try {
            Element input = session.dom().getElementById("name-input");
            input.setAttribute("value", "Crusher #2");
            input.dispatchEvent(SessionTesting.event(session.dom(), "input"));

            assertEquals(new UiActionC2SPacket(INSTANCE_ID, "rename", "name-input", "oninput", "Crusher #2"), last());

            session.dom().getElementById("power-btn").dispatchEvent(SessionTesting.clickEvent(session.dom()));
            assertEquals(new UiActionC2SPacket(INSTANCE_ID, "toggle_power", "power-btn", "onclick", ""), last());
        } finally {
            screen.getUiDelegate().onClose();
        }
    }

    @Test
    @DisplayName("Headless State 上で data-forward が UiActionC2SPacket にルーティングされること")
    void testHeadlessStateDataForwardActionRouting() {
        FromServer.open(TEMPLATE_ID, INSTANCE_ID, new CompoundTag());
        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);

        Element forwardBtn = session.dom().getElementById("forward-btn");
        assertNotNull(forwardBtn);

        forwardBtn.dispatchEvent(SessionTesting.clickEvent(session.dom()));

        assertEquals(INSTANCE_ID, last().instanceId());
        assertEquals("switch_mode", last().action());
    }

    /** 差し替えて後で戻すもの（JEI など）があるので、外れただけでは送らない（EF2-1）。 */
    @Test
    @DisplayName("Headless State 画面が表示から外れたまま戻らないと、見終わったとサーバーへ知らせること")
    void aTemplateScreenThatDoesNotComeBackStopsViewing() {
        FromServer.open(TEMPLATE_ID, INSTANCE_ID, new CompoundTag());
        assertNotNull(ClientWebManager.getSession(INSTANCE_ID));
        AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal("t"), INSTANCE_ID, 800, 600);
        screen.reloadWebUI();
        HiddenScreens screens = new HiddenScreens();
        screens.tick(screen, 1000);

        screen.removed();
        screens.tick(null, 1050);
        assertEquals(List.of(), sent, "外れただけでは閉じない");

        screens.tick(null, 1050 + HiddenScreens.GRACE_MS);
        assertEquals(List.of(new StopViewingC2SPacket(INSTANCE_ID, FromServer.lastSync())), sent);
    }

    @Test
    @DisplayName("手元の HTML の画面を閉じても、サーバーへ何も送らないこと")
    void closingALocalPageSendsNothing() {
        String localId = "local_session_close";
        ClientWebManager.clearSession(localId);
        SessionContext session = ClientWebManager.getOrCreateSession(localId);
        session.loadLocalHtml("<div>local</div>", 800, 600);

        new EnderScreenDelegate(localId, session.stateStore()).closeScreen();

        assertEquals(List.of(), sent);
        ClientWebManager.clearSession(localId);
    }

    @Test
    @DisplayName("手元の HTML の動作も、同じ形で届くこと")
    void aLocalPageSendsTheSamePacket() {
        String id = "local_session_1";
        ClientWebManager.clearSession(id);
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.loadLocalHtml("<div><button id='btn' onclick='server:do_something'>Local</button></div>", 800, 600);
        session.dom().getElementById("btn").dispatchEvent(SessionTesting.clickEvent(session.dom()));
        assertEquals(List.of(new UiActionC2SPacket(id, "do_something", "btn", "onclick", "")), sent);
        ClientWebManager.clearSession(id);
    }

    /**
     * HUD 用と GUI 画面用の {@link EnderScreenDelegate} が同時に存在するとき、コールバックが static の 1 本なので
     * 後から作った方が先の方を上書きし、先の画面のアクションが届かなくなる（監査 2026-10-25）。
     * コールバックはセッション単位（{@code SessionInput} が保持）なので、互いに上書きしない（Phase 1 / T8）。
     */
    @Test
    @DisplayName("複数画面の同時稼働: 後から開いた画面が先の画面のイベント配送を上書きしないこと")
    void testConcurrentDelegatesKeepOwnCallbacks() {
        String hudId = "concurrent_hud";
        String guiId = "concurrent_gui";
        String html = "<div><button id='go' onclick='do_it'>Go</button></div>";
        ClientWebManager.clearSession(hudId);
        ClientWebManager.clearSession(guiId);
        SessionContext hud = ClientWebManager.getOrCreateSession(hudId);
        SessionContext gui = ClientWebManager.getOrCreateSession(guiId);
        hud.loadLocalHtml(html, 800, 600);
        gui.loadLocalHtml(html, 800, 600);

        java.util.concurrent.atomic.AtomicInteger hudHits = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger guiHits = new java.util.concurrent.atomic.AtomicInteger();
        EnderScreenDelegate hudDelegate = new EnderScreenDelegate(hudId, hud.stateStore());
        hudDelegate.onAction("do_it", hudHits::incrementAndGet);
        EnderScreenDelegate guiDelegate = new EnderScreenDelegate(guiId, gui.stateStore());
        guiDelegate.onAction("do_it", guiHits::incrementAndGet);
        try {
            hud.dom().getElementById("go").dispatchEvent(SessionTesting.clickEvent(hud.dom()));
            assertEquals(1, hudHits.get(), "後から GUI 画面を作っても HUD のアクションが届くこと");
            assertEquals(0, guiHits.get());

            gui.dom().getElementById("go").dispatchEvent(SessionTesting.clickEvent(gui.dom()));
            assertEquals(1, guiHits.get());

            guiDelegate.onClose();
            hud.dom().getElementById("go").dispatchEvent(SessionTesting.clickEvent(hud.dom()));
            assertEquals(2, hudHits.get(), "GUI 画面を閉じても HUD のイベント配送が壊れないこと");
        } finally {
            hudDelegate.onClose();
            guiDelegate.onClose();
            ClientWebManager.clearSession(hudId);
            ClientWebManager.clearSession(guiId);
        }
    }
}
