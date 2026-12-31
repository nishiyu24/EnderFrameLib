package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.average;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtest.compat.mc.WorldDraw;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.ConfigScreens;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.SessionUse;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.display.DisplayContent;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.github.bulixengine.extension.ElementBehavior;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.web.Element;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** ページの寿命の実機の確認（{@code -Dcompat.check=pages}）: {@code /ef debug}・HUD の重なりと持ち主・閉じるときの固まり・手に持ったアイテムの面・設定画面・自分のレンダラーから描くページ・見終わったページの片付けと復帰・起動し直し。 */
final class PagesCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int[] RED = {192, 0, 0}, GREEN = {0, 192, 0}, BLUE = {0, 0, 192};
    private static final String SWATCHES = "enderframelib:devtest_swatches";

    private PagesCheck() {}

    static void run() {
        debug();
        names();
        broken();
        once();
        images();
        fromTheDatapack();
        itemPictures();
        huds();
        debugText();
        templates();
        values();
        update();
        typing();
        busy();
        item();
        settings();
        drawn();
        world();
    }

    /** {@code /ef debug} はクライアント、{@code /ef debug server} とほかの {@code /ef} はサーバーが答える（EF0-2）。 */
    private static void debug() {
        command("ef hud set @a " + SWATCHES + " debug_hud");
        until(() -> on(() -> ClientWebManager.getSession("debug_hud") != null && ClientWebManager.getSession("debug_hud").stats().repaints() > 0), 10_000);
        sleep(500);
        String client = answer("ef debug", "[Copy"), server = answer("ef debug server", "[Copy"), list = answer("ef session list", "debug_hud"), wrong = answer("ef debug nothing", "nothing");
        say(client.contains("EnderFrameLib client:") && client.matches("(?s).*debug_hud  server  \\d+x\\d+ @\\d.\\d  shown  logic \\d+/s  repaint 0/s  .*"), "/ef debug が自分の側を出す: %s", client);
        say(server.contains("EnderFrameLib server:") && server.contains("debug_hud  page") && server.contains("viewers 1") && !server.contains("client:"), "/ef debug server がサーバーの側を出す: %s", server);
        say(list.contains("debug_hud"), "ほかの /ef はサーバーへ届く: %s", list);
        say(!wrong.contains("EnderFrameLib"), "知らない続きは断る: %s", wrong);
        shot("pages-debug");
        var ef = on(() -> MC.player.connection.getCommands().getRoot().getChild("ef"));
        say(ef.getChild("debug") != null && ef.getChild("debug").getChild("server") != null && ef.getChild("screen") != null, "補完に両方の続きが出る: %s", ef.getChildren().stream().map(n -> n.getName()).toList());
        command("ef hud clear @a");
    }

    /** Tab の候補から選んだ ID を、そのまま打てる。打つ所の赤い字は、クライアントが自分で決める（EF6-2）。 */
    private static void names() {
        command("ef session load mymod:board/1 " + SWATCHES);
        String asked = "ef session info mymod:b";
        var dispatcher = on(() -> MC.player.connection.getCommands());
        var source = on(() -> MC.player.connection.getSuggestionsProvider());
        var offered = dispatcher.getCompletionSuggestions(dispatcher.parse(asked, source)).join().getList();
        String picked = offered.isEmpty() ? asked : offered.getFirst().apply(asked);
        var parsed = dispatcher.parse(picked, source);
        String said = answer(picked, "mymod:board/1 ");
        say(picked.equals("ef session info mymod:board/1") && !parsed.getReader().canRead() && parsed.getExceptions().isEmpty() && said.contains("=mymod:board/1 "),
                "Tab で選んだ ID がそのまま打てる: %s → %s", picked, said);
        String wrong = answer("ef session info mymod+board", "mymod+board");
        say(wrong.contains("ID が正しくありません") || wrong.contains("Invalid id"), "使えない字は、どの字が使えるかを言って断る: %s", wrong);
        command("ef session clear mymod:board/1");
    }

    /** 見えている画面を壊しても、空のページが残らず、固まらない（EF2-18）。 */
    private static void broken() {
        CompatCheck.longestGap.set(0);
        for (int i = 0; i < 3; i++) command("ef dev place " + (5 - 4 * i) + " -60 8 north 3 2 enderframelib:devtest_perf_still 1152 768 broken_" + i);
        until(() -> on(() -> ClientWebManager.sessions().stream().filter(s -> s.sessionId().startsWith("broken_") && s.stats().repaints() > 0).count()) == 3, 20_000);
        sleep(1000);
        CompatCheck.longestGap.set(0);
        command("fill -10 -60 8 10 -50 8 air");
        sleep(1000);
        long longest = CompatCheck.longestGap.get() / 1_000_000;
        var left = on(() -> ClientWebManager.sessions().stream().map(s -> s.sessionId()).filter(id -> id.startsWith("broken_")).toList());
        say(left.isEmpty(), "見えている画面を 3 枚壊すとページが残らない（残り %s）。最も長いフレーム %d ms", left, longest);
    }

    /** データパックのページの隣に置いた画像は、1 人のワールドでも、サーバーから受け取る（EF11-5）。 */
    private static void fromTheDatapack() {
        command("ef open @a enderframelib:devtest_picture");
        until(() -> on(() -> MC.screen instanceof EnderScreen), 10_000);
        java.util.function.ToIntFunction<String> width = id -> OnPage.read(s -> ((io.github.bulixengine.web.HTMLImageElement) s.dom().getElementById(id)).getNaturalWidth(), 0);
        say(until(() -> width.applyAsInt("near") == 48 && width.applyAsInt("named") == 48, 5000), "データパックのページの画像が出る（幅 %d・%d）", width.applyAsInt("near"), width.applyAsInt("named"));
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> on(() -> MC.screen == null), 3000);
    }

    /** どこに映すページも、描画器を 1 度しか作らない（EF3-15）。 */
    private static void once() {
        command("ef hud set @a " + SWATCHES + " once_hud", "ef dev place 1 -60 8 north 3 2 " + SWATCHES + " 96 64 once_wall",
                "ef hologram spawn once_holo 3.5 -58.5 8.0 " + SWATCHES + " 1.5 1 north");
        doing(() -> EnderFrameClientAPI.get().hud(Ui.html("<p>a</p>").session("once_api_hud")));
        rebuilt("HUD とワールドの面", "once_hud", "once_api_hud", "once_wall", "holo_once_holo");
        command("ef hologram remove once_holo", "fill -10 -60 8 10 -50 8 air", "ef hud clear @a");
        doing(() -> ClientWebManager.clearSession("once_api_hud"));
        server(p -> EnderFrameAPI.get().open(p, Ui.html("<p>a</p>").session("once_full")));
        rebuilt("窓いっぱいの画面", "once_full");
        server(p -> EnderFrameAPI.get().open(p, Ui.html("<p>a</p>").size(300, 200).session("once_fixed")));
        rebuilt("大きさの決まった画面", "once_fixed");
        doing(() -> EnderFrameClientAPI.get().open(Ui.html("<p>a</p>").size(300, 200).session("once_api")));
        rebuilt("クライアントの API の画面", "once_api");
        doing(() -> ClientWebManager.clearSession("once_api"));
        server(p -> PerfContainer.open(p, 1));
        rebuilt("コンテナの画面", PerfContainer.SESSION);
        doing(() -> MC.screen.onClose());
        until(() -> MC.screen == null, 3000);
    }

    private static void rebuilt(String what, String... ids) {
        boolean shown = until(() -> on(() -> java.util.Arrays.stream(ids).map(ClientWebManager::getSession).allMatch(s -> s != null && s.stats().repaints() > 0)), 10_000);
        sleep(300);
        var counts = on(() -> java.util.Arrays.stream(ids).map(ClientWebManager::getSession).map(s -> s == null ? -1 : s.stats().rebuilds()).toList());
        say(shown && counts.stream().allMatch(n -> n == 0), "%s: 描画器を作り直した回数 %s", what, counts);
    }

    /** 命令を打ち、{@code end} を含む行が出るまでに増えたチャットの行を返す。 */
    static String answer(String line, String end) {
        doing(() -> {
            MC.gui.getChat().clearMessages(false);
            MC.player.connection.sendCommand(line);
        });
        until(() -> chat().contains(end), 5000);
        return chat();
    }

    /** チャットの行（古い順に {@code " / "} でつなぐ）。 */
    static String chat() {
        return on(() -> {
            var all = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
            all.setAccessible(true);
            return ((java.util.List<?>) all.get(MC.gui.getChat())).reversed().stream().map(m -> ((net.minecraft.client.GuiMessage) m).content().getString()).collect(java.util.stream.Collectors.joining(" / "));
        });
    }

    static void server(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> task.accept(server.getPlayerList().getPlayers().getFirst())).join();
    }

    private static int viewers(String sessionId) {
        int[] n = new int[1];
        server(p -> {
            UIState s = UIStateManager.findState(sessionId);
            n[0] = s == null ? -1 : s.viewers().size();
        });
        return n[0];
    }

    private static boolean open(String sessionId) {
        return on(() -> ClientWebManager.getSession(sessionId) != null);
    }

    // ------------------------------------------------------------------ HUD（EF2-9）

    /** 720 px の高さの HUD は、1280×720 の窓では画素と 1 対 1。 */
    private static Ui.Html box(String id, int[] c, int x, int size) {
        return Ui.html("<body style='margin:0;background:transparent'><div style='position:absolute;left:%dpx;top:100px;width:%dpx;height:%dpx;background:rgb(%d,%d,%d)'></div></body>"
                .formatted(x, size, size, c[0], c[1], c[2])).session(id);
    }

    private static void hud(String what, int x, int y, int[] want, boolean shown) {
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = average(img, x * img.getWidth() / 1280, y * img.getHeight() / 720);
                say(near(got, want, 6) == shown, "HUD %s: 画面 %d,%d,%d", what, got[0], got[1], got[2]);
            }
        });
    }

    private static void huds() {
        server(p -> {
            EnderFrameAPI.get().hud(p, box("pages:red", RED, 100, 200));
            EnderFrameAPI.get().hud(p, box("pages:green", GREEN, 200, 200));
        });
        until(() -> open("pages:green"), 5000);
        ClientSession own = on(() -> EnderFrameClientAPI.get().hud(box("pages:blue", BLUE, 350, 200)));
        frames(30);
        sleep(500);
        shot("huds");
        hud("赤だけの所", 150, 200, RED, true);
        hud("後から出した緑が、赤に重なる", 250, 200, GREEN, true);
        hud("クライアントの MOD の青が、緑に重なる", 375, 200, BLUE, true);
        server(p -> EnderFrameAPI.get().clearHud(p, "pages:red"));
        frames(30);
        hud("赤だけを消した", 150, 200, RED, false);
        hud("緑は残る", 250, 200, GREEN, true);
        command("ef hud clear @a");
        frames(30);
        hud("サーバーの HUD を全部消した", 250, 200, GREEN, false);
        hud("クライアントの MOD の青は残る", 500, 200, BLUE, true);
        doing(own::close);
        sleep(1500);
        hud("閉じた青", 500, 200, BLUE, false);
        say(!open("pages:blue"), "閉じた HUD は復活しない");
        say(until(() -> viewers("pages:red") == 0 && viewers("pages:green") == 0, 15_000), "消した HUD の閲覧者が残らない（赤 %d 人・緑 %d 人）",
                viewers("pages:red"), viewers("pages:green"));
    }

    /** HUD のページは、Minecraft の HUD より手前で、F3 の文字の後ろ（EF5-8）。 */
    private static void debugText() {
        String id = "pages:under_f3";
        ClientSession own = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<body style='margin:0;background:transparent'><div style='width:400px;height:100vh;background:rgb(0,192,0)'></div></body>").session(id)));
        until(() -> on(() -> ClientWebManager.getSession(id).stats().repaints() > 0), 10_000);
        command("say one", "say two", "say three");
        frames(30);
        double chat = pixels(720, PagesCheck::green);
        shot("hud-chat");
        say(chat == 1, "HUD のページは、チャットに重なっても欠けない（映っている割合 %.2f）", chat);
        toggleDebugText();
        boolean on = on(() -> MC.getDebugOverlay().showDebugScreen());
        double text = pixels(300, PagesCheck::white), kept = pixels(300, c -> green(c) || white(c));
        shot("hud-f3");
        toggleDebugText();
        say(on && kept == 1 && text > 0.02, "F3 の文字は HUD のページの上に読め、帯の下のページは欠けない（文字 %.2f、ページか文字の割合 %.2f）", text, kept);
        doing(own::close);
    }

    private static void toggleDebugText() {
        doing(() -> {
            OsInput.key(InputConstants.KEY_F3, InputConstants.PRESS);
            OsInput.key(InputConstants.KEY_F3, InputConstants.RELEASE);
        });
        frames(30);
    }

    /** 左上の幅 400・高さ {@code height} CSS px のうち、色が {@code good} の割合。 */
    private static double pixels(int height, IntPredicate good) {
        return on(() -> {
            try (NativeImage img = Picture.take()) {
                int found = 0, all = 0;
                for (int x = 5; x < 395; x += 5) {
                    for (int y = 5; y < height - 5; y += 5, all++) if (good.test(Picture.abgr(img, x * img.getWidth() / 1280, y * img.getHeight() / 720))) found++;
                }
                return (double) found / all;
            }
        });
    }

    /** 緑のページか、半透明の帯を透かした緑か。 */
    private static boolean green(int abgr) { return (abgr >> 8 & 255) > Math.max(abgr & 255, abgr >> 16 & 255) + 50; }

    /** F3 の文字の色か。 */
    private static boolean white(int abgr) { return Math.min(abgr & 255, Math.min(abgr >> 8 & 255, abgr >> 16 & 255)) > 200; }

    /** 資源パックの画像が Minecraft と同じ色で出て、何枚のページで使っても画素は 1 組（EF4-1）。 */
    private static void images() {
        String[] names = {"block/anvil", "block/pink_petals_stem", "block/stone", "block/oak_planks", "item/diamond"}; // 白黒・白黒と透明・それ以外
        StringBuilder html = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            html.append("<img src='minecraft:textures/").append(names[i]).append(".png' style='position:absolute;top:200px;left:").append(100 + 200 * i)
                    .append("px;width:160px;height:160px;image-rendering:pixelated;background:#000'>");
        }
        long before = pictures();
        doing(() -> EnderFrameClientAPI.get().hud(Ui.html(html.toString()).session("images_0")));
        until(() -> on(() -> ClientWebManager.getSession("images_0").stats().repaints() > 0) && pictures() > before, 10_000);
        sleep(1000);
        shot("pages-images");
        on(() -> {
            try (NativeImage screen = Picture.take()) {
                for (int i = 0; i < names.length; i++) {
                    var file = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/" + names[i] + ".png");
                    try (var in = MC.getResourceManager().open(file); NativeImage texture = NativeImage.read(in)) {
                        int[] texel = opaqueTexel(texture);
                        int abgr = Picture.abgr(texture, texel[0], texel[1]), size = 160 / texture.getWidth();
                        int[] want = {abgr & 255, abgr >> 8 & 255, abgr >> 16 & 255};
                        int x = 100 + 200 * i + texel[0] * size + size / 2, y = 200 + texel[1] * size + size / 2;
                        int seen = Picture.abgr(screen, x * screen.getWidth() / 1280, y * screen.getHeight() / 720);
                        int[] got = {seen & 255, seen >> 8 & 255, seen >> 16 & 255};
                        say(near(got, want, 3), "資源パックの画像 %s の色: 画面 %s、素材 %s", names[i], java.util.Arrays.toString(got), java.util.Arrays.toString(want));
                    }
                }
            }
            return null;
        });
        long one = pictures();
        for (int i = 1; i < 6; i++) {
            String id = "images_" + i;
            doing(() -> EnderFrameClientAPI.get().hud(Ui.html(html.toString()).session(id)));
        }
        until(() -> on(() -> ClientWebManager.getSession("images_5").stats().repaints() > 0), 10_000);
        sleep(1000);
        long six = pictures();
        say(one > before && six == one, "同じ画像を 6 枚のページで使っても、画素は 1 組: 1 枚 %d バイト、6 枚 %d バイト", one - before, six - before);
        for (int i = 0; i < 6; i++) {
            String id = "images_" + i;
            doing(() -> ClientWebManager.clearSession(id));
        }
        say(until(() -> pictures() <= before, 5000), "ページを閉じると、画像の画素が残らない（%d バイト）", pictures() - before);
    }

    /** {@code item:} の絵は、まとめて 1 枚に描いても、それぞれ自分の絵になる。資源パックを読み直しても（EF3-7）。 */
    private static void itemPictures() {
        List<String> names = List.of("diamond", "emerald", "iron_ingot", "gold_ingot", "redstone", "coal", "apple", "bread", "stick", "paper",
                "book", "feather", "wheat", "brick", "bone", "sugar", "egg", "string", "clay_ball", "flint"); // 1 行 16 個より多く
        StringBuilder html = new StringBuilder();
        for (int i = 0; i < names.size(); i++) {
            html.append("<img src='item:minecraft:").append(names.get(i)).append("' style='position:absolute;left:").append(100 + i % 10 * 80)
                    .append("px;top:").append(200 + i / 10 * 80).append("px;width:64px;height:64px;image-rendering:pixelated'>");
        }
        doing(() -> EnderFrameClientAPI.get().hud(Ui.html(html.toString()).session("item_pictures")));
        until(() -> on(() -> ClientWebManager.getSession("item_pictures").stats().repaints() > 0), 10_000);
        sleep(500);
        shot("pages-items");
        sameAsTheTextures("初めて描いた", names);
        long one = pictures();
        doing(() -> EnderFrameClientAPI.get().hud(Ui.html(html.toString()).session("item_again")));
        until(() -> on(() -> ClientWebManager.getSession("item_again").stats().repaints() > 0), 10_000);
        sleep(500);
        say(pictures() == one, "同じアイテムの別のページは、画素を分け合う（%d バイト増えた）", pictures() - one);
        doing(() -> ClientWebManager.clearSession("item_again"));
        on(MC::reloadResourcePacks).join();
        until(() -> on(() -> MC.getOverlay() == null), 20_000);
        sleep(1000);
        sameAsTheTextures("資源パックを読み直した", names);
        doing(() -> ClientWebManager.clearSession("item_pictures"));
    }

    private static void sameAsTheTextures(String when, List<String> names) {
        List<String> wrong = on(() -> {
            List<String> out = new java.util.ArrayList<>();
            try (NativeImage screen = Picture.take()) {
                for (int i = 0; i < names.size(); i++) {
                    var file = net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/item/" + names.get(i) + ".png");
                    try (var in = MC.getResourceManager().open(file); NativeImage texture = NativeImage.read(in)) {
                        int[] texel = opaqueTexel(texture);
                        int x = 100 + i % 10 * 80 + texel[0] * 4 + 2, y = 200 + i / 10 * 80 + texel[1] * 4 + 2;
                        int want = Picture.abgr(texture, texel[0], texel[1]), got = Picture.abgr(screen, x * screen.getWidth() / 1280, y * screen.getHeight() / 720);
                        for (int c = 0; c < 24; c += 8) if (Math.abs((want >> c & 255) - (got >> c & 255)) > 8) {
                            out.add(String.format("%s 画面 %06x 素材 %06x", names.get(i), got & 0xFFFFFF, want & 0xFFFFFF));
                            break;
                        }
                    }
                }
            }
            return out;
        });
        say(wrong.isEmpty(), "%sアイテムの絵 %d 個が、それぞれの素材と同じ色: 違うもの %s", when, names.size(), wrong);
    }

    /** エンジンが CPU に持つ、画像の画素のバイト数。 */
    private static long pictures() {
        return on(() -> com.nishiyu.enderframelib.client.ClientViews.usage().categories().getOrDefault("cpu.images", 0L));
    }

    /** 透けていない、中央に近い点。 */
    private static int[] opaqueTexel(NativeImage texture) {
        int w = texture.getWidth(), middle = w / 2;
        for (int r = 0; r <= middle; r++) {
            for (int y = middle - r; y <= middle + r; y++) for (int x = middle - r; x <= middle + r; x++) if (y < w && x < w && Picture.abgr(texture, x, y) >>> 24 == 255) return new int[] {x, y};
        }
        throw new IllegalStateException("全て透けている");
    }

    // ------------------------------------------------------------------ テンプレートの画面（EF2-15）と、忙しいページ（EF1-14）

    private static void templates() {
        doing(() -> ClientTemplateManager.registerTemplate("pages:panel", "<p>{{n}}</p>"));
        int good = 0;
        for (int i = 0; i < 20; i++) {
            server(p -> EnderFrameAPI.get().open(p, Ui.template("pages:panel").instance("pages:panel")));
            if (!until(() -> MC.screen != null && open("pages:panel"), 5000)) break;
            frames(3);
            doing(() -> key(InputConstants.KEY_ESCAPE));
            if (until(() -> MC.screen == null && !open("pages:panel"), 3000)) good++;
        }
        int[] left = new int[1];
        until(() -> { // 見るのをやめた知らせは、サーバーの次の tick で効く
            server(p -> left[0] = EnderFrameAPI.get().stateOf("pages:panel", "pages:panel").viewers().size());
            return left[0] == 0;
        }, 2000);
        say(good == 20 && left[0] == 0, "テンプレートの画面を 20 回開け閉めしても、セッションも見ている人も残らない（%d 回・%d 人）", good, left[0]);
    }

    // ------------------------------------------------------------------ 画面の値（EF8-5）

    /** ほかの MOD の、メニューの無い画面。値を見張り、読み口を結ぶ。 */
    private static final class ValuesScreen extends AbstractEnderScreen {
        final List<String> heard = new CopyOnWriteArrayList<>();
        /** 見張りと読み口が動いたスレッド。 */
        final Set<String> threads = ConcurrentHashMap.newKeySet();
        final AtomicInteger reads = new AtomicInteger();

        ValuesScreen() { super(Component.literal("values"), "pages:values", 300, 200); }

        @Override
        protected void registerWebActions() {
            state().watch("n", this::hear).watch("name", this::hear).bind("reads", () -> {
                threads.add(Thread.currentThread().getName());
                return reads.incrementAndGet();
            });
        }

        private void hear(String value) {
            threads.add(Thread.currentThread().getName());
            heard.add(value);
        }
    }

    /** メニューの無い画面も、サーバーの値と同じストアを使う。見張りと読み口は、どこから値が来ても Minecraft のスレッドで動く。 */
    private static void values() {
        String id = "pages:values";
        doing(() -> ClientTemplateManager.registerTemplate(id, "<p id='n'>{{n}}</p><p>{{reads}}</p><input id='name' data-model='name'>"));
        server(p -> {
            EnderFrameAPI.get().open(p, Ui.template(id).instance(id));
            EnderFrameAPI.get().stateOf(id, id).set("n", 1);
        });
        until(() -> MC.screen != null && open(id) && on(() -> "1".equals(ClientWebManager.getSession(id).stateStore().get("n"))), 5000);
        ValuesScreen screen = on(ValuesScreen::new);
        doing(() -> MC.setScreen(screen));
        frames(30);
        server(p -> EnderFrameAPI.get().stateOf(id, id).set("n", 2));
        boolean came = until(() -> screen.heard.contains("2"), 3000);
        doing(() -> screen.state().set("n", 10));
        server(p -> EnderFrameAPI.get().stateOf(id, id).set("n", 3));
        until(() -> screen.heard.contains("3"), 3000);
        doing(() -> {
            var session = ClientWebManager.getSession(id);
            session.onLogic(() -> session.element("name").focus());
            OsInput.typed('a');
        });
        boolean typed = until(() -> screen.heard.contains("a"), 3000);
        frames(10);
        String shown = on(() -> ClientWebManager.getSession(id).answerOrLast("text:n", () -> ClientWebManager.getSession(id).element("n").getTextContent()));
        say(came && typed && screen.heard.equals(List.of("2", "10", "3", "a")) && "3".equals(on(() -> screen.state().get("n"))) && "3".equals(shown),
                "メニューの無い画面に、サーバーの値・画面の値・打った値が順に届き、後に書いた値が出る（%s、ページ %s）", screen.heard, shown);
        doing(() -> MC.setScreen(new Screen(Component.literal("other")) {
            @Override public boolean isPauseScreen() { return false; } // 既定では 1 人用のサーバーが止まり、値が送られない
        }));
        server(p -> EnderFrameAPI.get().stateOf(id, id).set("n", 4));
        boolean below = until(() -> screen.heard.contains("4"), 3000);
        doing(() -> MC.setScreen(screen));
        frames(10);
        say(below, "上に別の画面が出ている間も、見張りに届く（%s）", screen.heard);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        frames(10);
        boolean left = MC.screen == screen;
        doing(() -> key(InputConstants.KEY_ESCAPE));
        boolean closed = until(() -> MC.screen == null && !open(id), 3000);
        int reads = screen.reads.get();
        frames(10);
        say(left && closed && screen.reads.get() == reads, "1 回目の Esc は欄を抜け（%s）、2 回目で閉じ（%s）、結びも外れる（閉じた後に読んだ回数 %d）", left, closed, screen.reads.get() - reads);
        say(screen.threads.equals(Set.of("Render thread")), "見張りと読み口は Minecraft のスレッドで動く（%s）", screen.threads);
    }

    // ------------------------------------------------------------------ ページの差し替え（EF8-2）

    private static String form(int[] c, String title) {
        return "<body style='margin:0;background:rgb(%d,%d,%d)'><p id='title'>%s</p><p id='count'>{{count}}</p><input id='name' oninput='server:rename'></body>"
                .formatted(c[0], c[1], c[2], title);
    }

    private static String text(String id) {
        return on(() -> {
            var session = ClientWebManager.getSession("pages:form");
            return session == null ? "" : session.answerOrLast("text:" + id, () -> session.element(id).getTextContent());
        });
    }

    private static String typed() {
        return on(() -> ClientWebManager.getSession("pages:form").fieldValue("name"));
    }

    private static void update() {
        String[] name = {""};
        server(p -> EnderFrameAPI.get().open(p, Ui.html(form(RED, "one")).session("pages:form")).set("count", 1)
                .onAction("rename", (who, payload) -> name[0] = payload.getString("Value")));
        until(() -> MC.screen != null && "1".equals(text("count")), 5000);
        frames(30);
        doing(() -> {
            ClientWebManager.getSession("pages:form").onLogic(() -> ClientWebManager.getSession("pages:form").element("name").focus());
            OsInput.typed('a');
            OsInput.typed('b');
        });
        say(until(() -> "ab".equals(name[0]), 3000), "打った値がサーバーの動作に届く（%s）", name[0]);
        server(p -> UIStateManager.findState("pages:form").set("count", 2).loadHtml(form(GREEN, "two")));
        until(() -> "two".equals(text("title")), 5000);
        doing(() -> OsInput.typed('c'));
        frames(30);
        say("two".equals(text("title")) && "2".equals(text("count")) && "abc".equals(typed()),
                "開いたままページを替えても、打った値とフォーカスが残る（%s・%s・%s）", text("title"), text("count"), typed());
        hud("替えたページの背景", 640, 600, GREEN, true);
        shot("update");
        server(p -> UIStateManager.close("pages:form"));
        say(until(() -> MC.screen == null && !open("pages:form"), 3000), "サーバーが閉じると、画面も閉じる");
    }

    /** 続けて打った値が、打った順にサーバーへ届くか（EF2-19）。1 字目をページのスレッドが、2 字目を Minecraft のスレッドがその場で処理する所を、毎回作る。 */
    private static void typing() {
        List<String> got = new CopyOnWriteArrayList<>();
        server(p -> EnderFrameAPI.get().open(p, Ui.html(form(RED, "typing")).session("pages:form")).set("count", 1)
                .onAction("rename", (who, payload) -> got.add(payload.getString("Value"))));
        until(() -> MC.screen != null && "1".equals(text("count")), 5000);
        var page = on(() -> ClientWebManager.getSession("pages:form"));
        page.post(() -> page.element("name").focus());
        frames(10);
        for (int i = 0; i < 20; i++) {
            doing(() -> {
                page.post(() -> sleep(1));
                OsInput.typed('a');
                sleep(5);
                OsInput.typed('b');
            });
            frames(3);
        }
        String all = "ab".repeat(20);
        boolean last = until(() -> !got.isEmpty() && got.getLast().equals(all), 3000);
        int back = 0;
        for (int i = 1; i < got.size(); i++) if (got.get(i).length() < got.get(i - 1).length()) back++;
        say(last && back == 0 && all.equals(typed()), "続けて打った値が、打った順にサーバーへ届く（届いた %d 回のうち、古い値に戻った %d 回。最後は %d 字、ページは %d 字）",
                got.size(), back, got.isEmpty() ? 0 : got.getLast().length(), typed().length());
        server(p -> UIStateManager.close("pages:form"));
        until(() -> MC.screen == null, 3000);
    }

    private static void busy() {
        ClientSession page = on(() -> EnderFrameClientAPI.get().open(Ui.html("<p>busy</p>").session("pages:busy")));
        until(() -> MC.screen != null, 5000);
        frames(30);
        page.post(() -> sleep(3000)); // MOD の重い処理が、ページの論理のスレッドで動いている
        sleep(200);
        CompatCheck.longestGap.set(0);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        doing(page::close);
        sleep(3500);
        long ms = CompatCheck.longestGap.get() / 1_000_000;
        say(MC.screen == null && !open("pages:busy") && ms < 500, "3 秒かかる仕事が動いているページを閉じても、ゲームが止まらない（最も長いフレーム %d ms）", ms);
    }

    // ------------------------------------------------------------------ アイテムの面と設定画面（EF8-4。公開の口だけから出す）

    /** 手に持ったアイテムの面の色の画素の数。 */
    private static int held() {
        frames(30);
        sleep(500);
        return on(() -> {
            try (NativeImage img = Picture.take()) {
                int n = 0;
                for (int y = 0; y < img.getHeight(); y += 2) for (int x = 0; x < img.getWidth(); x += 2) {
                    int abgr = Picture.abgr(img, x, y), red = abgr & 255, green = abgr >> 8 & 255, blue = abgr >> 16 & 255;
                    if (red > 90 && blue > 90 && green < 40 && Math.abs(red - blue) < 12) n++;
                }
                return n;
            }
        });
    }

    private static void item() {
        doing(() -> ClientTemplateManager.registerTemplate("pages:held", "<body style='margin:0;background:rgb(192,0,192)'></body>"));
        server(p -> EnderFrameAPI.get().showSurface(p, Ui.template("pages:held").instance("pages:held"), 512, 384));
        command("item replace entity @a weapon.mainhand with enderframelib_devtools:blank_item");
        until(() -> open("pages:held"), 5000);
        int before = held();
        Function<ItemStack, String> finder = stack -> stack.is(DisplayContent.BLANK_ITEM) ? "pages:held" : null;
        Predicate<ItemStack> never = stack -> false;
        doing(() -> Surfaces.addItemSessionFinder(finder));
        int found = held();
        shot("held");
        doing(() -> Surfaces.addItemCondition(never));
        int refused = held();
        doing(() -> Surfaces.removeItemCondition(never));
        int again = held();
        doing(() -> Surfaces.removeItemSessionFinder(finder));
        int after = held();
        say(before == 0 && found > 500 && refused == 0 && again > 500 && after == 0,
                "手に持ったアイテムに、探し方を足すと映り、条件が偽の間と外した後は映らない（%d・%d・%d・%d・%d 画素）", before, found, refused, again, after);
        server(p -> EnderFrameAPI.get().hideSurface(p, Ui.template("pages:held").instance("pages:held")));
        command("item replace entity @a weapon.mainhand with minecraft:air");
    }

    private static void settings() {
        EnderConfigManager.RegisteredConfig config = EnderConfigManager.getConfig("enderframelib");
        String row = EnderConfigManager.rowElementId(config.fields.getFirst());
        doing(() -> MC.setScreen(ConfigScreens.create(null, "enderframelib")));
        String id = on(() -> ((EnderScreen) MC.screen).getWebSessionId());
        boolean shown = until(() -> on(() -> ((EnderScreen) MC.screen).elementBounds(row) != null), 5000);
        frames(30);
        shot("settings");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(shown && until(() -> MC.screen == null && !open(id), 3000), "設定画面が開き、Esc で閉じるとセッションが残らない");

        // ほかの MOD が、ID だけで、MOD の一覧の「Config」に自分の設定の画面を付ける（EF10-2）
        String opened = on(() -> {
            ModContainer mod = ModList.get().getModContainerById("enderframelib").orElseThrow();
            IConfigScreenFactory own = mod.getCustomExtension(IConfigScreenFactory.class).orElseThrow();
            ConfigScreens.register("enderframelib");
            IConfigScreenFactory given = mod.getCustomExtension(IConfigScreenFactory.class).orElseThrow();
            Screen screen = given == own ? null : given.createScreen(mod, null);
            mod.registerExtensionPoint(IConfigScreenFactory.class, own);
            return screen == null ? "無い" : screen.getClass().getSimpleName();
        });
        say(opened.equals("EnderConfigScreen"), "MOD の一覧に、設定の画面を付けられる（%s）", opened);
    }

    /** 暗い所でも同じ明るさで描く値。 */
    private static final int FULL_BRIGHT = 0xF000F0;

    /** ほかの MOD のレンダラーから描くページとアイテムの面。ページの HTML は Java から渡し（青）、色はページの拡張が替える（緑）。 */
    private static void drawn() {
        Function<String, String> source = id -> id.equals("pages:made") ? "<body style='margin:0;background:rgb(0,0,192)' data-pages-green></body>" : null;
        Function<String, Extension> green = id -> id.equals("pages:made") ? ctx -> ctx.behaviors().register("data-pages-green", Green::new) : null;
        Function<ItemStack, String> finder = stack -> stack.is(DisplayContent.BLANK_ITEM) ? "pages:made" : null;
        ItemStack item = new ItemStack(DisplayContent.BLANK_ITEM);
        ItemSurfaceSpec whole = ItemSurfaceSpec.centered(64, 64, 1f);
        boolean[] drew = new boolean[2];
        WorldDraw.Painter painter = (pose, buffer) -> {
            pose.translate(2.0, -58.0, 8.0); // 北（カメラの方）を向けるので、ページの右は西
            pose.mulPose(Axis.YP.rotationDegrees(180));
            drew[0] = Surfaces.drawPage("pages:made", 1f, pose, buffer, FULL_BRIGHT);
            pose.translate(2.0, -1.0, 0.0); // アイテムの空間は左下が原点
            drew[1] = Surfaces.drawItem(item, ItemDisplayContext.FIXED, pose, buffer, FULL_BRIGHT, whole);
        };
        doing(() -> {
            EnderFrameClientAPI.get().addTemplateSource(source);
            EnderFrameClientAPI.get().addPageExtension(green);
            Surfaces.addItemSessionFinder(finder);
        });
        server(p -> EnderFrameAPI.get().showSurface(p, Ui.template("pages:made").instance("pages:made"), 64, 64));
        until(() -> open("pages:made"), 5000);
        Runnable stop = on(() -> WorldDraw.listen(painter));
        until(() -> drew[0] && drew[1], 5000);
        faceSouth();
        doing(() -> showHud(false));
        frames(60);
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] page = pixel(img, 1.5, -58.5, 8), held = pixel(img, -0.5, -58.5, 7.5), beside = pixel(img, 0.5, -58.5, 8);
                say(drew[0] && near(page, GREEN, 6), "自分のレンダラーから描いたページが映る（Java のテンプレートとページの拡張。%d,%d,%d）", page[0], page[1], page[2]);
                say(drew[1] && near(held, GREEN, 6), "自分のレンダラーから描いたアイテムの面が映る（%d,%d,%d）", held[0], held[1], held[2]);
                say(!near(beside, GREEN, 24), "面の外には何も描かない（%d,%d,%d）", beside[0], beside[1], beside[2]);
            }
        });
        shot("drawn");
        doing(() -> {
            showHud(true);
            stop.run();
            Surfaces.removeItemSessionFinder(finder);
            EnderFrameClientAPI.get().removePageExtension(green);
            EnderFrameClientAPI.get().removeTemplateSource(source);
        });
        server(p -> EnderFrameAPI.get().hideSurface(p, Ui.template("pages:made").instance("pages:made")));
        say(on(() -> ClientTemplateManager.getTemplate("pages:made")) == null, "外した取得元のテンプレートは残らない");
    }

    private record Green(Element element) implements ElementBehavior {
        @Override public void connected() { element.setAttribute("style", "margin:0;background:rgb(0,192,0)"); }
    }

    // ------------------------------------------------------------------ ワールドの画面（EF2-3・EF2-8）

    /** 色を読む位置は、この場所と向きで決めてある。途中でマウスが動くと向きがずれるので、読む前に戻す。 */
    private static void faceSouth() { command("tp @a 0.5 -60 0.5 0 0"); }

    private static void swatches(String when) {
        faceSouth();
        doing(() -> showHud(false)); // チャットの背景が画面に重なる
        frames(60);
        sleep(1500);
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] wall = pixel(img, 0.5, -59.5, 8), hologram = pixel(img, 3.5, -58.75, 8);
                say(near(wall, RED, 6), "%s、置いた画面が映る（%d,%d,%d）", when, wall[0], wall[1], wall[2]);
                say(near(hologram, RED, 6), "%s、ホログラムが映る（%d,%d,%d）", when, hologram[0], hologram[1], hologram[2]);
            }
        });
        doing(() -> showHud(true));
    }

    private static void world() {
        command("ef dev place 1 -60 8 north 3 2 " + SWATCHES + " 96 64 pages_wall",
                "ef hologram spawn pages_holo 3.5 -58.5 8.0 " + SWATCHES + " 1.5 1 north");
        swatches("出した直後");
        shot("placed");
        say(viewers("pages_wall") == 1 && viewers("holo_pages_holo") == 1, "見ている間は、閲覧者が 1 人");

        command("tp @a 0.5 -60 0.5 180 0");
        frames(30);
        doing(() -> { // 見えなくなって 2 分と 10 秒が過ぎたことにする（実際に待たない）
            HiddenScreens later = new HiddenScreens();
            double now = ClientFrameClock.now() + SessionUse.SURFACE_IDLE_MS + 1000;
            later.tick(MC.screen, now);
            later.tick(MC.screen, now + SessionUse.GRACE_MS + 1000);
        });
        say(until(() -> viewers("pages_wall") == 0 && viewers("holo_pages_holo") == 0, 5000) && !open("pages_wall"), "背を向けたまま時間が過ぎると、閲覧者が 0 人");
        server(p -> UIStateManager.evictIdlePages(System.currentTimeMillis() + 11 * 60 * 1000L)); // さらに 10 分
        swatches("放置した後に振り向くと");
        shot("back");

        CompatCheck.reopen();
        swatches("ワールドを開き直しても");
        shot("reopened");
        command("ef hologram remove pages_holo");
        CompatCheck.reopen();
        faceSouth(); // 向きがずれていると、残っていても見落とす
        frames(60);
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = pixel(img, 3.5, -58.75, 8);
                say(!near(got, RED, 24), "消したホログラムは、開き直しても戻らない（%d,%d,%d）", got[0], got[1], got[2]);
            }
        });
        command("fill -10 -60 8 10 -50 8 air"); // 続けて流すスクリプトの前に立たせない
    }
}
