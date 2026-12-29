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
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.web.HTMLElement;
import io.github.bulixengine.web.HTMLInputElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.minecraft.client.Minecraft;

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

    /** F5・F12 は、開発者モードのときだけ効く。 */
    private static void keys() {
        change();
        doing(() -> key(InputConstants.KEY_F5));
        doing(() -> key(InputConstants.KEY_F12));
        frames(40);
        say("one 7 java".equals(panel()), "遊ぶ人の F5 では、頁が替わらない（%s）", panel());
        shot("reload-player");
        EnderFrameBuiltInConfig.CURRENT.developerMode = true;
        doing(() -> key(InputConstants.KEY_F5));
        say(until(() -> "one 7 page".equals(panel()), 3000), "開発者モードの F5 で読み直し、サーバーの値が残る（%s）", panel());
        doing(() -> key(InputConstants.KEY_F12));
        frames(10);
        shot("reload-inspector");
        EnderFrameBuiltInConfig.CURRENT.developerMode = false;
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

    private static long took(BooleanSupplier done) {
        long from = System.nanoTime();
        return until(done, 8000) ? (System.nanoTime() - from) / 1_000_000 : -1;
    }

    private static <T> T read(String id, Function<SessionContext, T> logic, T none) {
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
