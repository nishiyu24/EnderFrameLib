package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * フェーズ H3: AbstractEnderContainerScreen の Headless State 連携テスト。
 * テンプレート ID と instanceId を指定した初期化、Vanilla スロット同期、
 * UIState/ReactiveStateStore バインディング、アクションルーティングを検証。
 */
public class HeadlessContainerScreenTest {

    private static final String TEMPLATE_ID = "mymod:crusher_screen";
    private static final String INSTANCE_ID = "block:50,64,80";

    private static final Unsafe UNSAFE;

    static {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
        } catch (Throwable ignored) {
        }

        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new RuntimeException("Failed to obtain Unsafe", e);
        }
    }

    private final AtomicReference<CustomPacketPayload> lastSent = new AtomicReference<>();

    private DummyMenu menu;
    private Inventory inventory;
    private Container container;
    private Slot inputSlot;
    private Slot outputSlot;

    @BeforeEach
    void setUp() {
        lastSent.set(null);
        ServerLink.use(lastSent::set);

        ClientTemplateManager.clearCache();
        ClientWebManager.clearSession(INSTANCE_ID);

        // テスト用機械コンテナテンプレート
        // スロット 0: left=60px, top=100px, width=18px, height=18px
        // スロット 1: left=120px, top=100px, width=18px, height=18px
        String html = """
                <html>
                <head>
                    <style>
                        body {
                            margin: 0;
                            padding: 0;
                        }
                        .slot-box {
                            position: absolute;
                            width: 18px;
                            height: 18px;
                        }
                    </style>
                </head>
                <body>
                    <div id="container-root" style="position: relative; width: 800px; height: 600px;">
                        <span id="machine-status" data-bind="status">{{status}}</span>
                        <span id="progress-text">{{progress}}</span>
                        <div id="slot-input" class="slot-box" data-slot="0" style="left: 60px; top: 100px;"></div>
                        <div id="slot-output" class="slot-box" data-slot="1" style="left: 120px; top: 100px;"></div>
                        <button id="action-btn" onclick="server:start_process">Start</button>
                    </div>
                </body>
                </html>
                """;
        ClientTemplateManager.registerTemplate(TEMPLATE_ID, html);

        // DummyMenu と Slot の準備
        menu = new DummyMenu(1);
        container = new SimpleContainer(2);
        inputSlot = menu.addTestSlot(container, 0, 0, 0);
        outputSlot = menu.addTestSlot(container, 1, 0, 0);

        try {
            inventory = (Inventory) UNSAFE.allocateInstance(Inventory.class);
            Field itemsField = Inventory.class.getDeclaredField("items");
            itemsField.setAccessible(true);
            itemsField.set(inventory, NonNullList.withSize(36, ItemStack.EMPTY));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** 以前は、コンテナ画面の {@code state} がセッションのストアそのものなので、直後の文書の入れ替えで結びが消えた（EF2-2）。 */
    @Test
    @DisplayName("registerWebActions で結んだ値と見張りは、テンプレートの読み込みの後も届く")
    void screenBindingsSurviveTheDocumentLoad() {
        AtomicReference<String> status = new AtomicReference<>("IDLE");
        AtomicReference<String> watched = new AtomicReference<>();
        AbstractEnderContainerScreen<DummyMenu> screen = new AbstractEnderContainerScreen<>(
                menu, inventory, Component.literal("Test"), TEMPLATE_ID, INSTANCE_ID) {
            @Override
            protected void registerWebActions() {
                state().bind("status", status::get);
                state().watch("progress", watched::set);
            }
        };
        screen.reloadWebUI();
        var session = ClientWebManager.getSession(INSTANCE_ID);
        com.nishiyu.enderframelib.client.SessionTesting.step(session, 1000);
        status.set("RUNNING");
        ScreenTesting.syncToDom(screen);
        com.nishiyu.enderframelib.client.SessionTesting.step(session);
        assertEquals("RUNNING", com.nishiyu.enderframelib.client.SessionTesting.read(session, () -> session.element("machine-status").getTextContent()));
        screen.state().set("progress", 5);
        assertEquals("5", watched.get());

        try {
            screen.removed(); // メニューが閉じたので、画面も閉じる: 結びを残さない
        } catch (NullPointerException ignored) {
            // Minecraft の無い試験: 上位クラスの後始末
        }
        status.set("STOPPED");
        session.stateStore().syncToDom();
        assertEquals("RUNNING", screen.state().get("status"));
    }

    /** テンプレートが読めない画面は、前は何も映さず、ログにだけ書いた（EF5-3）。 */
    @Test
    void aMissingTemplateIsRememberedForTheNotice() {
        ClientTemplateManager.clearCache();
        TestMachineContainerScreen screen = new TestMachineContainerScreen(menu, inventory, Component.literal("x"), "nowhere:panel", INSTANCE_ID);
        screen.support().load(true);
        com.nishiyu.enderframelib.client.SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        com.nishiyu.enderframelib.client.SessionTesting.step(session);
        assertEquals("nowhere:panel", com.nishiyu.enderframelib.client.SessionTesting.missingTemplate(session));
        ClientTemplateManager.registerTemplate("nowhere:panel", "<p>here</p>");
        screen.support().load(true);
        com.nishiyu.enderframelib.client.SessionTesting.step(session);
        org.junit.jupiter.api.Assertions.assertNull(com.nishiyu.enderframelib.client.SessionTesting.missingTemplate(session));
    }

    /** 以前は、F5 でも覚えた HTML を使い回した（EF6-1）。 */
    @Test
    void f5ReadsTheTemplateFileAgain() {
        AtomicReference<String> file = new AtomicReference<>("<p id=p>old</p>");
        ClientTemplateManager.clearCache();
        ClientTemplateManager.addSource(id -> id.equals("mymod:enderframe_ui/file.html") ? com.nishiyu.enderframelib.resource.SourcedText.own(file.get()) : null);
        TestMachineContainerScreen screen = new TestMachineContainerScreen(menu, inventory, Component.literal("x"), "mymod:file", INSTANCE_ID);
        screen.support().load(true);
        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        SessionTesting.step(session);
        file.set("<p id=p>new</p>");
        com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.CURRENT.developerMode = true;
        screen.support().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_F5, 0, 0);
        SessionTesting.step(session);
        assertEquals("new", SessionTesting.read(session, () -> session.element("p").getTextContent()));
    }

    @AfterEach
    void tearDown() {
        com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.CURRENT.developerMode = false;
        ClientTemplateManager.clearSources();
        ServerLink.use(null);
        ClientWebManager.clearSession(INSTANCE_ID);
        ClientTemplateManager.clearCache();
    }

    private static class DummyMenu extends AbstractContainerMenu {
        public DummyMenu(int containerId) {
            super(null, containerId);
        }

        @Override
        public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(@NotNull Player player) {
            return true;
        }

        public Slot addTestSlot(Container container, int slot, int x, int y) {
            Slot s = new Slot(container, slot, x, y);
            this.addSlot(s);
            return s;
        }
    }

    private static class TestMachineContainerScreen extends AbstractEnderContainerScreen<DummyMenu> {
        public TestMachineContainerScreen(DummyMenu menu, Inventory inventory, Component title, String templateId, String instanceId) {
            super(menu, inventory, title, templateId, instanceId, 800, 600);
            // ページの 1 CSS px が GUI の 1 単位になる窓
            setViewportMarginRatio(1f);
            width = 800;
            height = 600;
        }

        // buildInitialHtml() の実装は不要（デフォルト実装が提供される）
    }

    @Test
    @DisplayName("テンプレート ID と instanceId を指定して初期化し、DOM が展開され HeadlessState フラグが立つこと")
    void testTemplateScreenInitialization() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(
                menu, inventory, Component.literal("Test Machine"), TEMPLATE_ID, INSTANCE_ID);

        assertEquals(TEMPLATE_ID, screen.getTemplateId());
        assertEquals(INSTANCE_ID, screen.getWebSessionId());

        // UI をロード
        screen.reloadWebUI();

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session, "セッションが作成されていること");
        assertEquals(SessionKind.TEMPLATE, session.kind(), "HeadlessState であること");
        assertNotEquals(SessionKind.SERVER, session.kind(), "DOM はクライアントローカルであること");

        Document root = session.dom();
        assertNotNull(root, "DOM ツリーが展開されていること");
        assertNotNull(root.getElementById("slot-input"));
        assertNotNull(root.getElementById("slot-output"));
    }

    @Test
    @DisplayName("Vanilla スロット位置が DOM の要素位置に自動同期されること ")
    void testVanillaSlotSynchronization() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(
                menu, inventory, Component.literal("Test Machine"), TEMPLATE_ID, INSTANCE_ID);

        // 初期状態ではスロット位置は (0, 0)
        assertEquals(0, inputSlot.x);
        assertEquals(0, inputSlot.y);
        assertEquals(0, outputSlot.x);
        assertEquals(0, outputSlot.y);

        screen.reloadWebUI();
        ScreenTesting.placeSlots(screen);

        // 期待スロット位置:
        // inputSlot (slot 0): left=60, top=100, width=18, height=18
        // slot 中心寄せ: Math.round(60 + (18 - 16)/2) = 61
        //                Math.round(100 + (18 - 16)/2) = 101
        assertEquals(61, inputSlot.x, "Slot 0 の X 座標が DOM 要素の位置に同期していること");
        assertEquals(101, inputSlot.y, "Slot 0 の Y 座標が DOM 要素の位置に同期していること");

        // outputSlot (slot 1): left=120, top=100
        // slot 中心寄せ: Math.round(120 + 1) = 121, Math.round(100 + 1) = 101
        assertEquals(121, outputSlot.x, "Slot 1 の X 座標が DOM 要素の位置に同期していること");
        assertEquals(101, outputSlot.y, "Slot 1 の Y 座標が DOM 要素の位置に同期していること");
    }

    /** EF8-4: 枠の置き方と、枠が押下を取るかは、画面を継ぐ MOD が変えられる。 */
    @Test
    @DisplayName("画面を継ぐ MOD は、枠を自分で置き、枠の上の押下をページへ渡せる")
    void aScreenCanPlaceItsSlotsAndLetThePageHaveThePress() {
        ClientTemplateManager.registerTemplate(TEMPLATE_ID, """
                <body style="margin:0"><div data-slot="0" onclick="server:under" style="width:40px;height:40px"></div></body>""");
        TestMachineContainerScreen screen = new TestMachineContainerScreen(menu, inventory, Component.literal("Test"), TEMPLATE_ID, INSTANCE_ID) {
            @Override
            protected void placeSlots() {
                super.placeSlots();
                moveSlot(outputSlot, 300, 40);
            }

            @Override
            protected Slot slotAt(double mouseX, double mouseY) {
                return null;
            }
        };
        screen.width = 800;
        screen.height = 600;
        screen.reloadWebUI();
        ScreenTesting.placeSlots(screen);
        assertEquals(12, inputSlot.x, "ページが決める枠は、そのまま");
        assertEquals(300, outputSlot.x);
        assertEquals(40, outputSlot.y);

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        SessionTesting.step(session);
        var at = screen.toScreenRect(20, 20, 0, 0);
        assertTrue(screen.mouseClicked(at.getX(), at.getY(), 0), "枠の上でも、ページが押下を受ける");
        screen.support().mouseReleased(20, 20, 0);
        SessionTesting.step(session);
        assertInstanceOf(UiActionC2SPacket.class, lastSent.get());
        assertEquals("under", ((UiActionC2SPacket) lastSent.get()).action());
    }

    /** 同じメニューを、ほかの画面も使う。Minecraft の持ち物のメニューは、ワールドにいる間ずっと 1 つ（EF8-7）。 */
    @Test
    @DisplayName("画面が表示から外れると、動かした枠がメニューの決めた位置に戻る")
    void slotsGoBackWhenTheScreenLeaves() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(menu, inventory, Component.literal("Test"), TEMPLATE_ID, INSTANCE_ID) {
            @Override
            protected void placeSlots() {
                super.placeSlots();
                moveSlot(outputSlot, 300, 40);
            }
        };
        for (int i = 0; i < 2; i++) { // 2 回目は、もう 1 度出したとき
            screen.reloadWebUI();
            ScreenTesting.placeSlots(screen);
            assertEquals(61, inputSlot.x);
            assertEquals(300, outputSlot.x);
            try {
                screen.removed();
            } catch (NullPointerException ignored) {
                // AbstractContainerScreen#removed は、試験には無い Minecraft のエンティティを使う
            }
            assertEquals(List.of(0, 0, 0, 0), List.of(inputSlot.x, inputSlot.y, outputSlot.x, outputSlot.y));
        }
    }

    @Test
    @DisplayName("screen.state とパケット受信による UIState バインディングが DOM へ自動反映されること")
    void testStateBindingSynchronization() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(
                menu, inventory, Component.literal("Test Machine"), TEMPLATE_ID, INSTANCE_ID);
        screen.reloadWebUI();

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);

        // 1. screen.state().set による更新
        screen.state().set("status", "Heating");
        screen.state().set("progress", "25%");
        ScreenTesting.syncToDom(screen);

        Element statusNode = session.dom().getElementById("machine-status");
        Element progressNode = session.dom().getElementById("progress-text");

        assertEquals("Heating", statusNode.getTextContent());
        assertEquals("25%", progressNode.getTextContent());

        // 2. サーバーから StateDeltaS2CPacket を受信した際の連動
        CompoundTag delta = new CompoundTag();
        delta.putString("status", "Crushing");
        delta.putString("progress", "80%");

        FromServer.change(INSTANCE_ID, delta);

        assertEquals("Crushing", statusNode.getTextContent());
        assertEquals("80%", progressNode.getTextContent());
        assertEquals("Crushing", screen.state().get("status"), "screen.state にも値が同期されていること");
    }

    @Test
    @DisplayName("Headless Container 画面内のボタンクリックで UiActionC2SPacket が送信されること")
    void testActionRoutingFromContainerScreen() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(
                menu, inventory, Component.literal("Test Machine"), TEMPLATE_ID, INSTANCE_ID);
        screen.reloadWebUI();

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);

        Element btn = session.dom().getElementById("action-btn");
        assertNotNull(btn);

        // クリックイベントを発火
        btn.dispatchEvent(SessionTesting.clickEvent(session.dom()));

        assertEquals(new UiActionC2SPacket(INSTANCE_ID, "start_process", "action-btn", "onclick", ""), lastSent.get());
    }

    @Test
    @DisplayName("メニューがもう開いていないのに Screen#removed() が呼ばれると（サーバーが閉じた）見終わったと知らせること")
    void aRemovedContainerScreenStopsViewing() {
        TestMachineContainerScreen screen = new TestMachineContainerScreen(
                menu, inventory, Component.literal("Test Machine"), TEMPLATE_ID, INSTANCE_ID);
        screen.reloadWebUI();

        try {
            screen.removed();
        } catch (NullPointerException ignored) {
            // AbstractContainerScreen#removed は Minecraft インスタンスを参照する。
            // ヘッドレス環境では未初期化だが、知らせはその前に送出済み
        }

        assertEquals(new StopViewingC2SPacket(INSTANCE_ID, 0), lastSent.get());
    }
}
