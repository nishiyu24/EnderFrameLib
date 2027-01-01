package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.google.gson.JsonObject;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import io.github.bulixengine.web.HTMLInputElement;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * AI のツールだけで、ゲームそのものを操作する（{@code -Dcompat.check=aigame}。EF13-14）。{@link MenuCheck}（アイテムの枠のあるページ）・{@link InputCheck}（ワールドに貼った
 * ページ）・Minecraft だけの画面とワールドで、スクリプトと同じことをして、結果はサーバーの側で見る。操作は全て {@link AiToolsCheck.Tool} を通す。
 */
final class AiGameCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String WALL = "\"page\":\"" + InputCheck.WALL + "\"";

    private AiGameCheck() {}

    static void run() throws Exception {
        PagesCheck.answer("ef dev ai on", "[");
        String settings = on(AiToolsCheck::copied);
        int scale = on(() -> MC.options.guiScale().get());
        boolean pausing = on(() -> MC.options.pauseOnLostFocus = true);
        try (AiToolsCheck.Tool tool = new AiToolsCheck.Tool(settings)) {
            String refused = no(tool, "{\"wait\":1}");
            say(refused.contains("/ef dev ai on game"), "ページだけを許したときは、断る: %s", refused);
            PagesCheck.answer("ef dev ai on game", "[");
            String game = text(tool.call("game", ""));
            say(game.contains("Player at 0.50 -60.00 0.50 in minecraft:overworld, yaw 0") && game.contains("creative"), "ワールドの様子: %s", game);
            container(tool);
            named(tool);
            wall(tool);
            edited(tool);
            screens(tool);
            hands(tool);
            settings(tool);
            title(tool);
        }
        say(until(() -> on(() -> MC.options.guiScale().get()) == scale && on(() -> MC.options.pauseOnLostFocus) == pausing && language().equals("en_us") && on(() -> MC.getWindow().getScreenWidth()) == 1280, 20_000),
                "ツールが離れると、変えた設定が戻る（GUI %d、言語 %s、窓 %d）", on(() -> MC.options.guiScale().get()), language(), on(() -> MC.getWindow().getScreenWidth()));
        List<String> saved = Files.readAllLines(Path.of("options.txt"));
        say(saved.contains("lang:en_us") && saved.contains("guiScale:" + scale) && saved.contains("pauseOnLostFocus:" + pausing), "設定のファイルも、元のまま（%s）", saved.stream().filter(l -> l.matches("(lang|guiScale|pauseOnLostFocus):.*")).toList());
        on(() -> MC.options.pauseOnLostFocus = false);
    }

    /** {@link MenuCheck} の機械と同じ: 断る枠・材料・燃料・進み具合・ページのボタン・できた物・Esc。 */
    private static void container(AiToolsCheck.Tool tool) throws IOException {
        String opened = play(tool, "{\"command\":\"clear @s\"},{\"command\":\"/item replace entity @s hotbar.0 with minecraft:cobblestone 3\"},{\"command\":\"item replace entity @s hotbar.1 with minecraft:coal 2\"},{\"command\":\"efdev crusher\"},{\"screen\":\"PageMenuScreen\"}");
        var id = Pattern.compile("This screen is the page (\\S+)\\.").matcher(opened);
        say(id.find() && opened.contains("slot 30 (player): minecraft:cobblestone"), "コマンドで、機械のページを開く: %s", opened);
        String page = "\"page\":\"" + id.group(1) + "\"";
        String fuel = play(tool, "{\"slot\":30},{\"slot\":0},{\"wait\":300}");
        say(server(p -> !p.containerMenu.getSlot(0).getItem().is(Items.COBBLESTONE) && p.containerMenu.getCarried().getCount() == 3) /* menu の後は、残った石炭が入っている */ && fuel.contains("on the cursor: minecraft:cobblestone"), "燃料の枠は丸石を断る: %s", fuel);
        play(tool, "{\"slot\":1},{\"slot\":31,\"to\":0}");
        say(until(() -> server(p -> p.containerMenu.getSlot(1).getItem().getCount() > 0 && p.containerMenu.getCarried().isEmpty()), 2000), "材料と燃料が入る");
        String crushed = "";
        for (long end = System.currentTimeMillis() + 12_000; !(crushed = text(tool.call("find", page + ",\"selector\":\"#crushed\""))).contains("\"3\"") && System.currentTimeMillis() < end; ) CompatCheck.sleep(100);
        say(server(p -> p.containerMenu.getSlot(2).getItem().getCount()) == 3, "3 つ砕く: %s", crushed);
        text(tool.call("click", page + ",\"selector\":\"#reset\""));
        say(until(() -> OnPage.text("#crushed").equals("0"), 3000), "ページのボタンは、ページのツールで押せて、サーバーへ届く（%s）", OnPage.text("#crushed"));
        BufferedImage marked = AiToolsCheck.image(tool.call("picture", "\"window\":true"), 0);
        say(IntStream.range(0, marked.getWidth() * marked.getHeight()).filter(i -> (marked.getRGB(i % marked.getWidth(), i / marked.getWidth()) & 0xFFFFFF) == 0xFF8A1E).count() > 20, "ページのツールで押した所にも、枠が出る（次のツールを呼んだ後も）");
        CompatCheck.sleep(400);
        String taken = play(tool, "{\"slot\":2,\"to\":5},{\"key\":\"Escape\"},{\"screen\":\"\"}");
        say(until(() -> server(p -> p.containerMenu == p.inventoryMenu && count(p, "gravel") == 3), 3000), "できた物を持ち物へ移し、Esc で閉じる: %s", taken);
    }

    /** ページの要素を名前で押す（EF13-15）: 絵を撮らずに 10 回掘る・送って見せる・つかんで動かす・押せない理由。 */
    private static void named(AiToolsCheck.Tool tool) throws IOException {
        AtomicInteger dug = new AtomicInteger(), last = new AtomicInteger();
        PagesCheck.server(p -> {
            UIState mine = EnderFrameAPI.get().open(p, Ui.html("""
                <title>Mine</title><style>body{margin:0;padding:10px;font:15px sans-serif;background:#26313d;color:white} #list{height:60px;overflow:auto;width:200px} .tall{height:400px}</style>
                <h1>Ore: <span id=ore>{{ore}}</span></h1><button id=dig onclick="server:dig">Dig</button> <button id=gone style="display:none">Gone</button>
                <div id=list><div class=tall></div><button id=last onclick="server:last">Last</button></div>
                <div style="position:relative;width:120px"><button id=under>Under</button><div id=cover style="position:absolute;inset:0"></div></div>
                <p><input id=range type=range min=0 max=100 value=0 style="width:300px"> <span id=end>End</span></p>""").session("ai_mine")).set("ore", 0);
            mine.onAction("dig", (who, data) -> mine.set("ore", dug.incrementAndGet())).onAction("last", (who, data) -> last.incrementAndGet());
        });
        until(() -> OnPage.text("#ore").equals("0"), 8000);
        long from = System.currentTimeMillis();
        String ten = play(tool, "{\"at\":\"#dig\",\"times\":10},{\"until\":\"Ore: 10\"}");
        say(dug.get() == 10 && ten.contains("1. click at #dig, 10 times"), "絵を撮らずに、1 回の頼みで 10 回掘る（サーバーの数 %d、%d ms）: %s", dug.get(), System.currentTimeMillis() - from, ten);
        play(tool, "{\"at\":\"#last\",\"page\":\"ai_mine\"},{\"wait\":200}");
        say(until(() -> last.get() == 1, 2000), "一覧の、見えない所にある要素は、送って見せてから押す（%d 回）", last.get());
        play(tool, "{\"at\":\"#range\",\"drag\":\"#end\"}");
        String range = OnPage.read(s -> ((HTMLInputElement) s.element("range")).getValue(), "");
        say(range.equals("100"), "要素から要素へ、つかんで動かす（つまみ %s）", range);
        String gone = no(tool, "{\"at\":\"#gone\"}"), none = no(tool, "{\"at\":\"#none\"}"), under = no(tool, "{\"at\":\"#under\"}"), split = no(tool, "{\"at\":\"#none\",\"times\":3},{\"at\":\"#dig\"}");
        say(gone.contains("#gone is not shown") && none.contains("no element matches #none") && under.contains("div#cover is in front of it"), "隠れた要素・無い要素・覆われた要素は、理由を答えて止まる: %s / %s / %s", gone, none, under);
        say(split.contains("were not done") && dug.get() == 10, "止まった後の手順は動かない: %s", split);
        String closed = play(tool, "{\"key\":\"Escape\"},{\"screen\":\"\"}") + no(tool, "{\"at\":\"#dig\"}");
        say(closed.contains("No page is the open screen"), "ページの画面が無ければ、そう答える: %s", closed);
    }

    /** {@link InputCheck} の初めの 2 つと同じ: ワールドに貼ったページを、左でも右でも 1 回ずつ押し、欄に文字を打つ。 */
    private static void wall(AiToolsCheck.Tool tool) throws IOException {
        play(tool, "{\"command\":\"tp @s 0.5 -60 5.0 0 0\"},{\"command\":\"item replace entity @s weapon.mainhand with minecraft:stone 64\"}");
        InputCheck.place();
        if (!InputCheck.watch(InputCheck.WALL)) {
            say(false, "ワールドに貼ったページが映らない");
            return;
        }
        String at = no(tool, "{\"at\":\"#press\"," + WALL + "}");
        say(at.contains("{\"look\": \"#press\", \"page\": \"" + InputCheck.WALL + "\"}") && InputCheck.clicks() == 0, "ワールドに貼ったページの要素は、at では断り、look と control の書き方を答える: %s", at);
        String left = play(tool, "{\"look\":\"#press\"," + WALL + "},{\"control\":\"attack\"},{\"wait\":300}");
        say(InputCheck.clicks() == 1 && screens() == 6, "左クリックはページのボタンを 1 回押し、画面のブロックは壊れない（%d 回、残り %d 個）: %s", InputCheck.clicks(), screens(), left);
        play(tool, "{\"look\":\"#press\"," + WALL + "},{\"control\":\"use\"},{\"wait\":300}");
        say(InputCheck.clicks() == 2 && on(() -> MC.level.getBlockState(new BlockPos(1, -59, 7)).isAir()), "右クリックもページのボタンを 1 回押し、石を置かない（%d 回）", InputCheck.clicks());
        String typed = play(tool, "{\"look\":\"#text\"," + WALL + "},{\"control\":\"use\"},{\"screen\":\"Input\"},{\"key\":\"End\"},{\"type\":\"de\"}");
        String values = text(tool.call("values", WALL));
        say(values.contains("text = abcde") && typed.contains("What is typed goes into the page "), "ワールドに貼ったページの欄に打てる: %s / %s", typed, values);
        String all = play(tool, "{\"key\":\"Ctrl+A\"},{\"type\":\"new\"},{\"key\":\"Escape\"},{\"screen\":\"\"}");
        String replaced = text(tool.call("values", WALL));
        say(replaced.contains("text = new"), "ワールドの中の欄でも、Ctrl+A で全て選んで打ち直せる: %s / %s", all, replaced);
        long from = System.currentTimeMillis();
        tool.call("wait", WALL + ",\"ms\":0");
        long took = System.currentTimeMillis() - from;
        say(took < 1000, "止まっているページのツールは、すぐ返る（%d ms）", took);
        command("fill -3 -60 6 3 -57 9 air");
    }

    /** ワールドに貼ったサーバーのページも、ファイルを直した次の答えに、もう出ている。作るファイルは、この起動のフォルダーの中だけ。 */
    private static void edited(AiToolsCheck.Tool tool) throws IOException {
        Path file = Files.createDirectories(Path.of("enderframelib/pages/check")).resolve("ai.html");
        String page = "<style>p{color:red}</style><p>board</p>", id = "ai_served", it = "\"page\":\"" + id + "\"";
        try {
            Files.writeString(file, page);
            command("ef dev place 1 -60 8 north 3 2 pages:check/ai 384 256 " + id);
            InputCheck.watch(id);
            tool.call("picture", it);
            Files.writeString(file, page.replace("color", "colr"));
            String wrong = text(tool.call("picture", it));
            Files.writeString(file, page);
            String right = text(tool.call("picture", it));
            say(wrong.contains("css colr:red") && right.contains("No problems are left"), "サーバーのページを書き間違えて、直すと、次の答えに出る: %s / %s", wrong, right);
        } finally {
            Files.deleteIfExists(file);
            command("fill -3 -60 6 3 -57 9 air");
        }
    }

    /** Minecraft の画面: 一時停止・設定・触らない物・持ち物。 */
    private static void screens(AiToolsCheck.Tool tool) throws IOException {
        JsonObject options = tool.call("play", "\"picture\":true,\"steps\":[{\"key\":\"Escape\"},{\"screen\":\"PauseScreen\"},{\"press\":\"Options...\"},{\"screen\":\"OptionsScreen\"}]");
        AiToolsCheck.save("ai_game_options", AiToolsCheck.image(options, 0));
        say(!options.has("isError") && text(options).contains("button \"Done\""), "一時停止から設定へ。ボタンの種類は、どの版でも button: %s", text(options));
        if (text(options).contains("World Options...")) worldOptions(tool, OptionsScreen.class); // 26 から
        play(tool, "{\"press\":\"Done\"},{\"screen\":\"PauseScreen\"}");
        String lan = no(tool, "{\"press\":\"Open to LAN\"}");
        boolean elsewhere = lan.contains("has nothing named \"Open to LAN\"") && lan.contains("World Options...") && worldOptions(tool, PauseScreen.class); // 26.3: ワールドの設定の中だけにある
        say((lan.contains("only for the user") || elsewhere) && on(() -> MC.screen instanceof PauseScreen), "LAN への公開は押さない: %s", lan);
        String several = no(tool, "{\"press\":\"No such button\"},{\"key\":\"Escape\"}");
        say(several.contains("FAILED") && several.contains("The steps after it were not done.") && on(() -> MC.screen instanceof PauseScreen), "できない手順で止まる: %s", several);
        play(tool, "{\"key\":\"Escape\"},{\"screen\":\"\"}");
        String publish = no(tool, "{\"command\":\"publish\"}"), chat = no(tool, "{\"control\":\"chat\"},{\"type\":\"/publish\"},{\"key\":\"Enter\"}");
        say(publish.contains("LAN") && chat.contains("LAN") && on(() -> !MC.getSingleplayerServer().isPublished()), "コマンドでも、チャットからでも、公開しない: %s", chat);
        String talk = play(tool, "{\"key\":\"Escape\"},{\"control\":\"chat\"},{\"type\":\"hello\"},{\"key\":\"Enter\"},{\"until\":\"hello\"}");
        say(talk.contains("New lines in the chat:") && talk.contains("hello"), "チャットに書いて、読める: %s", talk);

        play(tool, "{\"command\":\"gamemode survival @s\"},{\"command\":\"clear @s\"},{\"command\":\"item replace entity @s hotbar.0 with minecraft:stone 64\"}");
        String moved = play(tool, "{\"control\":\"inventory\"},{\"screen\":\"InventoryScreen\"},{\"slot\":36,\"to\":20},{\"key\":\"Escape\"},{\"screen\":\"\"}");
        say(until(() -> server(p -> p.inventoryMenu.getSlot(20).getItem().getCount()) == 64 && server(p -> p.inventoryMenu.getSlot(36).getItem().isEmpty()), 2000), "持ち物の画面で、アイテムを動かす: %s", moved);
        play(tool, "{\"control\":\"inventory\"},{\"slot\":20,\"shift\":true},{\"key\":\"Escape\"}");
        say(until(() -> server(p -> p.inventoryMenu.getSlot(20).getItem().isEmpty()), 2000), "Shift で、反対の側へ移す");
        double[] at = on(() -> spot(9)), to = on(() -> spot(12));
        String spread = play(tool, "{\"control\":\"inventory\"},{\"slot\":36},{\"at\":[%.0f,%.0f],\"drag\":[%.0f,%.0f]},{\"key\":\"Escape\"}".formatted(at[0], at[1], to[0], to[1]));
        say(until(() -> server(p -> p.inventoryMenu.getSlot(9).getItem().getCount()) == 16 && server(p -> p.inventoryMenu.getSlot(12).getItem().getCount()) == 16, 2000), "押したまま動かして、4 つの枠に分ける: %s", spread);
        play(tool, "{\"command\":\"gamemode creative @s\"}");
    }

    /** ワールドの設定の画面は、開いても閉じて、{@code from} の画面に戻る。 */
    private static boolean worldOptions(AiToolsCheck.Tool tool, Class<?> from) throws IOException {
        String world = no(tool, "{\"press\":\"World Options...\"}");
        boolean kept = world.contains("closed again") && on(() -> from.isInstance(MC.screen));
        say(kept, "ワールドの設定の画面は、開いても閉じる: %s", world);
        return kept;
    }

    /** 持ち物の画面（176 × 166）の枠の真ん中の、窓の絵での場所。 */
    private static double[] spot(int slot) {
        var window = MC.getWindow();
        var in = MC.player.inventoryMenu.getSlot(slot);
        return new double[] {((window.getGuiScaledWidth() - 176) / 2.0 + in.x + 8) * window.getGuiScale(), ((window.getGuiScaledHeight() - 166) / 2.0 + in.y + 8) * window.getGuiScale()};
    }

    /** 歩く・置く・壊す・持ち替える。 */
    private static void hands(AiToolsCheck.Tool tool) throws IOException {
        play(tool, "{\"command\":\"tp @s 20.5 -60 0.5 0 0\"},{\"command\":\"clear @s\"},{\"command\":\"item replace entity @s hotbar.1 with minecraft:stone 64\"}");
        Vec3 from = on(() -> MC.player.position());
        String walked = play(tool, "{\"look\":[0,0]},{\"control\":\"forward\",\"ms\":800}");
        double far = on(() -> MC.player.position()).subtract(from).z;
        say(far > 1.5 && far < 8, "歩く（%.1f ブロック）: %s", far, walked);
        play(tool, "{\"command\":\"tp @s 20.5 -60 0.5 0 0\"},{\"control\":\"hotbar.2\"},{\"look\":[20.5,-60,2.5]},{\"control\":\"use\"},{\"wait\":300}");
        String placed = text(tool.call("game", ""));
        say(on(() -> !MC.level.getBlockState(new BlockPos(20, -60, 2)).isAir()) && placed.contains("Looking at the block minecraft:stone at 20 -60 2"), "持ち替えて、置く: %s", placed);
        play(tool, "{\"look\":[20.5,-59.5,2.0]},{\"control\":\"attack\"},{\"wait\":300}");
        say(on(() -> MC.level.getBlockState(new BlockPos(20, -60, 2)).isAir()), "壊す");
        String pig = play(tool, "{\"command\":\"summon minecraft:pig 20.5 -60 3.0 {NoAI:1b}\"},{\"wait\":300}");
        var near = Pattern.compile("minecraft:pig at (\\S+) (\\S+) ([-0-9.]+)").matcher(pig);
        String faced = near.find() ? play(tool, "{\"look\":[" + near.group(1) + "," + near.group(2) + "," + near.group(3) + "]}") : pig;
        say(faced.contains("Looking at the entity minecraft:pig"), "近くのエンティティが分かり、向ける: %s", faced);
        command("kill @e[type=!player]");
        String none = no(tool, "{\"control\":\"fly\"}");
        say(none.contains("There are: ") && none.contains("forward"), "無い操作は、ある名前を並べて断る");
    }

    /** GUI の大きさ・窓・言語。 */
    private static void settings(AiToolsCheck.Tool tool) throws IOException {
        String small = play(tool, "{\"set\":{\"guiScale\":3,\"window\":[1000,700]}}"), set = play(tool, "{\"set\":{\"guiScale\":3,\"window\":[1000,740],\"language\":\"ja_jp\"}}");
        say(small.contains("Now GUI scale 2, window 1000 x 700, language en_us.") && set.contains("Now GUI scale 3, window 1000 x 740, language ja_jp."), "変えた後の値が分かる（窓に入らない大きさは下がる）: %s", set);
        JsonObject seen = tool.call("play", "\"picture\":true,\"steps\":[{\"key\":\"Escape\"},{\"press\":\"設定...\"},{\"press\":\"完了\"},{\"key\":\"Escape\"},{\"screen\":\"\"}]");
        BufferedImage window = AiToolsCheck.image(seen, 0);
        AiToolsCheck.save("ai_game_ja", window);
        say(!seen.has("isError") && on(() -> MC.options.guiScale().get()) == 3 && window.getWidth() == 1000 && window.getHeight() == 740, "GUI の大きさ・窓・言語を替える（%d × %d）: %s", window.getWidth(), window.getHeight(), text(seen));
    }

    /** 確認用のワールドを作り、離れて、タイトルの画面で触らない物。 */
    private static void title(AiToolsCheck.Tool tool) throws IOException {
        Path mark = Path.of("saves/ai-test-world/enderframelib-ai.txt");
        for (int round = 1; round <= 2; round++) {
            long from = System.currentTimeMillis();
            String made = play(tool, "{\"world\":\"new\"},{\"command\":\"setblock 0 -60 3 minecraft:gold_block\"},{\"wait\":300}");
            say(Files.exists(mark) && on(() -> MC.level != null), "確認用のワールドを作る（%d 回目、%d ms）: %s", round, System.currentTimeMillis() - from, made);
        }
        String left = play(tool, "{\"world\":\"leave\"}");
        say(on(() -> MC.level == null && MC.screen instanceof TitleScreen) && left.contains("Screen "), "離れて、タイトルの画面へ: %s", left);
        String quit = no(tool, "{\"press\":\"終了\"}"), worlds = no(tool, "{\"press\":\"シングルプレイ\"}"), servers = no(tool, "{\"press\":\"マルチプレイ\"}");
        say(quit.contains("only for the user") && worlds.contains("closed again") && servers.contains("only for the user") && on(() -> MC.screen instanceof TitleScreen), "終了・ワールドの一覧・ほかのサーバーは開かない: %s / %s / %s", quit, worlds, servers);
    }

    // ------------------------------------------------------------------ ツール

    private static String text(JsonObject answer) { return AiToolsCheck.text(answer); }

    /** 手順を動かす。できなければ否を記す。 */
    private static String play(AiToolsCheck.Tool tool, String steps) throws IOException {
        JsonObject answer = tool.call("play", "\"steps\":[" + steps + "]");
        if (answer.has("isError")) say(false, "手順ができない: %s", text(answer));
        return text(answer);
    }

    /** 断られるはずの手順。 */
    private static String no(AiToolsCheck.Tool tool, String steps) throws IOException {
        JsonObject answer = tool.call("play", "\"steps\":[" + steps + "]");
        if (!answer.has("isError")) say(false, "断られない: %s", text(answer));
        return text(answer);
    }

    private static <T> T server(Function<ServerPlayer, T> read) { return MC.getSingleplayerServer().submit(() -> read.apply(MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst())).join(); }

    private static int count(ServerPlayer player, String item) {
        return player.getInventory().countItem(BuiltInRegistries.ITEM.stream().filter(each -> BuiltInRegistries.ITEM.getKey(each).getPath().equals(item)).findFirst().orElseThrow());
    }

    private static int screens() { return on(() -> (int) BlockPos.betweenClosedStream(-3, -60, 8, 3, -58, 8).filter(p -> MC.level.getBlockEntity(p) instanceof WebScreenBlockEntity s && s.isActive()).count()); }

    private static String language() { return on(() -> MC.getLanguageManager().getSelected()); }
}
