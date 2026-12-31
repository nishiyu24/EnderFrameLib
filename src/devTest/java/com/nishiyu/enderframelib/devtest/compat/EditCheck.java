package com.nishiyu.enderframelib.devtest.compat;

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
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.has;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.press;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.read;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/**
 * パネルでページを直して保存する（{@code edit}。EF13-1・EF13-9）: 自分のワールドのサーバーが開いたページを、本物のマウスとキーで直す。ここで見るのは、ゲームの中でだけ
 * 分かること: 本物の入力がパネルの欄にだけ届く、本物の見張りとサーバーの送り直しの後も打った文字が残る、コンソールの JavaScript（Rhino がある起動。
 * {@code -PefKubejs}）、レイヤーの図の重さと見た目。直し方の 1 つずつは、単体試験（{@code PanelSaveTest}・{@code DevPanelTest}）が見る。
 */
final class EditCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PAGE = "pages:devtest_edit", INPUT = ".details input:not([hidden])";
    private static final Path FOLDER = MC.gameDirectory.toPath().resolve("enderframelib/pages"), HTML = FOLDER.resolve("devtest_edit.html"), CSS = FOLDER.resolve("devtest_edit.css");
    private static final String STYLES = ".buy {\r\n  color: white;\r\n  background: #aa2222; /* loud */\r\n  padding: 6px 12px;\r\n}\r\n";
    private static final String TEXT = """
            <title>Edit</title><link rel="stylesheet" href="devtest_edit.css">
            <style>body{margin:0;background:#26313d;color:white;font:15px sans-serif;padding:10px} .top{position:relative;z-index:2}</style>
            <h1 id="top">Edit</h1>
            <div id="shop">
              <button id="buy" class="buy">Buy</button>
              <p class="top">Gold <b>120</b></p>
            </div>
            <input id="name" value="Alex">
            <script>console.log("hello", {gold: 120});</script>
            """, ADDED = "<i class=new>new</i>";

    /** 手元のファイルを出す画面（サーバーが開いたページでは、スクリプトは動かない）。 */
    private static final class Own extends AbstractEnderScreen {
        Own() { super(Component.literal("edit"), ResourceLocation.parse(PAGE)); }
    }

    private EditCheck() {}

    static void run() throws IOException {
        Files.createDirectories(FOLDER);
        Files.writeString(CSS, STYLES);
        Files.writeString(HTML, TEXT);
        try {
            PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.datapack(PAGE)));
            say(until(() -> OnPage.text("#top").equals("Edit"), 8000), "直すページが出る");
            PanelCheck.f12();
            PanelCheck.opened();
            styles();
            elements();
            layers();
            console();
        } finally {
            PanelCheck.shut();
            Files.deleteIfExists(HTML);
            Files.deleteIfExists(CSS);
        }
    }

    private static String style(String name) { return OnPage.read(s -> s.dom().getDefaultView().getComputedStyle(s.element("buy")).getPropertyValue(name), ""); }

    private static String value() { return OnPage.read(s -> ((HTMLInputElement) s.element("name")).getValue(), ""); }

    private static String file(Path of) {
        try {
            return Files.readString(of);
        } catch (IOException e) {
            return e.toString();
        }
    }

    /** 細部の、{@code name} の行の値を直すボタン。 */
    private static String line(String name) {
        return ".v[onclick='" + read(p -> {
            for (var each : p.dom().querySelectorAll(".details p.own")) {
                if (each instanceof Element row && row.querySelector(".n").getTextContent().equals(name + ": ") && row.querySelector(".v") != null) return row.querySelector(".v").getAttribute("onclick");
            }
            return "";
        }, "") + "']";
    }

    /** 欄を開き、打てるようになるまで待つ。 */
    private static void edit(String name) {
        press(line(name));
        until(() -> has(INPUT) && read(p -> p.dom().getActiveElement() == p.dom().querySelector(INPUT), false), 3000);
    }

    /** ページの上で選ぶ。 */
    private static void pick(String selector) {
        button("pick");
        OnPage.move(OnPage.at(selector));
        sleep(500);
    }

    private static void styles() {
        button("tab:elements");
        pick("#buy");
        shot("edit-0-parts"); // 余白・枠・内側・中身の塗り分け
        OnPage.click(OnPage.at("#buy"));
        say(until(() -> has(line("background")), 5000), "ボタンを選ぶと、書いてある CSS が並ぶ: %s", text(".details"));
        OnPage.click(OnPage.at("#name"));
        OnPage.type("x");
        String typed = value();
        edit("background");
        shot("edit-1-colors");
        OnPage.type("e"); // 持ち物のキー
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> !has(INPUT), 2000) && on(() -> MC.screen instanceof EnderScreen) && style("background-color").equals("rgb(170, 34, 34)"), "欄に打つ「e」と Esc は、ゲームの画面に届かない");
        edit("background");
        OnPage.type("blue");
        say(until(() -> style("background-color").equals("rgb(0, 0, 255)"), 3000) && file(CSS).equals(STYLES) && value().equals(typed), "打つとすぐページに出て、ファイルはまだ変わらない: %s", style("background-color"));
        doing(() -> key(InputConstants.KEY_RETURN));
        until(() -> !has(INPUT), 2000);
        button("edits:save");
        String wanted = STYLES.replace("#aa2222", "blue");
        say(until(() -> file(CSS).equals(wanted), 3000), "保存すると、直した値だけが変わる: %s", file(CSS));
        kept(typed);
    }

    /** 本物の見張りの回と、サーバーの送り直しを待っても、ページは読み直されない。 */
    private static void kept(String typed) {
        sleep(1500);
        say(typed.contains("x") && value().equals(typed) && style("background-color").equals("rgb(0, 0, 255)"), "保存した後も、ページの欄に打った字は残る: %s", value());
    }

    private static void elements() {
        String typed = value();
        button("detail:attributes");
        button("act:inside");
        until(() -> has("#html"), 2000);
        press("#html");
        sleep(200);
        for (char c : ADDED.toCharArray()) OnPage.type(InputConstants.KEY_1, c);
        away();
        shot("edit-2-writing");
        button("act:apply");
        button("edits:save");
        say(until(() -> file(HTML).contains(ADDED) && file(HTML).replaceAll("\\s*" + ADDED, "").equals(TEXT), 3000), "中に足して保存すると、足した所だけが変わる: %s", file(HTML));
        kept(typed);
        say(OnPage.read(s -> s.dom().querySelectorAll("i.new").getLength(), -1) == 1, "送り直されても、足した要素は 1 つ");
    }

    private static void layers() {
        long from = System.nanoTime();
        button("detail:layers");
        say(until(() -> has("#depth") && text(".view.on .self").matches("(?s).*\\d.*"), 3000), "レイヤーの図が出る: %s", text(".view.on .self"));
        note("レイヤーの図が出るまで %d ms（押す時間を含む）", (System.nanoTime() - from) / 1_000_000);
        away();
        frames(10);
        shot("edit-3-layers");
        double open = PanelCheck.pace();
        button("detail:box");
        away();
        note("1 フレーム: レイヤーの図を出して %.2f ms、ボックスの図で %.2f ms", open, PanelCheck.pace());
    }

    private static void console() {
        boolean rhino = ModList.get().isLoaded("rhino");
        doing(() -> MC.setScreen(new Own()));
        say(until(() -> OnPage.text("#top").equals("Edit") && OnPage.read(s -> s.dom().querySelectorAll("i.new").getLength(), -1) == 1, 5000), "手元で開き直すと、保存したとおりに出る");
        pick("#top"); // パネルは、前に選んだページ（もう出ていない）を見続けている
        OnPage.click(OnPage.at("#top"));
        button("tab:console");
        if (rhino) say(until(() -> text("#console_lines").contains("hello"), 3000), "ページが出した字が並ぶ: %s", text("#console_lines"));
        press("#console_code");
        until(() -> read(p -> p.dom().getActiveElement() == p.element("console_code"), false), 2000);
        for (char c : (rhino ? "$('b').textContent * 2" : "#shop b").toCharArray()) OnPage.type(InputConstants.KEY_1, c);
        doing(() -> key(InputConstants.KEY_RETURN));
        say(until(() -> text("#console_lines").contains(rhino ? "240" : "[b]"), 3000), "打った物の答えが出る（%s）: %s", rhino ? "JavaScript" : "セレクター", text("#console_lines"));
        away();
        sleep(300);
        shot("edit-4-console" + (rhino ? "" : "-none"));
        button("tab:elements");
    }
}
