package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.ScreenTesting;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.resource.McResourceText;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.DOMRect;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lwjgl.glfw.GLFW;

/**
 * 画面の 2 つの基底の型（{@code AbstractEnderScreen}・{@code AbstractEnderContainerScreen}）は、ページの扱いが同じ（EF8-5）。同じ試験を、両方の型で
 * 動かす。片方にしかないもの（アイテムの枠・レシピビューア・メニューの寿命）は、ここには書かない。
 */
class BothScreensTest {
    private static final String ID = "both_screens";
    private static final String TEMPLATE = "mymod:both";
    /** 窓の大きさ。ページ（200×100）は、1 でない倍率で中央に置かれる。 */
    private static final int WINDOW_W = 640, WINDOW_H = 400;
    private static final String PAGE = """
            <body style="margin:0;font-size:10px">
            <button id="go" onclick="go" style="position:absolute;left:0;top:0;width:60px;height:20px">go</button>
            <button id="pick" onclick="pick:3" style="position:absolute;left:70px;top:0;width:60px;height:20px">pick</button>
            <button id="buy" onclick="server:buy:sword" style="position:absolute;left:140px;top:0;width:60px;height:20px">buy</button>
            <input id="name" data-model="name" style="position:absolute;left:0;top:30px;width:100px;height:20px">
            <div id="list" style="position:absolute;left:110px;top:30px;width:80px;height:20px;overflow:auto"><div style="height:400px"></div></div>
            <p id="n">{{n}}</p><p id="typed">{{name}}</p>
            </body>""";

    /** 画面を継ぐ MOD が書くもの。2 つの型で同じ。 */
    private static final class Mod {
        @Nullable String html = PAGE;
        @Nullable ResourceLocation file;
        /** {@code registerWebActions} で足すもの。 */
        Consumer<EnderScreen> wiring = screen -> { };
        final List<String> heard = new ArrayList<>();
        int wired;
    }

    /** 画面を継ぐ MOD だけが呼べる口。 */
    private interface Both {
        void reload();
    }

    private static final class Plain extends AbstractEnderScreen implements Both {
        private final Mod mod;

        Plain(Mod mod) {
            super(Component.literal("plain"), ID, 200, 100);
            this.mod = mod;
            setHtmlResource(mod.file);
        }

        @Override public void reload() { reloadWebUI(); }

        @Override protected @Nullable String buildInitialHtml() { return mod.html; }

        @Override
        protected void registerWebActions() {
            mod.wired++;
            onAction("go", () -> mod.heard.add("go"));
            onActionPrefix("pick:", rest -> mod.heard.add("pick " + rest));
            mod.wiring.accept(this);
        }

        @Override protected void onWebAction(String action, ElementHandle clicked, int button) { mod.heard.add("action " + action + " " + button); }

        @Override protected void onWebInputChanged(String id, String text) { mod.heard.add(id + "=" + text); }

        @Override protected void onWebInputSubmitted(String id, String text) { mod.heard.add("enter " + id + "=" + text); }

        @Override protected void onWebDrop(String dragged, String target, String action) { mod.heard.add(dragged + ">" + target + " " + action); }
    }

    private static final class Menu extends AbstractContainerMenu {
        Menu() { super(null, 1); }

        @Override public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) { return ItemStack.EMPTY; }

