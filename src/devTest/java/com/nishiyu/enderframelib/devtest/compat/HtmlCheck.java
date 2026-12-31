package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.away;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.button;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.gui;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.has;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.press;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.read;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.text;
import static com.nishiyu.enderframelib.devtest.compat.StyleCheck.FOLDER;
import static com.nishiyu.enderframelib.devtest.compat.StyleCheck.INPUT;
import static com.nishiyu.enderframelib.devtest.compat.StyleCheck.line;
import static com.nishiyu.enderframelib.devtest.compat.StyleCheck.type;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;

/**
 * パネルで HTML を直す・ページの出力を読む・レイヤーを見る（{@code html}。EF13-9）: 手元のファイルのページを、本物のマウスとキーで、属性・要素・色を替えて保存する。
 * コンソールは、Rhino がある起動（{@code -PefKubejs}）では JavaScript を、無い起動ではセレクターを打つ。
 */
final class HtmlCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Path FILE = FOLDER.resolve("devtest_html.html");
    private static final String TEXT = """
            <title>Html</title>
            <style>body{margin:0;background:#26313d;color:white;font:15px sans-serif;padding:10px} .buy{background:#aa2222;color:white;margin:6px;border:3px solid gold;padding:8px 14px} .big{font-size:24px} .top{position:relative;z-index:2}</style>
            <h1 id=top>Html</h1>
            <div id="shop">
              <button id="buy" class="buy">Buy</button>
              <p class="top">Gold <b>120</b></p>
            </div>
            <script>console.log("hello", {gold: 120}); console.warn("careful");</script>
            """;

    private HtmlCheck() {}

    static void run() throws IOException {
        PanelCheck.shop();
        PanelCheck.f12();
        PanelCheck.opened();
        try {
            steps();
        } finally {
            PanelCheck.shut();
        }
    }

    /** パネルを出してから。 */
    static void steps() throws IOException {
        String clipboard = on(() -> MC.keyboardHandler.getClipboard());
        Files.createDirectories(FOLDER);
        Files.writeString(FILE, TEXT);
        try {
            StyleCheck.open("pages:devtest_html");
            say(until(() -> OnPage.text("#top").equals("Html"), 8000), "直すページが出る");
            choose();
            attributes();
            elements();
            saved();
            colors();
            layers();
            console();
            StyleCheck.closeScreen();
        } finally {
            Files.deleteIfExists(FILE);
            doing(() -> MC.keyboardHandler.setClipboard(clipboard));
        }
    }

    private static void choose() {
        button("tab:elements");
        button("pick");
        OnPage.move(OnPage.at("#buy"));
        sleep(500);
        shot("html-0-parts"); // 余白・枠・内側・中身の塗り分け
        OnPage.click(OnPage.at("#buy"));
        say(until(() -> text(".row.on").contains("id=\"buy\""), 3000), "ボタンを選ぶ: %s", text(".row.on"));
    }

    /** 木の、字 {@code part} のある行を押す。 */
    private static void row(String part) {
        double[] at = read(p -> {
            for (var each : p.dom().querySelectorAll("#tree_rows .row")) {
                if (!(each instanceof Element row) || !row.getTextContent().contains(part)) continue;
                var box = row.getBoundingClientRect();
                return new double[] {box.getX() + 160, box.getY() + box.getHeight() / 2}; // 左の端には ▾ がある
            }
            return null;
        }, null);
        if (at == null) throw new IllegalStateException("木に " + part + " の行が無い");
        OnPage.click(gui(at[0], at[1]));
        sleep(150);
    }

    private static String onPage(String selector) { return OnPage.read(s -> s.dom().querySelector(selector) == null ? "" : s.dom().querySelector(selector).getOuterHTML(), "?"); }

    private static int count(String selector) {
        return OnPage.read(s -> {
            int n = 0;
            for (var each : s.dom().querySelectorAll(selector)) n++;
            return n;
        }, -1);
    }

    private static String clipboard() { return on(() -> MC.keyboardHandler.getClipboard()); }

    private static void attributes() {
        button("detail:attributes");
        say(until(() -> has(line("class", ".v")), 3000), "書いてある属性が並ぶ: %s", text(".details"));
        press(line("class", ".v"));
        type("big");
        sleep(200);
        say(count(".big") == 0, "属性は、決めるまでページに出ない");
        shot("html-1-attribute");
        StyleCheck.enter();
        say(until(() -> count("#buy.big") == 1, 3000), "Enter でページに出る: %s", onPage("#buy"));
        press(".details p.head [onclick^='add:']");
        type("title=shop");
        doing(() -> CompatCheck.key(InputConstants.KEY_RETURN));
        doing(() -> CompatCheck.key(InputConstants.KEY_ESCAPE));
        say(until(() -> onPage("#buy").contains("title=\"shop\""), 3000), "属性を足せる: %s", onPage("#buy"));
        until(() -> !line("title", "[onclick^=remove]").endsWith("'']"), 3000); // 行は、ページより少し後に替わる
        press(line("title", "[onclick^=remove]"));
        say(until(() -> !onPage("#buy").contains("title"), 3000), "属性を外せる: %s", onPage("#buy"));
    }

    private static void elements() {
        button("act:twice");
        say(until(() -> count("#shop button") == 2, 3000), "複製: %s", onPage("#shop"));
        away();
        sleep(300);
        shot("html-2-twice");
        button("act:remove");
        say(until(() -> count("#shop button") == 1, 3000), "選ばれた複製を消す: %s", onPage("#shop"));
        button("edits:undo");
        button("edits:undo");
        say(until(() -> count("#shop button") == 1 && count("#buy") == 1, 3000), "2 回元に戻すと、初めの 1 つ: %s", onPage("#shop"));
        button("pick");
        OnPage.click(OnPage.at("#buy"));
        until(() -> text(".row.on").contains("id=\"buy\""), 3000);
        button("act:hide");
        say(until(() -> OnPage.at("#buy") == null || OnPage.read(s -> s.element("buy").getBoundingClientRect().getWidth(), 1.0) == 0, 3000), "隠す: %s", onPage("#buy"));
        button("act:hide");
        say(until(() -> OnPage.read(s -> s.element("buy").getBoundingClientRect().getWidth(), 0.0) > 0, 3000) && !onPage("#buy").contains("style"), "もう一度押すと、また見える: %s", onPage("#buy"));
        button("act:copy");
        say(until(() -> clipboard().contains("<button id=\"buy\""), 2000), "HTML をコピーできる: %s", clipboard());
        button("act:selector");
        say(until(() -> clipboard().equals("#buy"), 2000), "セレクターをコピーできる: %s", clipboard());
        row("id=\"shop\"");
        say(until(() -> text(".row.on").contains("id=\"shop\""), 2000), "親を選ぶ: %s", text(".row.on"));
        button("act:inside");
        until(() -> has("#html"), 2000);
        press("#html");
        sleep(200);
        for (char c : "<i class=new>new</i>".toCharArray()) OnPage.type(InputConstants.KEY_1, c);
        away();
        sleep(200);
        shot("html-3-writing");
        button("act:apply");
        say(until(() -> count("#shop > i.new") == 1 && !has("#html"), 3000), "中に足す: %s", onPage("#shop"));
        shot("html-3-added");
        button("act:edit");
        say(until(() -> has("#html"), 3000), "足した要素を、続けて直せる: %s / %s", text(".row.on"), text(".writing p"));
        shot("html-3-again");
        say(until(() -> area().equals("<i class=new>new</i>"), 2000), "その要素の HTML が、欄に入る: %s", area());
        button("act:cancel");
        say(until(() -> !has("#html"), 2000), "やめられる");
    }

    private static String area() { return read(p -> p.element("html") instanceof HTMLTextAreaElement area ? area.getValue() : "", ""); }

    private static void saved() throws IOException {
        button("edits:save");
        String wanted = TEXT.replace("class=\"buy\">Buy", "class=\"big\">Buy");
        say(until(() -> file().contains("class=new"), 3000) && file().lines().filter(l -> !wanted.contains(l)).count() == 1, "保存すると、直した所だけが変わる: %s", file());
        say(until(() -> text("#edits_said").contains("devtest_html.html"), 2000), "保存したと言う: %s", text("#edits_said"));
        sleep(1500); // 見張りの回を待つ
        say(count("#shop > i.new") == 1 && count("#buy.big") == 1, "保存した後も、ページはそのまま: %s", onPage("#shop"));
    }

    private static String file() {
        try {
            return Files.readString(FILE);
        } catch (IOException e) {
            return e.toString();
        }
    }

    /** 色のサンプルを押して、色を選ぶ。 */
    private static void colors() {
        row("<body");
        button("detail:style");
        String body = "body";
        until(() -> has(line("background", ".v")), 3000);
        String before = background(body);
        press(line("background", ".swatch"));
        say(until(() -> has("#color") && has(INPUT), 3000), "色のサンプルを押すと、欄と、色を選ぶ所が出る");
        double[] at = PanelCheck.box("#color");
        OnPage.click(gui(at[0] + 90, at[1] - 30));
        say(until(() -> !background(body).equals(before), 3000) && has(INPUT), "選んだ色がすぐページに出て、欄は開いたまま: %s → %s（%s）", before, background(body), field());
        shot("html-4-colors");
        doing(() -> CompatCheck.key(InputConstants.KEY_ESCAPE));
        say(until(() -> background(body).equals(before) && !has("#color"), 3000), "Esc で元の色に戻る: %s", background(body));
    }

    private static String field() { return read(p -> p.dom().querySelector(INPUT) instanceof HTMLInputElement in ? in.getValue() : "", ""); }

    private static String background(String selector) { return OnPage.read(s -> s.dom().getDefaultView().getComputedStyle(s.dom().querySelector(selector)).getPropertyValue("background-color"), ""); }

    private static void layers() {
        button("pick");
        OnPage.click(OnPage.at("#buy"));
        until(() -> text(".row.on").contains("id=\"buy\""), 3000);
        long from = System.nanoTime();
        button("detail:layers");
        say(until(() -> has("#depth") && text(".view.on .self").matches("(?s).*\\d.*"), 3000), "レイヤーの図が出る: %s", text(".view.on .self"));
        note("レイヤーの図が出るまで %d ms（押す時間を含む）", (System.nanoTime() - from) / 1_000_000);
        away();
        sleep(300);
        shot("html-5-layers");
        double[] at = read(p -> {
            var r = p.element("depth").getBoundingClientRect();
            return new double[] {r.getX() + r.getWidth() / 2, r.getY() + r.getHeight() / 2};
        }, new double[2]);
        OnPage.move(gui(at[0], at[1]));
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, true));
        for (int i = 1; i <= 10; i++) OnPage.move(gui(at[0] + 9 * i, at[1] - 4 * i));
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, false));
        for (int i = 0; i < 3; i++) doing(() -> OsInput.wheel(1));
        frames(10);
        say(text(".row.on").contains("id=\"buy\""), "回しただけでは、選んだ要素は変わらない: %s", text(".row.on"));
        shot("html-6-turned");
        button("depth:reset");
        away();
        frames(10);
        OnPage.click(gui(at[0], at[1] - 60)); // このページは低く、図の真ん中には何も無い
        say(until(() -> !text(".row.on").isEmpty() && !text(".row.on").contains("id=\"buy\""), 3000), "図の要素を押すと、木で選ばれる: %s", text(".row.on"));
        away();
        double open = PanelCheck.pace();
        button("detail:box");
        away();
        note("1 フレーム: レイヤーの図を出して %.2f ms、ボックスの図で %.2f ms", open, PanelCheck.pace());
    }

    private static void console() {
        boolean rhino = ModList.get().isLoaded("rhino");
        button("tab:console");
        for (String level : new String[] {"log", "warn", "error", "all"}) button("console:" + level);
        if (rhino) say(until(() -> text("#console_lines").contains("hello") && text("#console_lines").contains("careful"), 3000), "ページが出した字が並ぶ: %s", text("#console_lines"));
        else say(!text(".view.on .self").isEmpty(), "Rhino が無ければ、理由を言う: %s", text(".view.on .self"));
        press("#console_code");
        until(() -> read(p -> p.dom().getActiveElement() == p.element("console_code"), false), 2000);
        for (char c : (rhino ? "$('b').textContent * 2" : "#shop b").toCharArray()) OnPage.type(InputConstants.KEY_1, c);
        doing(() -> CompatCheck.key(InputConstants.KEY_RETURN));
        String wanted = rhino ? "240" : "b";
        say(until(() -> read(p -> {
            String last = "";
            for (var each : p.dom().querySelectorAll("#console_lines .said")) last = each.getTextContent();
            return last;
        }, "").contains(wanted), 3000), "打った物の答えが出る（%s）: %s", rhino ? "JavaScript" : "セレクター", text("#console_lines"));
        away();
        sleep(300);
        shot("html-7-console" + (rhino ? "" : "-none"));
        button("console:copy");
        say(until(() -> clipboard().contains(wanted), 2000), "出力をコピーできる: %s", clipboard());
        button("console:clear");
        say(until(() -> !text("#console_lines").contains(rhino ? "240" : "#shop b"), 2000), "消せる: %s", text("#console_lines"));
        button("tab:elements");
    }
}
