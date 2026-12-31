package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtools.game.Worlds;
import io.github.bulixengine.web.HTMLImageElement;
import io.github.bulixengine.web.HTMLInputElement;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.phys.Vec3;

/**
 * 専用サーバーに 2 人でつなぐ実機の確認（{@code -Dcompat.check=duo}。EF7-3・EF1-3）: 同じページ・大きいページ・追跡表示・見ている物の値・ワールドの画面と
 * ホログラムが 2 人に届くこと、押した人の区別、権限の無い人の拒否、入り直し。起動は {@code scripts/duo-check.sh}。1 人目（{@code Dev}）だけが
 * 権限を持つ。{@code compat.server} がサーバーの宛先、{@code compat.meet} が 2 人の待ち合わせの印を置くフォルダー。
 */
final class DuoCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String SERVER = System.getProperty("compat.server", "127.0.0.1:25599");
    private static final Path MEET = Path.of(System.getProperty("compat.meet", "duo"));
    private static final String FIRST = "Dev", SECOND = "Watcher";
    private static final int[] RED = {192, 0, 0}, GREEN = {0, 192, 0};
    private static final String AIMED = "<div data-hud data-hud-require-nbt='Age'><p id='aim'>{{name}}:{{nbt.Age}}</p></div>";

    private static String me;
    private static boolean first;

    private DuoCheck() {}

    static void run() throws IOException {
        me = on(() -> MC.getUser().getName());
        first = me.equals(FIRST);
        Files.createDirectories(MEET);
        join();
        meet("in");
        say(until(() -> players() == 2, 20_000), "2 人がつながる（%d 人）", players());
        say(on(() -> EnderFrameClientAPI.get().isInstalledOnServer()), "サーバーに EnderFrameLib があると分かる");
        ops("gamerule sendCommandFeedback false", "gamerule doDaylightCycle false", "gamerule doMobSpawning false", "time set 6000", "weather clear", "gamemode creative @a",
                "kill @e[type=!player]");
        stand(0.5);
        shared();
        big();
        pictures();
        animals();
        world();
        refused();
        again();
        cleared();
        meet("end");
        doing(Worlds::leave);
    }

    // ------------------------------------------------------------------ 同じページ

    /** 2 人で 1 つのページを分け合う: 値は 2 人に届き、押した人が分かり、欄に打った字は混ざらない。 */
    private static void shared() {
        ops("efdev duo page");
        say(until(() -> on(() -> MC.screen instanceof UiScreen) && "0".equals(OnPage.text("#n")), 15_000), "同じページが開く（%s）", OnPage.text("#n"));
        meet("open");
        if (first) press(3);
        pressed("1 人目が 3 回押す", 3, FIRST);
        if (!first) press(2);
        pressed("2 人目が 2 回押す", 5, SECOND);
        press(10); // 2 人が同時に
        say(until(() -> "25".equals(OnPage.text("#n")), 5000), "2 人が同時に 10 回ずつ押しても、数え落とさない（%s）", OnPage.text("#n"));
        meet("both");
        OnPage.click(OnPage.at("#text"));
        OnPage.type(me.toLowerCase(Locale.ROOT));
        meet("typed");
        String typed = OnPage.read(s -> ((HTMLInputElement) s.dom().querySelector("#text")).getValue(), "?");
        say(typed.equalsIgnoreCase(me), "欄に打った字は、相手の字と混ざらない（「%s」）", typed);
        shot("duo-page-" + me);
        meet("shot");
        if (!first) leavePage();
        meet("left");
        if (first) {
            press(1);
            say(until(() -> "26".equals(OnPage.text("#n")), 5000), "1 人が閉じても、残った人のページは動き続ける（%s）", OnPage.text("#n"));
            leavePage();
        }
        meet("closed");
    }

    private static void press(int times) {
        double[] at = OnPage.at("#press");
        for (int i = 0; i < times; i++) {
            OnPage.click(at);
            sleep(100);
        }
    }

    private static void pressed(String what, int n, String by) {
        say(until(() -> String.valueOf(n).equals(OnPage.text("#n")) && by.equals(OnPage.text("#who")), 5000), "%sと、2 人のページに届く（%s、押した人 %s）", what, OnPage.text("#n"), OnPage.text("#who"));
        meet("pressed-" + n);
    }

    /** 欄を選んでいれば、1 回目の Esc は欄を離れ、2 回目で閉じる。 */
    private static void leavePage() {
        for (int i = 0; i < 2 && on(() -> MC.screen != null); i++) {
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> on(() -> MC.screen == null), 1000);
        }
        if (on(() -> MC.screen != null)) say(false, "Esc で閉じない");
    }

    // ------------------------------------------------------------------ 大きいページ（EF1-3）

    private static void big() {
        long from = System.currentTimeMillis();
        ops("efdev duo big 100 5000");
        boolean open = until(() -> on(() -> MC.screen instanceof UiScreen) && "5000".equals(OnPage.text("#last")), 30_000);
        say(open && connected(), "CSS 100 KB・5,000 要素のページが届き、切断されない（%s）", OnPage.text("#last"));
        note("大きいページが開くまで %d ms", System.currentTimeMillis() - from);
        meet("big");
        leavePage();
        meet("big-closed");
        ops("efdev duo big 3000 10");
        sleep(2000);
        say(connected() && on(() -> MC.screen == null), "上限を超えるページは開かず、切断もされない（画面 %s）", on(() -> String.valueOf(MC.screen)));
        meet("too-big");
    }

    // ------------------------------------------------------------------ サーバーのファイルの画像（EF11-5）

    /** サーバーのフォルダーとデータパックに置いただけの画像が、2 人のページに出る。渡せない物は出ず、届く間も押した返事が来る。替えると、開いたままのページに出る。 */
    private static void pictures() {
        ops("efdev duo pictures");
        until(() -> on(() -> MC.screen instanceof UiScreen) && OnPage.at("#n") != null, 15_000);
        long from = System.currentTimeMillis(), slowest = 0;
        while (width("photo") != 1000 && System.currentTimeMillis() - from < 20_000) {
            String before = OnPage.text("#n");
            long pressed = System.currentTimeMillis();
            OnPage.click(OnPage.at("#n"));
            until(() -> !before.equals(OnPage.text("#n")), 5000);
            slowest = Math.max(slowest, System.currentTimeMillis() - pressed);
        }
        say(width("photo") == 1000, "サーバーに置いた 1.5 MB の写真が出る（%d ms。その間、押してから返事までの最長 %d ms）", System.currentTimeMillis() - from, slowest);
        say(until(() -> width("logo") == 64 && width("pack") == 48, 5000), "小さい画像と、データパックの画像も出る（%s・%s）", width("logo"), width("pack"));
        say(until(() -> width("huge") == 0 && width("none") == 0, 5000) && connected(), "大きすぎる画像と、無い画像は出ない（%s・%s）", width("huge"), width("none"));
        shot("duo-pictures-" + me);
        meet("pictures");
        ops("efdev duo pictures change");
        say(until(() -> width("logo") == 32, 5000), "サーバーで替えた画像が、開いたままのページに出る（%s）", width("logo"));
        shot("duo-pictures-changed-" + me);
        meet("pictures-changed");
        leavePage();
        meet("pictures-closed");
    }

    /** 画像の固有の幅（まだ無ければ 0）。 */
    private static int width(String id) { return OnPage.read(s -> s.dom().getElementById(id) instanceof HTMLImageElement img ? img.getNaturalWidth() : 0, 0); }

    private static boolean connected() { return on(() -> MC.getConnection() != null && MC.getConnection().getConnection().isConnected() && MC.level != null); }

    // ------------------------------------------------------------------ 追跡表示と、見ている物の値

    private static void animals() {
        ops("summon pig -1.5 -60 6.0 {NoAI:1b,Silent:1b,Tags:[\"left\"]}", "summon pig 3.5 -60 6.0 {NoAI:1b,Silent:1b,Tags:[\"right\"]}");
        doing(() -> showHud(true));
        ClientSession boards = on(() -> EnderFrameClientAPI.get().hud(Ui.html(TrackersCheck.PAGE).session("duo_boards")));
        ClientSession aim = on(() -> EnderFrameClientAPI.get().hud(Ui.html(AIMED).session("duo_aim")));
        say(until(() -> TrackersCheck.boards() == 2, 10_000), "2 頭の頭の上に板が出る（%d 枚）", TrackersCheck.boards());
        meet("boards");
        ops("data merge entity @e[tag=left,limit=1] {Health:3f}");
        sleep(1500);
        TrackersCheck.picture("duo-trackers-" + me);
        TrackersCheck.seen("体力の減った豚", -1.5, 6, RED);
        TrackersCheck.seen("変わらない豚", 3.5, 6, GREEN);
        meet("hurt");
        stand(3.5); // 見ている物は、手の届く所まで
        InputCheck.aim(new Vec3(3.5, -59.5, 6));
        say(until(() -> text("duo_aim", "aim").endsWith(":0"), 5000), "見ている豚の値が出る（%s）", text("duo_aim", "aim"));
        shot("duo-aimed-" + me);
        meet("aimed");
        ops("data merge entity @e[tag=right,limit=1] {Age:-24000}");
        say(until(() -> text("duo_aim", "aim").contains(":-2"), 5000), "変わった値も届く（%s）", text("duo_aim", "aim"));
        meet("aged");
        doing(boards::close);
        doing(aim::close);
        ops("kill @e[type=!player]");
        meet("animals");
        stand(0.5);
    }

    // ------------------------------------------------------------------ ワールドの画面とホログラム

    private static void world() {
        ops("ef dev place 1 -60 8 north 3 2 " + DuoServer.UI + " 384 256 " + DuoServer.WALL, "ef hologram spawn duo_holo 4.5 -58.5 8.0 enderframelib:devtest_swatches 1.5 1 north");
        if (first) sleep(500);
        ops("efdev duo wire", "ef state set " + DuoServer.WALL + " n 7");
        wall("置いた画面に、サーバーの値が出る", "7");
        hologram("ホログラムが見える");
        shot("duo-world-" + me);
        meet("placed");
        stand(4.5);
        if (!first) use();
        wall("2 人目がワールドの画面のボタンを押すと、2 人に届く", "8");
        meet("second");
        if (first) use();
        wall("1 人目が押しても、2 人に届く", "9");
        meet("first");
        stand(0.5);
    }

    private static void use() {
        InputCheck.look(new int[] {64, 64});
        InputCheck.click(InputConstants.MOUSE_BUTTON_RIGHT);
    }

    private static void wall(String what, String n) { say(until(() -> n.equals(text(DuoServer.WALL, "n")), 10_000), "%s（%s、押した人「%s」）", what, text(DuoServer.WALL, "n"), text(DuoServer.WALL, "who")); }

    private static void hologram(String what) {
        doing(() -> showHud(false));
        boolean red = until(() -> near(swatch(), RED, 6), 10_000);
        say(red, "%s（%s）", what, Arrays.toString(swatch()));
        doing(() -> showHud(true));
    }

    /** ホログラムの、赤の所の色。 */
    private static int[] swatch() {
        frames(2);
        return on(() -> {
            try (var image = Picture.take()) {
                return pixel(image, 4.5, -58.75, 8);
            }
        });
    }

    // ------------------------------------------------------------------ 権限・入り直し・後始末

    /** 権限の無い人の命令は、何も変えない。 */
    private static void refused() {
        if (!first) {
            // 誰でも使えるクライアントの命令（/ef settings・/ef debug）だけが残る
            List<String> seen = on(() -> MC.getConnection().getCommands().getRoot().getChild("ef").getChildren().stream().map(c -> c.getName()).sorted().toList());
            say(!seen.contains("screen") && !seen.contains("open"), "権限の無い人には、サーバーの命令が見えない（%s）", seen);
            for (String line : new String[] {"ef state set " + DuoServer.WALL + " n 99", "ef screen clear 1 -60 8", "ef hologram clear", "efdev duo page"}) send(line);
        }
        sleep(1500);
        meet("refused");
        say("9".equals(text(DuoServer.WALL, "n")) && on(() -> MC.screen == null), "権限の無い人の命令では、値も画面も変わらない（%s、画面 %s）", text(DuoServer.WALL, "n"), on(() -> String.valueOf(MC.screen)));
        hologram("権限の無い人の命令では、ホログラムも消えない");
        meet("checked");
    }

    /** 抜けている間に変わった値も、入り直すと届く。 */
    private static void again() throws IOException {
        if (!first) {
            doing(Worlds::leave);
            say(until(() -> on(() -> MC.level == null) && ClientWebManager.getSession(DuoServer.WALL) == null, 10_000), "抜けると、ワールドの画面のページが残らない");
        }
        meet("gone");
        if (first) say(until(() -> players() == 1, 10_000), "1 人が抜ける（%d 人）", players());
        ops("ef state set " + DuoServer.WALL + " n 20");
        meet("while-away");
        if (!first) join();
        meet("back");
        stand(0.5);
        wall(first ? "残った人の画面も続く" : "入り直すと、抜けている間に変わった値が届く", "20");
        hologram(first ? "残った人のホログラムも続く" : "入り直しても、ホログラムが見える");
        meet("again");
    }

    private static void cleared() {
        // 閉じたページは、すぐ開き直すときのために少し持ってから、見るのをやめる（EF2-3）
        boolean none = until(() -> {
            ops("efdev duo viewers");
            sleep(500);
            return "0".equals(text(DuoServer.WALL, "viewers"));
        }, 20_000);
        say(none, "閉じたページを見ている人は、サーバーにも残らない（%s 人）", text(DuoServer.WALL, "viewers"));
        meet("counted");
        ops("ef screen clear 1 -60 8", "ef hologram remove duo_holo");
        say(until(() -> on(() -> ClientWebManager.getSession(DuoServer.WALL) == null) && !near(swatch(), RED, 60), 15_000), "消すと、2 人の画面からも消えて、ページが残らない");
    }

    // ------------------------------------------------------------------ ツール

    /** サーバーが起きるのを待って、つなぐ。 */
    static void join() {
        ServerAddress address = ServerAddress.parseString(SERVER);
        if (!until(() -> listening(address), 180_000)) throw new IllegalStateException("サーバーが起きない: " + SERVER);
        doing(() -> ConnectScreen.startConnecting(new TitleScreen(), MC, address, new ServerData(SERVER, SERVER, ServerData.Type.OTHER), false, null));
        if (!until(() -> on(() -> MC.level != null && MC.player != null && MC.screen == null), 60_000)) throw new IllegalStateException("つながらない: " + on(() -> String.valueOf(MC.screen)));
        frames(20);
    }

    private static boolean listening(ServerAddress address) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address.getHost(), address.getPort()), 500);
            return true;
        } catch (IOException e) {
            sleep(500);
            return false;
        }
    }

    /** 2 人が、同じ所まで来るのを待つ。 */
    private static void meet(String where) {
        try {
            Files.writeString(MEET.resolve(where + "." + me), "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Path other = MEET.resolve(where + "." + (first ? SECOND : FIRST));
        if (!until(() -> Files.exists(other), 60_000)) throw new IllegalStateException("相手が来ない: " + where);
    }

    /** 1 人目が、命令を送る（2 人目は何もしない）。 */
    private static void ops(String... lines) {
        if (first) for (String line : lines) send(line);
    }

    private static void send(String line) { doing(() -> MC.player.connection.sendCommand(line)); }

    /** 2 人が横に並び、南を向く。 */
    private static void stand(double z) {
        ops("tp " + FIRST + " 0.5 -60 " + z + " 0 0", "tp " + SECOND + " 2.5 -60 " + z + " 0 0");
        until(() -> on(() -> Math.abs(MC.player.getZ() - z) < 0.01 && MC.player.getYRot() == 0), 5000);
        frames(20);
    }

    private static int players() { return on(() -> MC.getConnection() == null ? 0 : MC.getConnection().getOnlinePlayers().size()); }

    private static String text(String session, String element) { return ReloadCheck.text(session, element); }
}
