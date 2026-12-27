package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 表示から外れた画面の寿命（EF2-1）。JEI のレシピのように、画面を別の画面へ差し替えて後で戻すものがある。外れただけでは閉じず、戻らないと
 * 分かったら（コンテナはメニューが閉じたら、ほかは戻る先でなくなって少し経ったら）閉じる。
 */
class ScreenComebackTest {
    private static final String TEMPLATE = "mymod:comeback";
    private static final String MACHINE = "block:1,2,3";
    private static final String PAGE = "<html><body><input id='name'><button id='go' onclick='go'>go</button></body></html>";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final List<CustomPacketPayload> sent = new ArrayList<>();
    private final HiddenScreens hidden = new HiddenScreens();
    /** 今 Minecraft が表示している画面（{@code Minecraft#screen} の代わり）と、その時刻。 */
    private Screen shown;
    private double now = 1000;

    @BeforeEach
    void setUp() {
        ClientScreenInteractionManager.setServerSender(sent::add);
        ClientTemplateManager.registerTemplate(TEMPLATE, """
                <html><body><span id="status">{{status}}</span><button id="start" onclick="server:start">Start</button></body></html>""");
    }

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerSender(null);
        ClientTemplateManager.clearCache();
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
    }

    // ------------------------------------------------------------------
    // Minecraft の代わり
    // ------------------------------------------------------------------

    /** {@code Minecraft#setScreen} と同じ順: 前の画面を外し、次の画面を組む。 */
    private void setScreen(Screen next) {
        if (shown != null && shown != next) removed(shown);
        shown = next;
        if (next instanceof AbstractEnderContainerScreen<?> machine) ScreenTesting.init(machine);
        else if (next instanceof AbstractEnderScreen page) ScreenTesting.init(page);
        tick(50);
    }

    private static void removed(Screen screen) {
        try {
            screen.removed();
        } catch (NullPointerException ignored) {
            // コンテナの上位のクラスは Minecraft の実体を見る（試験には無い）
        }
    }

    /** {@code ms} 経ったところでゲームの 1 tick。 */
    private void tick(double ms) {
        now += ms;
        hidden.tick(shown, now);
    }

    private void pass(double ms) {
        for (double t = 0; t < ms; t += 500) tick(500);
    }

    private static SessionContext session(String id) {
        return ClientWebManager.getSession(id);
    }

    private long closes() {
        return sent.stream().filter(StopViewingC2SPacket.class::isInstance).count();
    }

    private static final class Menu extends AbstractContainerMenu {
        Menu() {
            super(null, 1);
        }

        @Override
        public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(@NotNull Player player) {
            return true;
        }
    }

    /** 機械の画面（テンプレートと、サーバーの状態）。 */
    private static final class Machine extends ScreenTesting.MenuScreen<Menu> {
        Machine() {
            super(new Menu(), inventory(), Component.literal("machine"), TEMPLATE, MACHINE, 200, 100);
        }

        private static Inventory inventory() {
            return new Inventory(null);
        }
    }

    /** 自分で頁を持つ、コンテナでない画面。 */
    private static final class Page extends AbstractEnderScreen {
        int pressed;

        Page(String id) {
            super(Component.literal(id), id, 200, 100);
        }

        @Override
        protected String buildInitialHtml() {
            return PAGE;
        }

        @Override
        protected void registerWebActions() {
            onAction("go", () -> pressed++);
        }

        void press() {
            SessionContext s = session(getWebSessionId());
            s.onLogic(() -> s.element("go").dispatchEvent(SessionTesting.clickEvent(s.dom())));
        }
    }

    /** ほかの MOD の画面（JEI のレシピ・確認の画面など）。 */
    private static Screen other() {
        return new Screen(Component.literal("other")) {};
    }

    private static void delta(String status) {
        CompoundTag tag = new CompoundTag();
        tag.putString("status", status);
        FromServer.change(MACHINE, tag);
    }

    private static String status() {
        SessionContext s = session(MACHINE);
        return SessionTesting.read(s, () -> s.element("status").getTextContent());
    }

    // ------------------------------------------------------------------
    // コンテナ: 閉じるのは、メニューが閉じたとき
    // ------------------------------------------------------------------

    @Test
    @DisplayName("レシピの画面から戻っても、機械の値は届き続け、ボタンが効く")
    void aMachineKeepsWorkingAfterARecipeScreen() {
        Machine machine = new Machine();
        setScreen(machine);
        delta("10%");
        SessionContext before = session(MACHINE);

        setScreen(other());
        pass(60_000);
        assertEquals(0, closes(), "レシピを見ている間に閉じたと送ると、サーバーは値を送るのをやめ、ボタンを断る");
        delta("50%");

        setScreen(machine);
        assertSame(before, session(MACHINE));
        assertEquals("50%", status(), "隠れていた間の変化");
        delta("60%");
        assertEquals("60%", status());
        before.onLogic(() -> before.element("start").dispatchEvent(SessionTesting.clickEvent(before.dom())));
        assertEquals("start", assertInstanceOf(UiActionC2SPacket.class, sent.getLast()).action());
        assertEquals(0, closes());
    }

    @Test
    @DisplayName("レシピの画面の裏でメニューが閉じたら、閉じたと 1 度だけ送り、セッションを消す")
    void aMachineClosesWhenItsMenuEndsBehindAnotherScreen() {
        Machine machine = new Machine();
        setScreen(machine);
        setScreen(other());
        machine.menuOpen = false; // サーバーがコンテナを閉じた
        setScreen(null);
        pass(1000);
        assertEquals(1, closes());
        assertNull(session(MACHINE));
    }

    @Test
    @DisplayName("Esc でも、サーバーが閉じたときも、閉じたと 1 度だけ送り、セッションを消す")
    void closingAMachineTellsTheServerOnce() {
        for (boolean esc : new boolean[] {true, false}) {
            sent.clear();
            Machine machine = new Machine();
            setScreen(machine);
            machine.menuOpen = false;
            if (esc) {
                try {
                    machine.onClose();
                } catch (NullPointerException ignored) {
                    // 上位のクラスは Minecraft の実体を見る
                }
            }
            setScreen(null);
            pass(10_000);
            assertEquals(1, closes(), esc ? "Esc" : "サーバーが閉じた");
            assertNull(session(MACHINE), esc ? "Esc" : "サーバーが閉じた");
        }
    }

    // ------------------------------------------------------------------
    // コンテナでない画面: 戻る先でなくなってから少し待つ
    // ------------------------------------------------------------------

    @Test
    @DisplayName("上に開いた画面から戻ったら、何分経っていても、打った字が残っている")
    void aParentScreenKeepsWhatWasTyped() {
        Page page = new Page("comeback-parent");
        setScreen(page);
        SessionContext s = session("comeback-parent");
        s.onLogic(() -> ((HTMLInputElement) s.element("name")).setValue("typed"));
        setScreen(other());
        setScreen(other());
        pass(300_000);
        setScreen(page);
        assertSame(s, session("comeback-parent"));
        assertEquals("typed", SessionTesting.read(s, () -> ((HTMLInputElement) s.element("name")).getValue()));
        page.press();
        assertEquals(1, page.pressed);
    }

    @Test
    @DisplayName("前の画面へ戻るか画面が無くなったら、少し待ってからセッションを消す")
    void aLeftScreenIsClosedAfterAShortWait() {
        Screen menu = other();
        for (Screen next : new Screen[] {menu, null}) {
            setScreen(menu);
            Page page = new Page("comeback-left");
            setScreen(page);
            setScreen(next); // 閉じる口（onClose）を通らずに離れた
            pass(HiddenScreens.GRACE_MS - 1000);
            assertNotNull(session("comeback-left"), "すぐ出し直すものがあるので少し待つ");
            pass(2000);
            assertNull(session("comeback-left"));
        }
    }

    @Test
    @DisplayName("消した後に同じ画面を出し直しても、頁を読み直して動く")
    void aClosedScreenCanBeShownAgain() {
        Page page = new Page("comeback-again");
        setScreen(page);
        setScreen(null);
        pass(10_000);
        assertNull(session("comeback-again"));
        setScreen(page);
        page.press();
        assertEquals(1, page.pressed);
        pass(10_000);
        assertNotNull(session("comeback-again"), "表示している画面は消さない");
    }

    @Test
    @DisplayName("差し替えを 100 回くり返しても、セッションが増えない")
    void replacingScreensDoesNotPileUpSessions() {
        int before = ClientWebManager.sessions().size();
        for (int i = 0; i < 100; i++) setScreen(new Page("comeback-pile-" + i));
        pass(10_000);
        int left = ClientWebManager.sessions().size() - before;
        assertTrue(left <= HiddenScreens.MAX_BEHIND + 1, "残ったセッション " + left);
        setScreen(null);
        pass(10_000);
        assertEquals(before, ClientWebManager.sessions().size());
    }

    /** サーバーが {@code openUi} で開いた画面（{@code ServerPackets} が開くものと同じ）。 */
    private static AbstractEnderScreen openTemplate(String id) {
        FromServer.open(TEMPLATE, id, new CompoundTag());
        return new AbstractEnderScreen(Component.literal("EnderFrame UI"), id, 200, 100);
    }

    private static void esc(Screen screen) {
        try {
            screen.onClose();
        } catch (NullPointerException ignored) {
            // 上位のクラスは Minecraft の実体を見る
        }
    }

    @Test
    @DisplayName("テンプレートの画面を開いて閉じるのをくり返しても、セッションが増えない（EF2-15）")
    void closingATemplateScreenClosesItsSession() {
        int before = ClientWebManager.sessions().size();
        for (int i = 0; i < 100; i++) {
            AbstractEnderScreen screen = openTemplate("comeback-template-" + i);
            ScreenTesting.init(screen);
            esc(screen);
        }
        assertEquals(before, ClientWebManager.sessions().size());
        assertEquals(100, closes(), "閉じたとサーバーに知らせる");
    }

    @Test
    @DisplayName("ブロックに貼った状態の画面は、同じ状態の GUI を閉じても残る（EF2-15）")
    void closingATemplateScreenKeepsTheSurface() {
        FromServer.openSurface(TEMPLATE, MACHINE, new CompoundTag(), 200, 100);
        AbstractEnderScreen screen = openTemplate(MACHINE);
        ScreenTesting.init(screen);
        esc(screen);
        assertNotNull(session(MACHINE));
        delta("90%");
        assertEquals("90%", status());
    }

    // ------------------------------------------------------------------
    // 1 つのセッションを分け合う
    // ------------------------------------------------------------------

    @Test
    @DisplayName("先に開いた画面の片付けは、同じセッションを使う後の画面に触らない")
    void anOlderScreenDoesNotCloseTheSessionOfANewerOne() {
        FromServer.open(TEMPLATE, MACHINE, new CompoundTag());
        AbstractEnderScreen plain = new AbstractEnderScreen(Component.literal("plain"), MACHINE, 200, 100); // openUi が開く画面
        ScreenTesting.init(plain);
        shown = plain;
        tick(50);
        Machine machine = new Machine(); // 続けてサーバーがコンテナを開いた
        setScreen(machine);
        pass(20_000);
        assertEquals(0, closes());
        delta("70%");
        assertEquals("70%", status());
    }

    @Test
    @DisplayName("世界の画面にも映している状態は、機械の画面を閉じても残る")
    void closingAMachineKeepsTheSurfaceInTheWorld() {
        FromServer.openSurface(TEMPLATE, MACHINE, new CompoundTag(), 200, 100);
        Machine machine = new Machine();
        setScreen(machine);
        machine.menuOpen = false;
        setScreen(null);
        pass(10_000);
        assertEquals(0, closes(), "サーバーの閲覧者は面と画面で 1 つなので、閉じたと送ると面の値も止まる");
        assertNotNull(session(MACHINE));
        delta("80%");
        assertEquals("80%", status());
    }

    // ------------------------------------------------------------------
    // クライアントの API が開いたセッション: 持ち主が閉じる
    // ------------------------------------------------------------------

    @Test
    @DisplayName("MOD がクライアントの API で開いたセッションは、画面が外れても持ち主が閉じるまで残る")
    void aSessionOwnedByAModIsNotClosedByWaiting() {
        Page page = new Page("comeback-owned");
        ClientWebManager.getOrCreateSession("comeback-owned").markClientOwned();
        setScreen(page);
        setScreen(null);
        pass(20_000);
        assertNotNull(session("comeback-owned"));
        assertFalse(session("comeback-owned").view().isClosed());
    }
}
