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
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.away;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.button;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.closeAll;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.f12;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.has;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.left;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.looking;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.opened;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.press;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.shut;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.devtools.game.Inside;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * F12 のパネルを、ページの無い所で使う実機の確認（EF13-16。{@code anyscreen}）: 持ち物・設定・タイトルの画面の部品を見て選ぶ、画面が左へ寄る、遊びながら
 * 時間を見る、ワールドに貼ったページの要素を見る、閉じた後にゲームへ何も残さない。{@link #time} は、計測のタブの全てのボタン（{@code panel} からも呼ぶ）。
 */
final class GamePanelCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String GAME = "game:", HOLO = "holo_panel_floating";

    private GamePanelCheck() {}

    static void run() {
        Object quiet = recorder();
        command("gamemode survival @a", "clear @a", "tp @a 0.5 -60 0.5 0 0", "item replace entity @a container.17 with minecraft:diamond_sword");
        frames(10);
        try {
            inventory();
            menus();
            playing(quiet);
            again();
            worldPage();
        } finally {
            shut();
            command("ef hologram remove panel_floating", "clear @a", "gamemode creative @a");
        }
        say(recorder() == quiet, "閉じた後、Minecraft の計測の口は元のまま");
    }

    private static Object recorder() { return on(() -> Inside.get(Minecraft.class, "metricsRecorder", MC)); }

    private static double width() { return on(() -> MC.screen == null ? -1.0 : MC.screen.width); }

    /** 今の言語での字。 */
    private static String words(String key) { return Component.translatable(key).getString(); }

    /** 文が {@code text} で始まる部品の真ん中。 */
    private static double[] widget(String text) {
        return on(() -> MC.screen.children().stream().filter(c -> c instanceof AbstractWidget w && w.getMessage().getString().startsWith(text)).map(AbstractWidget.class::cast).findFirst()
                .map(w -> new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0}).orElseThrow(() -> new IllegalStateException(MC.screen + " に " + text + " が無い")));
    }

    private static String screen() { return on(() -> MC.screen == null ? "" : MC.screen.getClass().getSimpleName()); }

    // ------------------------------------------------------------------ ゲームの画面

    /** 持ち物: アイテムの枠まで見える。 */
    private static void inventory() {
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        sleep(300);
        shot("game-0-closed");
        f12();
        say(opened() && looking().equals(GAME), "ページの無い画面でも F12 で開き、ゲームの画面を見る（%s）", looking());
        button("tab:elements"); // 前のスクリプトが、別のタブを出したままかもしれない
        say(Math.abs(width() - left()) < 1, "持ち物の画面が、パネルの左に組み直される（画面 %.0f、パネルの左 %.0f）", width(), left());
        PanelCheck.divided("持ち物の画面");
        say(until(() -> List.of("InventoryScreen", "InventoryMenu", "HUD").stream().allMatch(text("#tree_rows")::contains), 2000), "画面・枠・HUD が木に出る: %s", text("#tree_rows"));
        button("pick");
        double[] slot = on(() -> {
            var at = (InventoryScreen) MC.screen;
            var s = at.getMenu().slots.stream().filter(each -> each.getItem().is(Items.DIAMOND_SWORD)).findFirst().orElseThrow();
            return new double[] {at.getGuiLeft() + s.x + 8, at.getGuiTop() + s.y + 8};
        });
        OnPage.move(slot);
        sleep(300);
        shot("game-1-picking");
        OnPage.click(slot);
        say(until(() -> text("#tree_rows .row.on").contains("Slot"), 3000), "枠を選べる: %s", text("#tree_rows .row.on"));
        say(until(() -> text(".details").contains("minecraft:diamond_sword"), 2000), "枠の中身が出る: %s", text(".details"));
        say(on(() -> ((InventoryScreen) MC.screen).getMenu().getCarried().isEmpty()), "選ぶ間の押下は、画面に届かない（剣を持ち上げない）");
        away();
        sleep(300);
        shot("game-2-slot");
        OnPage.click(slot);
        say(until(() -> on(() -> !((InventoryScreen) MC.screen).getMenu().getCarried().isEmpty()), 2000), "選んでいなければ、寄せた画面の枠は、見える所で押せる");
        OnPage.click(slot);
        button("reload");
        say(until(() -> screen().equals("InventoryScreen") && Math.abs(width() - left()) < 1, 2000), "「再読み込み」で画面を作り直しても、寄ったまま");
        button("side");
        sleep(300);
        PanelCheck.whole("重ねる形にすると");
        button("side");
        sleep(300);
        PanelCheck.divided("また並べて表示すると");
        button("shut");
        say(until(() -> screen().isEmpty(), 3000) && opened(), "「画面を閉じる」で画面だけが閉じ、パネルは残る");
        command("item replace entity @a container.17 with minecraft:diamond_sword");
    }

    /** 休みの画面から設定へ。開いた画面は、初めのフレームから寄っている。 */
    private static void menus() {
        doing(() -> MC.setScreen(new PauseScreen(true)));
        until(() -> Math.abs(width() - left()) < 1, 3000);
        double[] options = widget(words("menu.options"));
        button("pick");
        OnPage.click(options);
        say(until(() -> text("#tree_rows .row.on").contains(words("menu.options")), 3000) && screen().equals("PauseScreen"), "設定のボタンを、押さずに選べる: %s", text("#tree_rows .row.on"));
        String details = text(".details");
        say(details.contains("net.minecraft.client.gui.components.") && details.contains("minecraft"), "部品のクラスと MOD が出る: %s", details);
        away();
        shot("game-3-pause");
        List<Integer> drawn = new CopyOnWriteArrayList<>();
        Consumer<ScreenEvent.Render.Pre> watch = e -> drawn.add(e.getScreen().width);
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Pre.class, watch);
        OnPage.click(options);
        until(() -> screen().contains("OptionsScreen"), 3000);
        frames(5);
        double left = left();
        say(screen().contains("OptionsScreen") && !drawn.isEmpty() && drawn.stream().allMatch(w -> Math.abs(w - left) < 1), "開いた画面は、初めのフレームから寄っている（%s、描いた幅 %s）", screen(), drawn.stream().distinct().toList());
        sleep(500);
        say(until(() -> text("#tree_rows").contains("OptionsScreen"), 2000) && !text("#tree_rows").contains("PauseScreen"), "木は、開いた画面に替わる");
        shot("game-4-options");
        OnPage.click(widget(words("options.video")));
        until(() -> screen().contains("Video"), 3000);
        sleep(500);
        shot("game-5-video");
        drawn.clear();
        doing(() -> MC.setScreen(new TitleScreen()));
        sleep(1200);
        away();
        shot("game-6-title");
        say(!drawn.isEmpty() && drawn.stream().allMatch(w -> Math.abs(w - left) < 1), "タイトルの画面も、寄ったまま（描いた幅 %s）", drawn.stream().distinct().toList());
        drawn.clear();
        f12();
        frames(3);
        say(drawn.stream().distinct().count() <= 2, "閉じると、画面は次のフレームから窓の幅に戻る（描いた幅 %s）", drawn.stream().distinct().toList());
        PanelCheck.whole("閉じると");
        NeoForge.EVENT_BUS.unregister(watch);
        closeAll();
    }

    // ------------------------------------------------------------------ 時間

    /** 計測のタブの全てのボタン。パネルが開いていて、カーソルがあるときに呼ぶ。 */
    static void time() {
        button("tab:time");
        say(until(() -> text("#times_rows").contains("ms") && text(".numbers").matches("(?s).*\\d+\\.\\d+ ms.*"), 8000), "計測のタブに、1 秒ごとの数が出る: %s", text(".numbers"));
        String tree = text("#times_rows");
        say(!tree.contains(PanelCheck.PANEL), "パネル自身は、内訳に出ない: %s", tree);
        away();
        shot("time-1-average");
        button("time:slowest");
        say(until(() -> has("[onclick='time:slowest'].on"), 2000) && until(() -> text("#times_rows").contains("ms"), 3000), "一番遅いフレームの内訳: %s", text("#times_rows"));
        shot("time-2-slowest");
        button("time:average");
        button("time:hold");
        until(() -> has("[onclick='time:hold'].on"), 2000);
        sleep(300);
        String held = text(".numbers");
        sleep(1500);
        say(held.equals(text(".numbers")), "「止めて読む」の間は、数が動かない");
        press("#times_rows .row");
        say(until(() -> has("#times_rows .row.on"), 2000), "処理を選べる: %s", text("#times_rows .row.on"));
        button("time:hold");
        button("time:clear");
        say(until(() -> text(".numbers").contains("–"), 2000) || until(() -> !held.equals(text(".numbers")), 3000), "集め直す");
        button("time:page");
        if (looking().equals(GAME)) {
            say(until(() -> has("[data-if=time_no_page]"), 2000) && !has("#page_numbers") && !PanelCheck.shows("time:reload"), "ページを見ていなければ、ページの時間は出さずに、そう言う");
        } else {
            button("time:reload");
            say(until(() -> has(".band"), 8000), "読み直すと、ページの時間が出る: %s", text("#page_numbers"));
        }
        button("time:game");
        say(until(() -> has(".graph") && !has("#page_numbers") && !has(".band"), 2000), "ゲーム全体に戻る");
        button("tab:elements");
    }

    /** 歩きながら見る。 */
    private static void playing(Object quiet) {
        double closed = PanelCheck.pace();
        f12();
        opened();
        say(recorder() == quiet, "計測のタブを出すまで、計測の口には触らない");
        button("tab:time");
        sleep(300);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> screen().isEmpty(), 3000) && opened() && on(() -> MC.mouseHandler.isMouseGrabbed()), "Esc で遊ぶのに戻り、パネルは出たまま");
        say(until(() -> text("#playing").contains("F12"), 2000), "カーソルを移すキーを言う: %s", text("#playing"));
        double x = on(() -> MC.player.getZ());
        doing(() -> MC.options.keyUp.setDown(true));
        sleep(700);
        doing(() -> MC.options.keyUp.setDown(false));
        double walked = on(() -> MC.player.getZ()) - x;
        say(walked > 1, "パネルを出したまま歩ける（%.1f ブロック）", walked);
        say(until(() -> text("#times_rows").contains("ms"), 5000) && recorder() != quiet, "歩きながら、時間が集まる: %s / %s", text(".numbers"), text("#times_rows"));
        shot("time-3-playing");
        hud();
        double open = PanelCheck.pace();
        note("ワールドで、1 フレーム %.2f ms、計測のタブを出すと %.2f ms。タブの数: %s", closed, open, text(".numbers"));
        f12();
        say(until(() -> screen().equals("PanelScreen"), 3000), "F12 で、カーソルがパネルへ移る");
        time();
        frames(3);
        say(recorder() == quiet, "タブを替えると、計測の口が元に戻る");
        button("tab:time");
        until(() -> recorder() != quiet, 2000);
        shut();
        say(recorder() == quiet, "パネルを閉じると、計測の口が元に戻る");
        command("tp @a 0.5 -60 0.5 0 0");
    }

    /** 遊んでいる間の HUD も、右の端に出る物まで、パネルの左に見える（効果の印は、窓の右上に出る）。 */
    private static void hud() {
        PanelCheck.divided("遊んでいる間");
        int without = badge();
        command("effect give @a minecraft:speed 60 0 false", "scoreboard objectives add efpanel dummy \"On the right\"", "scoreboard objectives setdisplay sidebar efpanel",
                "scoreboard players set Gold efpanel 120", "scoreboard players set Kills efpanel 7");
        frames(20);
        sleep(300);
        shot("game-7-hud");
        int with = badge();
        say(without < 20 && with > 200, "右上に出る効果の印が、パネルの左に見える（印の画素 %d → %d）", without, with);
        command("scoreboard objectives remove efpanel");
        command("effect clear @a");
    }

    /** ゲームの右上の、効果の印の地（灰色。空は青い）の画素。GUI の 1 単位に 1 つずつ見る。 */
    private static int badge() {
        WindowShot shot = WindowShot.take();
        int game = PanelCheck.game(), unit = on(() -> (int) MC.getWindow().getGuiScale()), grey = 0;
        for (int y = 2; y < 24; y++) for (int x = 2; x < 25; x++) {
            int c = shot.at(game - x * unit, y * unit), r = c >> 16 & 255, b = c & 255;
            if (Math.abs(r - b) < 12 && r < 0xD8) grey++;
        }
        return grey;
    }

    // ------------------------------------------------------------------ ワールドに貼ったページ

    /** 値を持ったまま何度開き直しても、差し込みの字が生のまま残らない。 */
    private static void again() {
        for (int i = 0; i < 10; i++) {
            f12();
            opened();
            if (i == 0) button("tab:time");
            sleep(250);
            String raw = PanelCheck.read(p -> {
                StringBuilder at = new StringBuilder();
                p.dom().querySelectorAll("p, div, small, button, span, b").forEach(e -> { for (var n = ((io.github.bulixengine.web.Element) e).getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof io.github.bulixengine.web.Text t && t.getData().contains("{{") && t.getParentElement().getBoundingClientRect().getHeight() > 0) at.append(t.getData()).append(" [").append(p.stateStore().values().get("panel_ms")).append("] "); });
                return at.toString();
            }, "?");
            say(raw.isEmpty(), "開き直した %d 回目に、生の字が残らない: %s", i + 1, raw);
            shut();
        }
    }

    /** ワールドに貼ったページの要素を、木からも、直に押しても見られる。 */
    private static void worldPage() {
        command("ef hologram spawn panel_floating 0.5 -58.4 8.0 enderframelib:devtest_input 3 2 north true 384 256");
        until(() -> ClientWebManager.getSession(HOLO) != null && ClientWebManager.getSession(HOLO).frame().hasScene(), 10_000);
        InputCheck.aim(new Vec3(0.5, -58.4, 8));
        f12();
        opened();
        say(until(() -> PanelCheck.read(p -> p.dom().querySelector("option[value='" + HOLO + "']") != null, false), 3000), "欄に、ワールドのページが並ぶ: %s", text("select"));
        button("pick");
        double[] at = on(() -> new double[] {MC.getWindow().getGuiScaledWidth() / 2.0, MC.getWindow().getGuiScaledHeight() / 2.0});
        OnPage.move(at);
        sleep(300);
        shot("world-1-picking");
        OnPage.click(at);
        say(until(() -> looking().equals(HOLO) && !text("#tree_rows .row.on").isEmpty(), 3000), "ワールドに貼ったページの要素を、直に押して選べる: %s %s", looking(), text("#tree_rows .row.on"));
        say(until(() -> text(".details").contains("×"), 3000), "その要素のスタイルが出る: %s", text(".details"));
        away();
        shot("world-2-picked");
        press("#tree_rows .row:nth-child(2)");
        say(until(() -> text("#tree_rows .row.on").contains("<html"), 2000), "木の行からも選べる: %s", text("#tree_rows .row.on"));
        button("detail:attributes");
        button("detail:style");
    }
}