        @Override public boolean stillValid(@NotNull Player player) { return true; }
    }

    private static final class Container extends ScreenTesting.MenuScreen<Menu> implements Both {
        private final Mod mod;

        Container(Mod mod) {
            super(new Menu(), new Inventory(null), Component.literal("container"), null, ID, 200, 100);
            this.mod = mod;
            setHtmlResource(mod.file);
        }

        @Override public void reload() { reloadWebUI(); }

        @Override protected @Nullable String buildInitialHtml() { return mod.html; }

        @Override
        protected void registerWebActions() {
            mod.wired++;
            onAction("go", () -> mod.heard.add("go"));
            onActionPrefix("pick:", rest -> mod.heard.add("pick " + rest));
            mod.wiring.accept(this);
        }

        @Override protected void onWebAction(String action, ElementHandle clicked, int button) { mod.heard.add("action " + action + " " + button); }

        @Override protected void onWebInputChanged(String id, String text) { mod.heard.add(id + "=" + text); }

        @Override protected void onWebInputSubmitted(String id, String text) { mod.heard.add("enter " + id + "=" + text); }

        @Override protected void onWebDrop(String dragged, String target, String action) { mod.heard.add(dragged + ">" + target + " " + action); }
    }

    @Nested
    class PlainScreen extends Common {
        @Override <T extends Screen & EnderScreen & Both> T create(Mod mod) { return cast(new Plain(mod)); }
    }

    @Nested
    class ContainerScreen extends Common {
        @Override <T extends Screen & EnderScreen & Both> T create(Mod mod) { return cast(new Container(mod)); }
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object screen) { return (T) screen; }

    /** 両方の型で動かす試験。 */
    @ExtendWith(MinecraftTestBootstrap.class)
    abstract static class Common {
        final Mod mod = new Mod();
        final List<CustomPacketPayload> sent = new ArrayList<>();
        final HiddenScreens hidden = new HiddenScreens();
        private Screen shown;
        private double now = 1000;

        abstract <T extends Screen & EnderScreen & Both> T create(Mod mod);

        @BeforeEach
        void start() {
            ServerLink.use(sent::add);
            ClientScreenInteractionManager.setEnableDefaultUiSounds(false);
        }

        @AfterEach
        void stop() {
            EnderFrameBuiltInConfig.CURRENT.developerMode = false;
            ClientScreenInteractionManager.setEnableDefaultUiSounds(true);
            ServerLink.use(null);
            ClientWebManager.clearSession(ID);
            ClientTemplateManager.clearCache();
            McResourceText.client(null);
        }

        // ------------------------------------------------------------------ Minecraft の代わり

        /** 画面を出す（{@code Minecraft#setScreen} と同じ順）。null は、画面を消すこと。 */
        <T extends Screen & Both> void show(@Nullable T next) {
            leave();
            shown = next;
            if (next != null) {
                next.width = WINDOW_W;
                next.height = WINDOW_H;
                init(next);
            }
            pass(50);
            if (next != null) step();
        }

        static void init(Screen screen) {
            if (screen instanceof AbstractEnderContainerScreen<?> container) ScreenTesting.init(container);
            else ScreenTesting.init((AbstractEnderScreen) screen);
        }

        /** 別の MOD の画面が上に出た。 */
        void cover() {
            leave();
            shown = new Screen(Component.literal("other")) { };
            pass(50);
        }

        private void leave() {
            Screen was = shown;
            if (was != null) quietly(was::removed);
        }

        void pass(double ms) {
            for (double until = now + ms; now < until; ) {
                now = Math.min(until, now + 500);
                hidden.tick(shown, now);
            }
        }

        void esc(Screen screen) {
            quietly(screen::onClose);
            leave();
            shown = null;
        }

        /** 上位のクラスは、試験には無い Minecraft のエンティティを、ページの仕事の後に見る。 */
        static void quietly(Runnable minecraft) {
            try {
                minecraft.run();
            } catch (NullPointerException ignored) {
                // Minecraft のエンティティが無い
            }
        }

        static @Nullable SessionContext session() { return ClientWebManager.getSession(ID); }

        /** 論理の 1 フレーム。 */
        static SessionContext step() {
            SessionContext s = session();
            SessionTesting.step(s);
            return s;
        }

        static String text(String id) {
            SessionContext s = step();
            return SessionTesting.read(s, () -> s.element(id).getTextContent());
        }

        /** 要素 {@code id} の中央の、窓の上の点。 */
        static double[] at(EnderScreen screen, String id) {
            step();
            DOMRect r = screen.elementBounds(id);
            assertNotNull(r, id);
            var p = screen.toScreenRect((int) (r.getX() + r.getWidth() / 2), (int) (r.getY() + r.getHeight() / 2), 0, 0);
            return new double[] {p.getX(), p.getY()};
        }

        static <T extends Screen & EnderScreen> void click(T screen, String id) {
            double[] p = at(screen, id);
            assertTrue(screen.mouseClicked(p[0], p[1], 0), id);
            quietly(() -> screen.mouseReleased(p[0], p[1], 0));
            step();
        }

        static void type(Screen screen, String text) {
            for (char c : text.toCharArray()) assertTrue(screen.charTyped(c, 0));
        }

        static CompoundTag n(int value) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("n", value);
            return tag;
        }

        // ------------------------------------------------------------------ 入力と、MOD が聞くもの

        @Test
        @DisplayName("押した動作・打った文字・Enter が、画面を継ぐ MOD に届く")
        void theModHearsWhatThePlayerDoes() {
            var screen = create(mod);
            show(screen);
            click(screen, "go");
            click(screen, "pick");
            assertEquals(List.of("action go 0", "go", "action pick:3 0", "pick 3"), mod.heard);
            mod.heard.clear();

            click(screen, "buy");
            assertEquals(List.of("action server:buy:sword 0"), mod.heard);
            assertEquals(List.of(new UiActionC2SPacket(ID, "buy", "buy", "onclick", "sword")), sent);
            mod.heard.clear();

            click(screen, "name");
            type(screen, "ab");
            assertTrue(screen.support().editing());
            quietly(() -> screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));
            assertEquals(List.of("name=a", "name=ab", "enter name=ab", "name=ab"), mod.heard); // 最後は、Enter で確定した change
            assertEquals("ab", screen.getInputValue("name"));
            assertEquals("ab", screen.state().get("name"));
            assertEquals("ab", text("typed"));

            assertTrue(screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "編集中の Esc は、画面を閉じずに欄を抜ける");
            step();
            assertFalse(screen.support().editing());
        }

        @Test
        @DisplayName("引いて落とした結果が、画面を継ぐ MOD に届く")
        void theModHearsADrop() {
            mod.html = """
                    <body style="margin:0"><div id="a" draggable="true" style="position:absolute;left:0;top:0;width:40px;height:40px"></div>
                    <div id="b" data-dropzone="bag" ondrop="put" style="position:absolute;left:100px;top:0;width:60px;height:60px"></div></body>""";
            var screen = create(mod);
            show(screen);
            double[] from = at(screen, "a"), to = at(screen, "b");
            screen.mouseClicked(from[0], from[1], 0);
            for (int i = 1; i <= 4; i++) {
                double x = from[0] + (to[0] - from[0]) * i / 4, y = from[1] + (to[1] - from[1]) * i / 4;
                screen.mouseDragged(x, y, 0, 0, 0);
                step();
            }
            quietly(() -> screen.mouseReleased(to[0], to[1], 0));
            step();
            assertTrue(mod.heard.stream().anyMatch(h -> h.startsWith("a>b ")), mod.heard.toString());
        }

        @Test
        @DisplayName("ホイールは、ポインターの下の一覧を動かす")
        void theWheelScrollsTheListUnderThePointer() {
            var screen = create(mod);
            show(screen);
            double[] p = at(screen, "list");
            assertTrue(screen.mouseScrolled(p[0], p[1], 0, -1));
            for (int i = 0; i < 30; i++) step(); // 1 目盛りは減速して動く
            SessionContext s = session();
            assertTrue(SessionTesting.read(s, () -> s.element("list").getScrollTop()) > 0);
        }

        // ------------------------------------------------------------------ ページの読み込みと大きさ

        @Test
        @DisplayName("窓の大きさが変わっても、ページを読み直さない")
        void resizingKeepsThePage() {
            var screen = create(mod);
            show(screen);
            click(screen, "name");
            type(screen, "typed");
            var before = session().dom();
            float scale = screen.getGuiScaleFactor();
            quietly(() -> screen.resize(null, WINDOW_W / 2, WINDOW_H / 2));
            step();
            assertSame(before, session().dom());
            assertEquals("typed", screen.getInputValue("name"));
            assertEquals(1, mod.wired);
            assertEquals(scale / 2, screen.getGuiScaleFactor(), 0.01);
            mod.heard.clear();
            click(screen, "go");
            assertEquals(List.of("action go 0", "go"), mod.heard, "押す場所は、新しい大きさに合う");
        }

        @Test
        @DisplayName("ページを読み直すと、動作を 1 度だけつなぎ直し、値は残る")
        void readingAgainWiresTheScreenOnce() {
            var screen = create(mod);
            show(screen);
            screen.state().set("n", 5);
            var before = session().element("go");
            screen.reload();
            step();
            assertNotSame(before, session().element("go"));
            assertEquals(2, mod.wired);
            assertEquals("5", text("n"));
            click(screen, "go");
            assertEquals(List.of("action go 0", "go"), mod.heard);
        }

        @Test
        @DisplayName("F5 は、開発者モードでだけ効く")
        void readingAgainByKeyNeedsTheSetting() {
            var screen = create(mod);
            show(screen);
            quietly(() -> screen.keyPressed(GLFW.GLFW_KEY_F5, 0, 0));
            assertEquals(1, mod.wired);
            EnderFrameBuiltInConfig.CURRENT.developerMode = true;
            assertTrue(screen.keyPressed(GLFW.GLFW_KEY_F5, 0, 0));
            assertEquals(2, mod.wired);
        }

        @Test
        @DisplayName("資源パックのファイルからページを読み、変わったら読み直す")
        void aPageIsReadFromAFile() {
            Map<String, String> files = new HashMap<>(Map.of("mymod:ui/map.html", "<p id=p>old</p>"));
            McResourceText.client(name -> com.nishiyu.enderframelib.resource.SourcedText.own(files.get(name)));
            mod.html = null;
            mod.file = ResourceLocation.parse("mymod:ui/map.html");
            var screen = create(mod);
            show(screen);
            assertEquals("old", text("p"));
            files.put("mymod:ui/map.html", "<p id=p>new</p>");
            PageRefresh.refresh(screen);
            assertEquals("new", text("p"));
            assertEquals(2, mod.wired);
        }

        // ------------------------------------------------------------------ 開閉

        @Test
        @DisplayName("手元のページの画面を閉じると、セッションも閉じ、サーバーへは何も送らない")
        void closingALocalPageClosesItsSession() {
            var screen = create(mod);
            show(screen);
            esc(screen);
            assertNull(session());
            assertEquals(List.of(), sent);
        }

        @Test
        @DisplayName("サーバーの状態の画面を閉じると、見終わったと 1 度だけ知らせる")
        void closingAServerPageTellsTheServerOnce() {
            var screen = openTemplate();
            esc(screen);
            pass(20_000);
            assertNull(session());
            assertEquals(1, sent.stream().filter(StopViewingC2SPacket.class::isInstance).count());
        }

        @Test
        @DisplayName("上の画面から戻ると、打った文字も値も残り、ボタンが 1 度だけ効く")
        void comingBackKeepsThePage() {
            var screen = create(mod);
            show(screen);
            click(screen, "name");
            type(screen, "typed");
            screen.state().set("n", 1);
            SessionContext before = session();
            cover();
            pass(60_000);
            screen.state().set("n", 2);
            show(screen);
            assertSame(before, session());
            assertEquals("typed", screen.getInputValue("name"));
            assertEquals("2", text("n"));
            mod.heard.clear();
            click(screen, "go");
            assertEquals(List.of("action go 0", "go"), mod.heard);
        }

        // ------------------------------------------------------------------ 値（state）

        /** サーバーが開いたテンプレートを、この画面で出す（同じページを、面にも貼っておける）。 */
        <T extends Screen & EnderScreen & Both> T openTemplate() {
            mod.html = null;
            ClientTemplateManager.registerTemplate(TEMPLATE, PAGE);
            FromServer.open(TEMPLATE, ID, n(1));
            T screen = create(mod);
            show(screen);
            return screen;
        }

        @Test
        @DisplayName("サーバーの値は、state から読め、watch に届く")
        void serverValuesReachTheScreen() {
            List<String> watched = new ArrayList<>();
            mod.wiring = s -> s.state().watch("n", watched::add);
            var screen = openTemplate();
            assertEquals("1", screen.state().get("n"));
            FromServer.change(ID, n(2));
            assertEquals("2", screen.state().get("n"));
            assertEquals(List.of("2"), watched);
            assertEquals("2", text("n"));
        }

        @Test
        @DisplayName("サーバーの値・画面の値・打った値は、書いた順に 1 つの watch に届く。Esc は 1 回目で欄を抜け、2 回目は画面が受ける")
        void valuesFromEverySideArriveInOrder() {
            List<String> watched = new ArrayList<>();
            mod.wiring = s -> s.state().watch("n", watched::add).watch("name", watched::add);
            var screen = openTemplate();
            FromServer.change(ID, n(2));
            screen.state().set("n", 10);
            FromServer.change(ID, n(3));
            click(screen, "name");
            type(screen, "a");
            step();
            assertEquals(List.of("2", "10", "3", "a"), watched);
            assertEquals("3 a", text("n") + " " + text("typed"));
            assertTrue(screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
            step();
            assertFalse(screen.support().editing());
            sent.clear();
            quietly(() -> screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
            pass(20_000);
            assertNull(session(), "2 回目の Esc で閉じる");
            FromServer.change(ID, n(4));
            assertEquals(4, watched.size(), "閉じた後は届かない");
        }

        @Test
        @DisplayName("画面とサーバーが同じ値を書いたら、後に書いた方がページに出る。読み直しても戻らない")
        void theLastWriterWins() {
            var screen = openTemplate();
            screen.state().set("n", 10);
            FromServer.change(ID, n(20));
            assertEquals("20", text("n"));
            assertEquals("20", screen.state().get("n"));
            screen.reload();
            assertEquals("20", text("n"), "読み直しで、前に画面が入れた値に戻さない");
            screen.state().set("n", 10);
            assertEquals("10", text("n"), "前に入れたのと同じ値でも、書けば出る");
        }

        @Test
        @DisplayName("論理の側が後で回っても、ページに出る値と state の値は同じ")
        void thePageShowsWhatTheStateHolds() {
            ArrayDeque<Runnable> logic = new ArrayDeque<>();
            Executor was = ClientLogicThreads.executor();
            ClientLogicThreads.use(logic::add);
            try {
                var screen = create(mod);
                init(screen);
                SessionContext s = session();
                while (!logic.isEmpty()) logic.poll().run();
                FromServer.change(ID, n(2)); // 届いたが、まだ当てていない
                screen.state().set("n", 1);
                while (!logic.isEmpty()) logic.poll().run();
                assertEquals(screen.state().get("n"), s.element("n").getTextContent());
            } finally {
                ClientLogicThreads.use(was);
            }
        }

        @Test
        @DisplayName("bind の読み口は、描く前にだけ読む（サーバーの値が届いたときに、論理のスレッドで読まない）")
        void suppliersAreReadOnlyBeforeAFrame() {
            AtomicInteger reads = new AtomicInteger();
            mod.wiring = s -> s.state().bind("fps", reads::incrementAndGet);
            var screen = openTemplate();
            int before = reads.get();
            FromServer.change(ID, n(2));
            FromServer.open(TEMPLATE, ID, n(3));
            assertEquals(before, reads.get());
            screen.support().beforeFrame();
            assertEquals(before + 1, reads.get());
        }

        @Test
        @DisplayName("watch は Minecraft のスレッドで呼ぶ")
        void watchersRunOnTheGameThread() {
            List<String> watched = new ArrayList<>();
            mod.wiring = s -> {
                s.state().watch("n", watched::add);
                s.state().watch("name", watched::add);
            };
            var screen = openTemplate();
            click(screen, "name");
            ArrayDeque<Runnable> game = new ArrayDeque<>();
            ClientLogicThreads.useGame(game::add);
            try {
                FromServer.change(ID, n(2));
                type(screen, "a");
                assertEquals(List.of(), watched);
                while (!game.isEmpty()) game.poll().run();
                assertEquals(List.of("2", "a"), watched);
            } finally {
                ClientLogicThreads.useGame(Runnable::run);
            }
        }

        @Test
        @DisplayName("watch の知らせが遅れて届いても、古い値で終わらない")
        void aLateNoticeDoesNotBringBackAnOldValue() {
            List<String> watched = new ArrayList<>();
            mod.wiring = s -> s.state().watch("n", watched::add);
            var screen = openTemplate();
            ArrayDeque<Runnable> game = new ArrayDeque<>();
            ClientLogicThreads.useGame(game::add);
            FromServer.change(ID, n(2)); // 知らせは、Minecraft のスレッドの列で待つ
            ClientLogicThreads.useGame(Runnable::run);
            screen.state().set("n", 3); // その間に、画面が入れた
            while (!game.isEmpty()) game.poll().run();
            assertEquals(List.of("3"), watched);
        }

        @Test
        @DisplayName("結びは、隠れている間は残り、画面を閉じると外れる（ページが面に残っていても）")
        void bindingsEndWhenTheScreenCloses() {
            List<String> watched = new ArrayList<>();
            AtomicInteger reads = new AtomicInteger();
            mod.wiring = s -> s.state().bind("fps", reads::incrementAndGet).watch("n", watched::add);
            ClientTemplateManager.registerTemplate(TEMPLATE, PAGE);
            FromServer.openSurface(TEMPLATE, ID, n(1), 200, 100);
            var screen = openTemplate();
            cover();
            FromServer.change(ID, n(2));
            assertEquals(List.of("2"), watched, "上の画面（色を選ぶ画面など）が替えた値も、下の画面に届く");
            show(screen);
            FromServer.change(ID, n(3));
            assertEquals(List.of("2", "3"), watched, "戻っても、つなぎは 1 つ");

            esc(screen);
            assertNotNull(session(), "面が映している");
            int before = reads.get();
            FromServer.change(ID, n(4));
            session().stateStore().syncToDom();
            assertEquals(List.of("2", "3"), watched);
            assertEquals(before, reads.get());
            assertEquals("4", text("n"));
        }

        @Test
        @DisplayName("閉じた後に同じ画面を出し直しても、画面が入れた値が出て、その後の値も届く")
        void valuesSurviveAClosedSession() {
            mod.wiring = s -> s.state().set("title", "map");
            var screen = create(mod);
            var state = screen.state(); // MOD は、欄に持っていてもよい
            state.set("n", 7).setList("rows", List.of(Map.of("a", "1")));
            show(screen);
            esc(screen);
            assertNull(session());
            state.set("late", "x");
            show(screen);
            assertEquals("7", text("n"));
            state.set("n", 8);
            assertEquals("8", text("n"));
            assertEquals("8", screen.state().get("n"));
            assertEquals("x", session().stateStore().get("late"));
        }

        @Test
        @DisplayName("同じセッションの 2 つの画面は、値を分け合い、結びは今の画面のものだけになる")
        void twoScreensShareTheValues() {
            List<String> first = new ArrayList<>(), second = new ArrayList<>();
            mod.wiring = s -> s.state().watch("n", first::add);
            var one = create(mod);
            show(one);
            one.state().set("n", 1);
            Mod other = new Mod();
            other.wiring = s -> s.state().watch("n", second::add);
            var two = create(other);
            show(two);
            assertEquals("1", two.state().get("n"));
            two.state().set("n", 2);
            assertEquals("2", one.state().get("n"));
            assertEquals(List.of("1"), first);
            assertEquals(List.of("2"), second);
            pass(20_000); // 前の画面の片付けは、後の画面の結びに触らない
            two.state().set("n", 3);
            assertEquals(List.of("2", "3"), second);
        }
    }
}
