package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtest.compat.mc.OsInput;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.resource.PageOrigin;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.HTMLImageElement;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.KeyboardEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * 頁のファイルを直したときの実機の確認（{@code -Dcompat.check=reload}。EF6-1）。{@code src/devTest/resources} の見本（{@code devtest_reload*}）を
 * 書き換え、開いた画面と世界に置いた画面が、ビルドも {@code /reload} も無しに替わるかを見る。書き換えたファイルは、終わると元に戻す。
 */
final class ReloadCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PANEL = "reload:panel", FORM = "reload:form", BOARD = "reload_board";
    private static final int[] RED = {192, 0, 0}, GREEN = {0, 160, 0};
    private static final Map<Path, String> WAS = new HashMap<>();

    private ReloadCheck() {}

    static void run() throws IOException {
        Path src = sources(), ui = src.resolve("assets/enderframelib/enderframe_ui");
        try {
            command("fill -3 -60 6 3 -57 9 air", "tp @a 0.5 -60 0.5 0 0",
                    "ef screen place 1 -60 8 north 3 2 enderframelib:devtest_reload_board 96 64 " + BOARD);
            PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("enderframelib:devtest_reload").instance(PANEL)).set("count", 7));
            say(until(() -> "one 7 page".equals(panel()), 10_000), "見本の頁が開く（%s）", panel());
            keys();
            saved(ui);
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> on(() -> MC.screen == null), 3000);
            placed(src.resolve("data/enderframelib/enderframe_ui/devtest_reload_board.html"));
            reload();
            serverPack();
            placedPages();
        } finally {
            for (var e : WAS.entrySet()) Files.writeString(e.getKey(), e.getValue());
            EnderFrameBuiltInConfig.CURRENT.developerMode = false;
            command("fill -3 -60 6 3 -57 9 air");
        }
    }

    /** 作業ツリーの {@code src/devTest/resources}（起動先は {@code build/} の中）。 */
    private static Path sources() {
        for (Path at = Path.of("").toAbsolutePath(); at != null; at = at.getParent()) {
            Path found = at.resolve("src/devTest/resources");
            if (Files.isDirectory(found)) return found;
        }
        throw new IllegalStateException("src/devTest/resources が無い");
    }

    private static void edit(Path file, String from, String to) throws IOException {
        String now = Files.readString(file);
        if (!now.contains(from)) throw new IllegalStateException(file + " に " + from + " が無い");
        WAS.putIfAbsent(file, now);
        Files.writeString(file, now.replace(from, to));
    }

    /** F5 は、開発者モードのときだけ効く。F12 は DevTools のキーで、開発の起動では初めから効き、頁には届かない（EF13-7）。 */
    private static void keys() {
        change();
        doing(() -> key(InputConstants.KEY_F5));
        frames(40);
        say("one 7 java".equals(panel()), "遊ぶ人の F5 では、頁が替わらない（%s）", panel());
        shot("reload-player");
        EnderFrameBuiltInConfig.CURRENT.developerMode = true;
        doing(() -> key(InputConstants.KEY_F5));
        say(until(() -> "one 7 page".equals(panel()), 3000), "開発者モードの F5 で読み直し、サーバーの値が残る（%s）", panel());
        EnderFrameBuiltInConfig.CURRENT.developerMode = false;
        inspector();
    }

    /** F12 の帯は、頁の左上に出る（頁はどこも赤）。 */
    private static void inspector() {
        read(PANEL, s -> { s.dom().addEventListener("keydown", e -> s.element("java").setTextContent(((KeyboardEvent) e).getKey())); return ""; }, "");
        doing(() -> key(InputConstants.KEY_F12));
        say(until(() -> !near(corner(), RED, 60), 3000), "DevTools のある起動では、F12 で要素の案内が出る（左上の色 %s）", java.util.Arrays.toString(corner()));
        frames(10);
        shot("reload-inspector");
        doing(() -> key(InputConstants.KEY_F12));
        say(until(() -> near(corner(), RED, 6), 3000), "もう 1 度押すと消える（%s）", java.util.Arrays.toString(corner()));
        doing(() -> key(InputConstants.KEY_F11 + 2)); // F13
        say(until(() -> panel().endsWith(" F13"), 3000), "頁にはほかのキーが届き、F12 は届かない（%s）", panel());
        change();
    }

    /** 開いた頁の、左上の角の色。 */
    private static int[] corner() {
        return on(() -> {
            var page = ((EnderScreen) MC.screen).getWebViewportBounds();
            double scale = MC.getWindow().getGuiScale();
            try (NativeImage img = Picture.take()) {
                return CompatCheck.average(img, (int) ((page.getX() + 2) * scale), (int) ((page.getY() + 2) * scale));
            }
        });
    }

    /** 開いたまま、CSS と HTML を保存する。 */
    private static void saved(Path ui) throws IOException {
        type(PANEL);
        change();
        edit(ui.resolve("devtest_reload.css"), "rgb(192, 0, 0)", "rgb(0, 160, 0)");
        long ms = took(() -> near(background(), GREEN, 6));
        say(ms >= 0 && "one 7 java".equals(panel()) && "ab".equals(typed(PANEL)), "CSS を保存すると、打った文字と Java が変えた所を残して、色だけが替わる（%s・%s）",
                panel(), typed(PANEL));
        shot("reload-css");
        edit(ui.resolve("devtest_reload.html"), "one", "two");
        long html = took(() -> "two 7 page".equals(panel()));
        say(html >= 0, "HTML を保存すると、頁を読み直し、サーバーの値が残る（%s）", panel());
        note("保存から替わるまで: CSS %d ms、HTML %d ms", ms, html);
    }

    /** 世界に置いた画面のデータパックの頁。{@code /reload} は打たない。 */
    private static void placed(Path page) throws IOException {
        doing(() -> showHud(false)); // チャットの帯が、色を見る所に重なる
        say(until(() -> near(world(), RED, 6), 10_000), "置いた画面が映る");
        edit(page, "rgb(192, 0, 0)", "rgb(0, 160, 0)");
        long ms = took(() -> near(world(), GREEN, 6));
        say(ms >= 0, "データパックの頁を保存すると、置いた画面が替わる");
        note("保存から、置いた画面が替わるまで: %d ms", ms);
        shot("reload-placed");
        doing(() -> showHud(true));
    }

    /** 見張りの気づかない元（Java の口）の頁は、{@code /reload} で替わる。 */
    private static void reload() {
        AtomicReference<String> page = new AtomicReference<>("<p id=title>one</p><input id=name>");
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.html(page.get()).session(FORM)).loadFrom(page::get));
        say(until(() -> "one".equals(text(FORM, "title")), 5000), "サーバーの頁が開く");
        type(FORM);
        page.set("<p id=title>two</p><input id=name>");
        sleep(1500);
        boolean before = "one".equals(text(FORM, "title"));
        command("reload");
        say(until(() -> "two".equals(text(FORM, "title")), 20_000) && before && "ab".equals(typed(FORM)),
                "/reload で、開いている頁が替わり、打った文字が残る（%s・%s）", text(FORM, "title"), typed(FORM));
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> on(() -> MC.screen == null), 3000);
    }

    /** サーバーが、手元と同じ名前のファイルの入ったパックを配る。配られた頁はサーバーのもの、パックが外れると手元のものに戻る（EF10-4）。 */
    private static void serverPack() throws IOException {
        String id = "reload:pack";
        Path zip = Files.createTempFile("server-pack", ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (var file : Map.of("pack.mcmeta", "{\"pack\":{\"description\":\"test\",\"pack_format\":34,\"supported_formats\":[34,999],\"min_format\":34,\"max_format\":999}}",
                    "assets/enderframelib/enderframe_ui/devtest_reload.html", "<p id=title>pack</p>").entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("enderframelib:devtest_reload").instance(id)));
        boolean own = until(() -> !text(id, "title").isEmpty() && origin(id) == PageOrigin.OWN, 10_000);
        String before = text(id, "title") + "・" + origin(id);
        UUID pack = UUID.randomUUID();
        doing(() -> {
            MC.getDownloadedPackSource().allowServerPacks(); // 1 人用の世界では、サーバーの代わりに許す
            MC.getDownloadedPackSource().pushLocalPack(pack, zip);
        });
        boolean server = until(() -> text(id, "title").equals("pack") && origin(id) == PageOrigin.SERVER, 60_000);
        String during = text(id, "title") + "・" + origin(id);
        doing(() -> MC.getDownloadedPackSource().popPack(pack));
        boolean back = until(() -> before.equals(text(id, "title") + "・" + origin(id)), 60_000);
        say(own && server && back, "サーバーのパックが同じ名前の頁を配ると、開いている頁が替わってサーバーの頁になり、外れると手元の頁に戻る（%s → %s → %s）",
                before, during, text(id, "title") + "・" + origin(id));
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> on(() -> MC.screen == null), 3000);
        Files.deleteIfExists(zip);
    }

    /** ゲームのフォルダーに置いた頁（EF11-1）。作るファイルは、この起動のフォルダーの中だけ。 */
    private static void placedPages() throws IOException {
        String id = "reload:placed";
        Path folder = Path.of("").toAbsolutePath().resolve("enderframelib/pages/check");
        String page = "<link rel=stylesheet href='look.css'><p id=title>one</p><img id=pic src='pic.png'>";
        try {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("shop.html"), page);
            Files.writeString(folder.resolve("look.css"), "body{background:rgb(192, 0, 0)}");
            Files.write(folder.resolve("pic.png"), png(40, 0xFFFFFF00));
            PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("pages:check/shop").instance(id)));
            say(until(() -> text(id, "title").equals("one") && near(background(), RED, 6) && picture(id) == 40, 10_000) && origin(id) == PageOrigin.OWN,
                    "フォルダーに置いただけの頁が、相対の名前の CSS と画像ごと、手元の頁として開く（%s・画像の幅 %d）", origin(id), picture(id));
            shot("reload-placed");
            Files.writeString(folder.resolve("look.css"), "body{background:rgb(0, 160, 0)}");
            Files.write(folder.resolve("pic.png"), png(90, 0xFF00FFFF));
            long ms = took(() -> near(background(), GREEN, 6) && picture(id) == 90);
            Files.writeString(folder.resolve("shop.html"), page.replace("one", "two"));
            long html = took(() -> text(id, "title").equals("two"));
            say(ms >= 0 && html >= 0, "保存すると、CSS・画像・HTML のどれも開いた頁に出る（CSS と画像 %d ms、HTML %d ms）", ms, html);
            shot("reload-placed-saved");
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> on(() -> MC.screen == null), 3000);

            Files.writeString(folder.resolve("later.html"), page.replace("one", "served"));
            command("ef open @a pages:check/later");
            say(until(() -> shown("served") && near(background(), GREEN, 6), 10_000), "起動した後に置いた頁を、コマンドで開ける（サーバーの頁）");
            Files.writeString(folder.resolve("later.html"), page.replace("one", "served again"));
            say(took(() -> shown("served again")) >= 0, "サーバーの頁も、保存すると替わる");
            shot("reload-placed-served");
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> on(() -> MC.screen == null), 3000);
        } finally {
            for (String file : new String[]{"shop.html", "later.html", "look.css", "pic.png", ""}) Files.deleteIfExists(folder.resolve(file));
        }
    }

    /** 開いている画面の頁の題が {@code title} で、画像も出ているか。 */
    private static boolean shown(String title) {
        return on(() -> MC.screen instanceof EnderScreen s ? s.support().sessionId() : null) instanceof String id && text(id, "title").equals(title) && picture(id) == 90;
    }

    private static int picture(String id) { return read(id, s -> s.element("pic") instanceof HTMLImageElement i ? i.getNaturalWidth() : 0, 0); }

    private static byte[] png(int width, int argb) throws IOException {
        BufferedImage image = new BufferedImage(width, 30, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < width; x++) for (int y = 0; y < 30; y++) image.setRGB(x, y, argb);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static @Nullable PageOrigin origin(String id) {
        SessionContext s = on(() -> ClientWebManager.getSession(id));
        return s == null ? null : s.origin();
    }

    private static long took(BooleanSupplier done) {
        long from = System.nanoTime();
        return until(done, 8000) ? (System.nanoTime() - from) / 1_000_000 : -1;
    }

    static <T> T read(String id, Function<SessionContext, T> logic, T none) {
        SessionContext s = on(() -> ClientWebManager.getSession(id));
        if (s == null) return none;
        CompletableFuture<T> out = new CompletableFuture<>();
        s.post(() -> out.complete(logic.apply(s)));
        return out.completeOnTimeout(none, 5, TimeUnit.SECONDS).join();
    }

    static String text(String id, String element) {
        return read(id, s -> s.element(element) == null ? "" : s.element(element).getTextContent().strip(), "");
    }

    private static String panel() { return text(PANEL, "title") + " " + text(PANEL, "count") + " " + text(PANEL, "java"); }

    private static String typed(String id) { return read(id, s -> ((HTMLInputElement) s.element("name")).getValue(), ""); }

    private static void change() { read(PANEL, s -> { s.element("java").setTextContent("java"); return ""; }, ""); }

    private static void type(String id) {
        read(id, s -> { ((HTMLElement) s.element("name")).focus(); return ""; }, "");
        doing(() -> {
            OsInput.typed('a');
            OsInput.typed('b');
        });
        until(() -> "ab".equals(typed(id)), 3000);
    }

    /** 開いた画面の、文字の無い所の色。 */
    private static int[] background() {
        return on(() -> {
            try (NativeImage img = Picture.take()) {
                return CompatCheck.average(img, img.getWidth() / 2, img.getHeight() * 5 / 6);
            }
        });
    }

    /** 置いた画面の、文字の無い所の色。 */
    private static int[] world() {
        return on(() -> {
            try (NativeImage img = Picture.take()) {
                return CompatCheck.pixel(img, 0.0, -59.5, 8);
            }
        });
    }
}
