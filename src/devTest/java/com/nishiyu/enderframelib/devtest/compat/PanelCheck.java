package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLSelectElement;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * F12 のパネルの実機の確認（EF13-12。ゲームの画面と時間は {@link GamePanelCheck}）。{@code panel} は全てのボタンを押して結果を見る。{@code overlap} は、ツールチップ・通知・サンプルのデスクトップの窓・JEI
 * （{@code -PefJei}）が重なっても隠れないことを画素で見る。{@code shapes} は、ページの無いワールド・小さい窓・幅の変更・要素の多いページを撮る。
 */
final class PanelCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    static final String PANEL = "enderframelib_devtools:panel";
    static final String SHOP = "panel:shop";
    private static final String HUD = "panel_hud";
    private static final Path TEST = MC.gameDirectory.toPath().resolve("enderframelib/tests/devtest_tested.json"), KIT = MC.gameDirectory.toPath().resolve("enderframe_devkit");
    private static final AtomicInteger bought = new AtomicInteger();
    /** 押したボタン（{@code onclick} の値）。 */
    private static final TreeSet<String> pressed = new TreeSet<>();

    private PanelCheck() {}

    // ------------------------------------------------------------------ パネルを読み、押す

    private static @Nullable SessionContext panel() { return ClientWebManager.getSession(PANEL); }

    static <T> T read(Function<SessionContext, T> logic, T none) {
        SessionContext panel = panel();
        if (panel == null) return none;
        try {
            T got = panel.ask(() -> logic.apply(panel)).orTimeout(5, TimeUnit.SECONDS).join();
            return got == null ? none : got;
        } catch (RuntimeException e) {
            return none;
        }
    }

    static String text(String selector) { return read(p -> p.dom().querySelector(selector) == null ? "" : p.dom().querySelector(selector).getTextContent().strip(), ""); }

    static boolean has(String selector) { return read(p -> p.dom().querySelector(selector) != null && p.dom().querySelector(selector).getBoundingClientRect().getWidth() > 0, false); }

    /** 要素の真ん中（左へ寄せて 40 px まで）と、その要素を送るボックスの上下。パネルのページの px。 */
    static double[] box(String selector) {
        double[] at = read(p -> {
            Element e = p.dom().querySelector(selector), scroll = e == null ? null : e.closest(".scroll");
            if (e == null || e.getBoundingClientRect().getWidth() <= 0) return null;
            var r = e.getBoundingClientRect();
            var s = scroll == null ? null : scroll.getBoundingClientRect();
            return new double[] {r.getX() + Math.min(40, r.getWidth() / 2), r.getY() + r.getHeight() / 2, s == null ? 0 : s.getY(), s == null ? p.height() : s.getY() + s.getHeight()};
        }, null);
        if (at == null) throw new IllegalStateException("パネルに " + selector + " が無い");
        return at;
    }

    /** パネルのページの px を、GUI の座標へ。 */
    static double[] gui(double x, double y) {
        SessionContext panel = panel();
        return on(() -> {
            double k = MC.getWindow().getGuiScaledHeight() / (double) panel.height();
            return new double[] {SharedWindow.of(MC.getWindow()).enderframelib$pixels() * (double) MC.getWindow().getGuiScaledWidth() / MC.getWindow().getWidth() - (panel.width() - x) * k, y * k};
        });
    }

    /** 見える所までホイールで送り、本物の入力の口で押す。 */
    static void press(String selector) {
        double[] at = box(selector);
        for (int i = 0; i < 40 && (at[1] < at[2] + 6 || at[1] > at[3] - 6); i++) {
            OnPage.move(gui(at[0], (at[2] + at[3]) / 2));
            double way = at[1] < at[2] + 6 ? 1 : -1;
            doing(() -> OsInput.wheel(way));
            sleep(60);
            at = box(selector);
        }
        String action = read(p -> p.dom().querySelector(selector).getAttribute("onclick"), "");
        if (!action.isEmpty()) pressed.add(action);
        OnPage.click(gui(at[0], at[1]));
        sleep(150);
    }

    /** 木の行の要素の数。 */
    private static int rows() {
        return read(p -> {
            int n = 0;
            for (var row : p.dom().querySelectorAll("#tree_rows .row")) n++;
            return n;
        }, 0);
    }

    static void button(String action) { press("[onclick='" + action + "']"); }

    static boolean shows(String action) { return has("[onclick='" + action + "']"); }

    /** ツールを動かし、答えの行を返す（{@code expected} が出るまで待つ）。 */
    private static String tool(String name, String expected) {
        button("tool:" + name);
        until(() -> text(".output .scroll").matches("(?s).*(" + expected + ").*"), 8000);
        return text(".output .scroll");
    }

    static void f12() {
        doing(() -> key(InputConstants.KEY_F12));
        frames(3);
    }

    /** 画面もパネルも閉じる（画面の無い所では、1 度目の F12 でカーソルがパネルへ移り、2 度目で閉じる）。 */
    static void shut() {
        closeAll();
        for (int i = 0; i < 3 && panel() != null; i++) {
            f12();
            frames(5);
        }
        closeAll();
    }

    /** 欄で選んである物（ページの ID か {@code game:}）。 */
    static String looking() { return read(p -> ((HTMLSelectElement) p.dom().querySelector("select")).getValue(), ""); }

    static boolean opened() { return until(() -> panel() != null && panel().frame().hasScene() && has(".tabs button"), 5000); }

    private static double screenWidth() { return on(() -> (double) MC.getWindow().getGuiScaledWidth()); }

    private static double screenHeight() { return on(() -> (double) MC.getWindow().getGuiScaledHeight()); }

    /** パネルの左の端（GUI の単位と、窓の画素）。 */
    static double left() { return gui(0, 0)[0]; }

    static int leftPixels() {
        double left = left();
        return on(() -> (int) Math.round(left * MC.getWindow().getWidth() / MC.getWindow().getGuiScaledWidth()));
    }

    /** 窓の全体の幅（画素）。 */
    static int pixels() { return on(() -> SharedWindow.of(MC.getWindow()).enderframelib$pixels()); }

    /** ゲームの描く所の幅（画素）。Minecraft が答える窓の幅と、描いた絵の幅が同じかも見る。 */
    static int game() {
        int[] size = on(() -> new int[] {MC.getWindow().getWidth(), Picture.size()[0]});
        if (size[0] != size[1]) say(false, "窓の幅の答え %d と、描いた絵の幅 %d が違う", size[0], size[1]);
        return size[0];
    }

    /** ゲームが、パネルの左だけに描かれ、残りはパネルで埋まっている。 */
    static void divided(String when) {
        frames(3);
        int game = game(), all = pixels(), left = leftPixels();
        WindowShot shot = WindowShot.take();
        int back = 0, panel = 0;
        for (int y = 0; y < shot.height(); y += 7) for (int x = game + 2; x < all; x += 7) {
            panel++;
            int c = shot.at(x, y);
            if ((c >> 16 & 255) < 60 && (c >> 8 & 255) < 60 && (c & 255) < 70) back++;
        }
        int bar = shot.at(all - 6, 4), under = shot.at(all - 6, shot.height() - 4);
        say(game < all && Math.abs(game - left) <= 1 && shot.width() == all && back > panel * 0.6 && bar == 0x1D2329 && under == 0x14181D,
                "%s: ゲームはパネルの左だけ（ゲーム %d、パネルの左 %d、窓 %d 画素）、右はパネル（地 %d / %d、上の帯 %06X、下 %06X）", when, game, left, all, back, panel, bar, under);
    }

    static void whole(String when) { say(game() == pixels(), "%s: ゲームは窓の全体（%d / %d 画素）", when, game(), pixels()); }

    static void away() { OnPage.move(new double[] {2, 2}); }

    // ------------------------------------------------------------------ ページ

    static void shop() {
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.html("""
                <title>Shop</title><style>body{margin:0;background:#2b3a4a;color:white;font:16px sans-serif} h1{margin:12px;font-size:22px} #buy{margin:12px;padding:8px 20px;background:#2f8f5b;color:white}</style>
                <h1>Shop</h1><p>Gold: <span id=gold>{{gold}}</span></p><button id=buy onclick="server:buy">Buy</button><p><input id=name value=Alex></p>""").session(SHOP)).set("gold", 120)
                .onAction("buy", (who, data) -> bought.incrementAndGet()));
        until(() -> ClientWebManager.getSession(SHOP) != null && ClientWebManager.getSession(SHOP).frame().hasScene() && on(() -> MC.screen instanceof EnderScreen), 10_000);
        sleep(300);
    }

    static double[] page(String selector) {
        double[] at = OnPage.at(selector);
        if (at == null) throw new IllegalStateException("ページに " + selector + " が無い");
        return at;
    }

    static void closeAll() {
        doing(() -> MC.setScreen(null));
        until(() -> on(() -> MC.screen == null), 3000);
    }

    // ------------------------------------------------------------------ 全てのボタン

    static void run() throws Exception {
        String clipboard = on(() -> MC.keyboardHandler.getClipboard());
        Files.createDirectories(TEST.getParent());
        Files.deleteIfExists(TEST.resolveSibling("devtest_tested/panel.png")); // 前の回に認めた絵
        Files.writeString(TEST, "{\"page\": \"enderframelib:devtest_tested\", \"size\": [300, 260], \"values\": {\"gold\": 120}, \"steps\": [{\"expect\": \"#gold\", \"text\": \"120\"}, {\"shot\": \"panel\"}]}");
        try {
            shop();
            above();
            elements();
            pages();
            GamePanelCheck.time();
            KnownPagesCheck.steps();
            StyleCheck.steps();
            HtmlCheck.steps();
            shop();
            tools();
            inWorld();
            all();
        } finally {
            Files.deleteIfExists(TEST);
            doing(() -> MC.keyboardHandler.setClipboard(clipboard));
            shut();
        }
    }

    /** 上のボタン。 */
    private static void above() {
        say(panel() == null, "F12 を押すまで、パネルのページは無い");
        double before = page("#buy")[0];
        shot("panel-0-closed");
        f12();
        say(opened(), "F12 で開く");
        sleep(500);
        double wide = on(() -> (double) ((EnderScreen) MC.screen).getWebViewportBounds().getWidth());
        say(wide <= left() + 1, "ページは左へ寄る（ページの幅 %.0f、パネルの左 %.0f）", wide, left());
        away();
        divided("ページの画面");
        shot("panel-1-beside");
        button("side");
        sleep(400);
        say(on(() -> ((EnderScreen) MC.screen).getWebViewportBounds().getWidth()) > left() + 20, "「並べて表示」を切ると、ページの幅が元に戻る");
        whole("「並べて表示」を切ると");
        away();
        shot("panel-2-over");
        say(Math.abs(page("#buy")[0] - before) < 2, "ページの要素も、元の所");
        button("side");
        sleep(400);
        ClientWebManager.getSession(SHOP).onLogic(() -> ClientWebManager.getSession(SHOP).element("gold").setAttribute("data-kept", "yes"));
        button("reload");
        say(until(() -> "".equals(OnPage.read(s -> s.element("gold") == null ? "no" : String.valueOf(s.element("gold").getAttribute("data-kept") == null ? "" : "yes"), "no")) && OnPage.text("#gold").equals("120"), 5000),
                "「再読み込み」で、ページを初めから作り直し、サーバーの値は残る（%s）", OnPage.text("#gold"));
    }

    /** 選ぶ・木・細部。 */
    private static void elements() {
        button("pick");
        say(has("[onclick='pick'].on"), "「選択」が光る");
        double[] buy = page("#buy");
        OnPage.move(buy);
        sleep(400);
        shot("panel-3-picking");
        OnPage.click(buy);
        say(until(() -> text(".row.on").contains("id=\"buy\""), 3000), "押した要素の行が選ばれる: %s", text(".row.on"));
        say(bought.get() == 0 && !has("[onclick='pick'].on"), "選ぶ間の押下は、ページに届かない（%d 回）", bought.get());
        say(until(() -> text(".details").contains("padding"), 3000), "書いてあるスタイルが出る: %s", text(".details"));
        away();
        sleep(300);
        shot("panel-4-picked");
        button("detail:attributes");
        say(until(() -> text(".details").contains("server:buy"), 2000), "属性が出る: %s", text(".details"));
        button("detail:box");
        say(until(() -> has(".box .content"), 2000), "箱が出る: %s", text(".box"));
        shot("panel-5-box");
        button("detail:style");
        int rows = rows();
        press(".row:nth-child(2) .fold");
        say(until(() -> rows() != rows, 2000), "▸ で枝が開け閉めできる（%d 行から %d 行）", rows, rows());
        press(".row:nth-child(2) .fold");
        until(() -> rows() == rows, 2000);
        press(".row:nth-child(2)");
        say(until(() -> text(".row.on").contains("<html"), 2000), "行を押すと選ばれる: %s", text(".row.on"));
        doing(() -> key(InputConstants.KEY_DOWN));
        say(until(() -> !text(".row.on").contains("<html") && !text(".row.on").isEmpty(), 2000), "矢印のキーで次の行へ: %s", text(".row.on"));
        OnPage.click(page("#buy"));
        say(until(() -> bought.get() == 1, 3000), "選んでいなければ、ページのボタンは普通に押せる（%d 回）", bought.get());
        OnPage.click(page("#name"));
        OnPage.type("7");
        say(until(() -> "Alex7".equals(OnPage.read(s -> ((io.github.bulixengine.web.HTMLInputElement) s.element("name")).getValue(), "")), 2000), "ページの欄にも打てる（%s）",
                OnPage.read(s -> ((io.github.bulixengine.web.HTMLInputElement) s.element("name")).getValue(), ""));
    }

    /** ページの選択欄・ページを閉じる・エラーのタブ。 */
    private static void pages() {
        doing(() -> EnderFrameClientAPI.get().hud(Ui.html("<title>Gold HUD</title><p id=h style='position:absolute;left:4px;top:4px;colour:red'>HUD</p>").session(HUD)));
        say(until(() -> text("select").contains("Gold HUD"), 3000), "後から出たページも、欄に並ぶ: %s", text("select"));
        say(!text("select").contains("EnderFrame DevTools"), "パネル自身は並ばない");
        press("select");
        sleep(300);
        shot("panel-6-choosing");
        doing(() -> key(InputConstants.KEY_DOWN));
        doing(() -> key(InputConstants.KEY_RETURN));
        boolean chosen = until(() -> text("#tree_rows").contains("id=\"h\""), 3000);
        say(chosen, "欄で HUD のページを選べる: %s", text("#tree_rows"));
        button("tab:problems");
        say(until(() -> text(".bad").contains("colour"), 5000), "そのページのエラーが出る: %s", text(".bad"));
        shot("panel-7-problems");
        button("shut");
        say(until(() -> ClientWebManager.getSession(HUD) == null, 3000), "「ページを閉じる」で HUD が消える");
        say(on(() -> MC.screen instanceof EnderScreen) && until(() -> looking().equals(SHOP), 3000), "開いている画面は残り、欄は残ったページへ移る: %s", looking());
        button("tab:elements");
        say(until(() -> has("#tree"), 2000), "要素のタブへ戻れる");
    }

    /** ツールのタブ。画面を開いたまま押せるもの。 */
    private static void tools() throws Exception {
        button("tab:tools");
        say(until(() -> shows("tool:profile.start"), 3000) && !shows("tool:profile.stop"), "初めは、計測を始めるボタンだけが出る");
        away();
        shot("panel-8-tools");
        String on = tool("profile.start", ".+");
        say(until(() -> shows("tool:profile.report") && !shows("tool:profile.start"), 3000), "計測を始めると、始めるボタンが、見る・やめるに替わる: %s", on);
        sleep(1000);
        String report = tool("profile.report", "host ui frame");
        say(report.contains("surface") && !report.contains(PANEL), "表にはページだけが出て、パネル自身は出ない: %s", report);
        shot("panel-9-report");
        button("copy");
        say(on(() -> MC.keyboardHandler.getClipboard()).contains("host ui frame"), "答えをコピーできる");
        say(!tool("profile.reset", ".+").isEmpty(), "測り直す: %s", text(".output .scroll"));
        button("tool:profile.stop");
        say(until(() -> shows("tool:profile.start"), 3000), "やめると、元のボタンに戻る");
        say(!tool("problems", ".+").isEmpty(), "全てのページのエラー: %s", text(".output .scroll"));
        PagesCheck.server(p -> { });
        doing(() -> MC.gui.getChat().clearMessages(false));
        say(!tool("problems.server", ".+").isEmpty() && until(() -> !PagesCheck.chat().isEmpty(), 8000), "サーバーのエラーは、チャットに出る: %s / %s", text(".output .scroll"), PagesCheck.chat());
        String ran = tool("tests", "1.*1");
        say(ran.contains("panel"), "試験を動かす: %s", ran);
        say(!tool("tests.accept", ".+").isEmpty(), "撮った絵を認める: %s", text(".output .scroll"));
        String one = tool("test/devtest_tested", "1.*1");
        say(!one.isEmpty(), "試験を 1 つだけ動かす: %s", one);
        say(!tool("devkit", ".+").isEmpty() && until(() -> Files.exists(KIT), 5000), "型とリファレンスを書き出す: %s", text(".output .scroll"));
        for (String way : List.of("pages", "game", "off")) {
            tool("ai." + way, ".+");
            say(until(() -> has("[onclick='tool:ai." + way + "'].on"), 3000), "AI のツール: %s → %s", way, text(".output .scroll"));
            if (way.equals("game")) shot("panel-10-ai");
        }
        tool("ai.copy", ".+");
        say(on(() -> MC.keyboardHandler.getClipboard()).contains("mcp"), "AI のツールの設定をコピーできる: %s", text(".output .scroll"));
        button("tool:desktop");
        say(until(() -> on(() -> MC.screen != null && MC.screen.getClass().getSimpleName().equals("LinuxDesktopScreen")), 5000), "サンプルのデスクトップが開く");
        say(until(() -> has(".tabs button"), 3000), "移った先の画面にも、パネルは出たまま");
        button("hide");
        say(until(() -> panel() == null, 3000) && on(() -> MC.screen != null), "「閉じる」でパネルだけが消える");
        closeAll();
    }

    /** ワールドに物を置くツール。ページの無い所で開く。 */
    private static void inWorld() {
        command("clear @a", "tp @a 0.5 -60 0.5 0 0");
        frames(20);
        f12();
        say(opened() && on(() -> MC.screen != null && MC.screen.getClass().getSimpleName().equals("PanelScreen")), "ワールドでも F12 で開く");
        sleep(300);
        button("tab:tools");
        until(() -> shows("tool:rod"), 5000);
        shot("panel-11-world");
        tool("rod", "give");
        say(until(() -> held().contains("display_rod"), 3000), "制御棒をもらう: %s", held());
        String before = held();
        tool("item", "item");
        say(until(() -> !held().equals(before), 3000), "ページの付いたアイテムをもらう: %s", held());
        String refused = tool("place", ".+");
        say(!refused.contains("/ef dev place"), "ブロックを見ていなければ、置かずに言う: %s", refused);
        for (String step : List.of("wider", "taller", "narrower", "shorter", "wider")) button("tool:place." + step);
        say(until(() -> text("[data-if=can_place] .step").contains("4") && text("[data-if=can_place] .step").contains("2"), 2000), "置く画面の大きさを変える: %s", text("[data-if=can_place] .step"));
        command("tp @a 0.5 -60 0.5 0 40");
        frames(20);
        sleep(300);
        String placed = tool("place", "/ef dev place");
        AtomicInteger blocks = new AtomicInteger();
        say(until(() -> {
            blocks.set(0);
            PagesCheck.server(p -> net.minecraft.core.BlockPos.betweenClosed(-8, -60, -8, 8, -52, 8).forEach(at -> { if (!p.serverLevel().getBlockState(at).isAir()) blocks.incrementAndGet(); }));
            return blocks.get() == 8;
        }, 5000), "見ている面に、4 × 2 の画面を置く: %s（%d ブロック）", placed, blocks.get());
        sleep(1500);
        shot("panel-12-placed");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> on(() -> MC.screen == null), 3000) && panel() != null, "Esc で遊ぶのに戻り、パネルは出たまま");
        shut();
        say(panel() == null, "ワールドでも、F12 でパネルを閉じられる");
        command("fill -8 -60 -8 8 -52 8 minecraft:air", "clear @a", "tp @a 0.5 -60 0.5 0 0");
    }

    private static String held() {
        return on(() -> java.util.stream.IntStream.range(0, 36).mapToObj(i -> MC.player.getInventory().getItem(i)).filter(s -> !s.isEmpty()).map(Object::toString).toList().toString());
    }

    /** パネルの全てのボタンを、このスクリプトが押したか。 */
    private static void all() throws Exception {
        String html;
        try (var in = MC.getResourceManager().getResourceOrThrow(ResourceLocation.fromNamespaceAndPath("enderframelib_devtools", "enderframe_ui/panel.html")).open()) {
            html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> left = new ArrayList<>();
        for (Matcher m = Pattern.compile("onclick=\"([^\"{]+)").matcher(html); m.find(); ) if (pressed.stream().noneMatch(p -> p.startsWith(m.group(1)))) left.add(m.group(1));
        say(left.isEmpty() && pressed.size() > 30, "パネルのボタンを、全て押した（%d 個。残り %s）", pressed.size(), left);
    }

    // ------------------------------------------------------------------ 重なり

    static void overlap() throws Exception {
        shop();
        f12();
        opened();
        button("tab:tools");
        sleep(800);
        button("side"); // 重ねる形: ページも、ページの上に出る物も、パネルの下へ入る
        sleep(500);
        away();
        sleep(300);
        int[] alone = inside();
        doing(() -> SystemToast.add(MC.getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("A toast over the panel"), Component.literal("It must stay below the panel")));
        sleep(1200);
        shot("overlap-toast");
        same(alone, "通知");
        signs();
        closeAll();
        command("gamemode survival @a", "clear @a", "item replace entity @a container.17 with minecraft:diamond_sword[custom_name='\"A name that reaches the panel\"']");
        frames(10);
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        sleep(300);
        say(panel() != null, "ページの無い画面へ移っても、パネルは出たまま");
        sleep(800);
        away();
        int[] plain = inside();
        double[] slot = on(() -> {
            var screen = (InventoryScreen) MC.screen;
            var s = screen.getMenu().slots.stream().filter(each -> each.getItem().is(net.minecraft.world.item.Items.DIAMOND_SWORD)).findFirst().orElseThrow();
            return new double[] {screen.getGuiLeft() + s.x + 8, screen.getGuiTop() + s.y + 8};
        });
        OnPage.move(slot);
        frames(5);
        shot("overlap-tooltip");
        same(plain, "ツールチップ");
        OnPage.move(gui(100, 200));
        frames(5);
        say(on(() -> MC.screen instanceof InventoryScreen s && Optional.ofNullable(s.getSlotUnderMouse()).isEmpty()) || slot[0] < left(), "パネルの上では、下の枠を指さない");
        if (on(() -> ModList.get().isLoaded("jei"))) jei();
        closeAll();
        desktop();
        shut();
        command("gamemode creative @a", "clear @a");
    }

    /** AI のツールが押した所の枠だけは、安全の印なので、パネルよりも手前に出る。 */
    private static void signs() throws Exception {
        String clipboard = on(() -> MC.keyboardHandler.getClipboard());
        tool("ai.game", ".+");
        tool("ai.copy", ".+");
        double[] at = box("[onclick='tab:problems']"), gui = gui(at[0], at[1]);
        double scale = on(() -> MC.getWindow().getGuiScale());
        try (AiToolsCheck.Tool ai = new AiToolsCheck.Tool(on(() -> MC.keyboardHandler.getClipboard()))) {
            String pages = AiToolsCheck.text(ai.call("pages", ""));
            say(pages.contains(SHOP) && !pages.contains(PANEL), "AI のツールのページの一覧に、パネルは出ない: %s", pages);
            ai.call("play", "\"steps\":[{\"at\":[%.0f,%.0f]}]".formatted(gui[0] * scale, gui[1] * scale));
            frames(3);
            long orange = java.util.Arrays.stream(inside()).filter(c -> c == 0xFF8A1E).count();
            say(orange > 20, "AI のツールが押した所の枠は、パネルよりも手前に出る（%d 画素）", orange);
            shot("overlap-ai");
        } finally {
            button("tab:tools");
            tool("ai.off", ".+");
            doing(() -> MC.keyboardHandler.setClipboard(clipboard));
        }
    }

    private static void jei() {
        f12();
        sleep(500);
        shot("overlap-jei-closed");
        f12();
        opened();
        sleep(1000);
        away();
        frames(5);
        shot("overlap-jei");
        int[] now = inside();
        long dark = java.util.Arrays.stream(now).filter(c -> (c & 255) < 60 && (c >> 8 & 255) < 60 && (c >> 16 & 255) < 70).count();
        say(dark > now.length * 0.6, "JEI の一覧の上でも、パネルの地が見える（%d / %d）", dark, now.length);
        MC.execute(() -> MC.player.connection.sendCommand("efdev container"));
        until(() -> on(() -> MC.screen instanceof EnderScreen), 5000);
        sleep(1500);
        button("side");
        sleep(1000);
        away();
        shot("overlap-jei-beside");
    }

    /** サンプルのデスクトップ: 窓をパネルの下まで動かす。 */
    private static void desktop() {
        doing(() -> MC.player.connection.sendCommand("ef dev desktop"));
        until(() -> on(() -> MC.screen instanceof EnderScreen), 5000);
        say(opened(), "開いたままページの画面へ戻ると、パネルもまた出る");
        button("tab:tools");
        sleep(1200);
        away();
        int[] alone = inside();
        double y = screenHeight() * 0.25, x = screenWidth() * 0.35;
        OnPage.move(new double[] {x, y});
        shot("overlap-desktop");
        same(alone, "サンプルのデスクトップの窓");
        if (game() == pixels()) button("side"); // 後のスクリプトのために、並べて表示する形へ戻す
    }

    /** 窓のうち、パネルの所の画素。 */
    private static int[] inside() {
        int x0 = leftPixels() + 3;
        WindowShot shot = WindowShot.take();
        int[] out = new int[(shot.width() - x0) * shot.height()];
        for (int i = 0; i < out.length; i++) out[i] = shot.at(x0 + i % (shot.width() - x0), i / (shot.width() - x0));
        return out;
    }

    private static void same(int[] before, String what) {
        int[] now = inside();
        int off = now.length == before.length ? 0 : now.length;
        if (off == 0) for (int i = 0; i < now.length; i++) if (now[i] != before[i]) off++;
        say(off < now.length / 200, "%sが重なっても、パネルは隠れない（違う画素 %d / %d）", what, off, now.length);
    }

    // ------------------------------------------------------------------ 形

    static void shapes() {
        int scale = on(() -> MC.options.guiScale().get());
        command("clear @a", "tp @a 0.5 -60 0.5 0 0");
        f12();
        opened();
        sleep(800);
        away();
        shot("shape-world");
        shut();
        shop();
        f12();
        opened();
        button("tab:elements");
        for (int[] size : new int[][] {{854, 480, 0}, {640, 480, 0}, {1280, 720, 2}, {1280, 720, 4}, {1920, 1080, 0}, {1280, 720, 0}}) {
            doing(() -> {
                MC.getWindow().setWindowed(size[0], size[1]);
                MC.options.guiScale().set(size[2]);
                MC.resizeDisplay();
            });
            sleep(1200);
            String name = size[0] + "x" + size[1] + (size[2] == 0 ? "" : "-gui" + size[2]);
            shot("shape-" + name);
            divided("窓を " + name + " にして");
            note("%s: ゲーム %.0f（GUI）、パネルの左 %.0f、パネルのページ %d × %d、ページ %s", name, screenWidth(), left(), panel().width(), panel().height(), on(() -> ((EnderScreen) MC.screen).getWebViewportBounds().getWidth()));
        }
        doing(() -> {
            MC.options.guiScale().set(scale);
            MC.resizeDisplay();
        });
        sleep(500);
        int was = leftPixels();
        double y = screenHeight() / 2, unit = on(() -> MC.getWindow().getGuiScale());
        OnPage.move(new double[] {left(), y});
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, true));
        frames(2);
        OnPage.move(new double[] {(was - 120) / unit, y});
        shot("shape-dragging");
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, false));
        sleep(800);
        say(Math.abs(leftPixels() - (was - 120)) <= unit, "端をつかんで動かすと、幅が変わる（左 %d → %d 画素）", was, leftPixels());
        shot("shape-wider");
        divided("端を動かして");
        curtain();
        fullScreen();
        closeAll();
        many();
    }

    /** 資源を読み直す間（F3+T）も、窓の右に前の絵や屑を残さない。 */
    private static void curtain() {
        var done = on(MC::reloadResourcePacks);
        until(() -> on(() -> MC.getOverlay() != null), 3000);
        shot("shape-reloading");
        int game = game();
        WindowShot shot = WindowShot.take();
        int bright = 0;
        for (int y = 0; y < shot.height(); y += 5) for (int x = game + 2; x < shot.width(); x += 5) {
            int c = shot.at(x, y);
            if ((c >> 16 & 255) > 0xC0 && (c >> 8 & 255) < 0x60) bright++; // 幕は赤い
        }
        say(game < pixels() && bright == 0, "読み直す間の幕も、パネルの左だけに出る（右にある幕の色 %d）", bright);
        done.join();
        until(() -> on(() -> MC.getOverlay() == null), 60_000);
        sleep(1500);
        away();
        divided("読み直した後");
    }

    /** 全画面にして戻す。窓そのものの大きさは変わらない。 */
    private static void fullScreen() {
        int[] before = on(() -> new int[] {SharedWindow.of(MC.getWindow()).enderframelib$units(), MC.getWindow().getScreenHeight()});
        doing(() -> MC.options.fullscreen().set(true));
        sleep(1500);
        shot("shape-full");
        divided("全画面");
        doing(() -> MC.options.fullscreen().set(false));
        sleep(1500);
        int[] after = on(() -> new int[] {SharedWindow.of(MC.getWindow()).enderframelib$units(), MC.getWindow().getScreenHeight()});
        say(java.util.Arrays.equals(before, after), "全画面から戻っても、窓の大きさは前と同じ（%s → %s）", java.util.Arrays.toString(before), java.util.Arrays.toString(after));
        divided("全画面から戻って");
    }

    /** 1500 個のページを、値を変え続けながら見る。 */
    private static void many() {
        StringBuilder html = new StringBuilder("<title>Many</title><style>.r{display:inline-block;width:60px}</style><p id=n>0</p>");
        for (int i = 0; i < 750; i++) html.append("<div class=r><span id=s").append(i).append('>').append(i).append("</span></div>");
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.html(html.toString()).session("panel:many")));
        until(() -> ClientWebManager.getSession("panel:many") != null && ClientWebManager.getSession("panel:many").frame().hasScene(), 10_000);
        SessionContext s = ClientWebManager.getSession("panel:many");
        AtomicInteger moves = new AtomicInteger();
        doing(() -> s.post(() -> step(s, moves)));
        if (panel() != null) f12();
        until(() -> panel() == null, 3000);
        double closed = pace();
        f12();
        opened();
        button("tab:elements");
        press(".row:nth-child(2)");
        until(() -> text(".tabs small").equals("1506"), 3000);
        double open = pace();
        shot("shape-many");
        int rows = rows();
        moves.set(Integer.MIN_VALUE);
        note("1500 個のページ（値が動き続ける）: 1 フレーム %.2f ms、パネルを開くと %.2f ms、木の行の要素 %d、要素 %s", closed, open, rows, text(".tabs small"));
        say(rows > 5 && rows < 120, "木は、見える分の行だけを作る（%d 行）", rows);
        shut();
    }

    private static void step(SessionContext s, AtomicInteger moves) {
        int n = moves.incrementAndGet();
        if (n < 0 || s.element("n") == null) return;
        s.element("n").setTextContent(String.valueOf(n));
        s.view().window().requestAnimationFrame(t -> step(s, moves));
    }

    /** 3 秒の平均の、1 フレームの時間（ミリ秒）。 */
    static double pace() {
        sleep(500);
        int limit = on(() -> MC.options.framerateLimit().get());
        doing(() -> MC.options.framerateLimit().set(260));
        long from = CompatCheck.frameCount(), at = System.nanoTime();
        CompatCheck.longestGap.set(0);
        sleep(3000);
        double each = (System.nanoTime() - at) / 1e6 / Math.max(1, CompatCheck.frameCount() - from);
        note("一番長いフレーム %.1f ms", CompatCheck.longestGap.get() / 1e6);
        doing(() -> MC.options.framerateLimit().set(limit));
        return each;
    }
}
