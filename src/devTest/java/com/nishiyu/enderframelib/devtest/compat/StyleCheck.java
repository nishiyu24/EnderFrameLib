package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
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
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * パネルで CSS を直し、ファイルへ保存する（{@code style}。EF13-1）: 置いたページを、手元とサーバーのそれぞれで開き、本物のマウスとキーで、値を替える・足す・
 * 外す・元に戻す・保存する。ファイルの変わった行を数える。
 */
final class StyleCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PAGE = "pages:devtest_style";
    static final String INPUT = ".details input:not([hidden])";
    static final Path FOLDER = MC.gameDirectory.toPath().resolve("enderframelib/pages");
    private static final Path HTML = FOLDER.resolve("devtest_style.html"), CSS = FOLDER.resolve("devtest_style.css");
    private static final String TEXT = "/* shop */\r\n.buy {\r\n  color: white;\r\n  background: #aa2222; /* loud */\r\n  padding: 6px 12px;\r\n}\r\n";

    /** 手元のファイルを出す画面。 */
    private static final class StyledScreen extends AbstractEnderScreen {
        StyledScreen(String page) { super(Component.literal("style"), ResourceLocation.parse(page)); }
    }

    private StyleCheck() {}

    /** 手元のファイルのページ {@code page} を、画面に出す。 */
    static void open(String page) { doing(() -> MC.setScreen(new StyledScreen(page))); }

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
        Files.createDirectories(FOLDER);
        Files.writeString(CSS, TEXT);
        Files.writeString(HTML, """
                <title>Style</title><link rel="stylesheet" href="devtest_style.css"><style>body{margin:0;background:#26313d;color:white;font:15px sans-serif;padding:10px}</style>
                <h1 id=top>Style</h1><button id=buy class=buy>Buy</button> <input id=name value=Alex>""");
        try {
            open(PAGE);
            page("手元で開いたページ");
            closeScreen();
            Files.writeString(CSS, TEXT);
            PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.datapack(PAGE)));
            page("サーバーが開いたページ");
            closeScreen();
        } finally {
            Files.deleteIfExists(HTML);
            Files.deleteIfExists(CSS);
        }
    }

    static void closeScreen() {
        doing(() -> { if (MC.screen != null) MC.screen.onClose(); });
        sleep(300);
    }

    private static String style(String name) { return OnPage.read(s -> s.dom().getDefaultView().getComputedStyle(s.element("buy")).getPropertyValue(name), ""); }

    /** 細部の、{@code name} の行の中の {@code part} のセレクター。 */
    static String line(String name, String part) {
        return part + "[onclick='" + read(p -> {
            for (var each : p.dom().querySelectorAll(".details p.own")) {
                if (each instanceof Element row && row.querySelector(".n").getTextContent().equals(name + ": ") && row.querySelector(part) != null) return row.querySelector(part).getAttribute("onclick");
            }
            return "";
        }, "") + "']";
    }

    static void type(String text) {
        until(() -> has(INPUT) && read(p -> p.dom().getActiveElement() == p.dom().querySelector(INPUT), false), 3000);
        for (char c : text.toCharArray()) {
            if (c == ':' || c == '=') OnPage.type(InputConstants.KEY_1, c);
            else OnPage.type(String.valueOf(c));
        }
    }

    static void enter() {
        doing(() -> CompatCheck.key(InputConstants.KEY_RETURN));
        until(() -> !has(INPUT), 2000);
    }

    private static String file() {
        try {
            return Files.readString(CSS);
        } catch (IOException e) {
            return e.toString();
        }
    }

    /** {@link #TEXT} と違う行の番号（行の数が違えば −1 も）。 */
    private static List<Integer> changed() {
        String[] was = TEXT.split("\n", -1), now = file().split("\n", -1);
        return IntStream.concat(was.length == now.length ? IntStream.empty() : IntStream.of(-1), IntStream.range(0, Math.min(was.length, now.length)).filter(i -> !was[i].equals(now[i])).map(i -> i + 1)).boxed().toList();
    }

    private static void page(String how) {
        say(until(() -> OnPage.text("#top").equals("Style"), 8000), "%s が出る", how);
        button("tab:elements");
        button("pick");
        OnPage.click(OnPage.at("#buy"));
        say(until(() -> has(line("background", ".v")), 5000), "%s: ボタンを選ぶと、書いてある CSS が並ぶ: %s", how, text(".details"));
        OnPage.click(OnPage.at("#name"));
        OnPage.type("x");
        String typed = value();
        press(line("background", ".v"));
        type("blue");
        say(until(() -> style("background-color").equals("rgb(0, 0, 255)"), 3000) && file().equals(TEXT), "%s: 打つとすぐページに出て、ファイルはまだ変わらない: %s", how, style("background-color"));
        away();
        shot("style-" + (how.startsWith("手元") ? "1-own" : "2-served"));
        enter();
        button("edits:save");
        say(until(() -> changed().equals(List.of(4)), 3000) && file().contains("  background: blue; /* loud */\r\n"), "%s: 保存すると、変わるのは直した 1 行だけ: %s 行目", how, changed());
        say(until(() -> text("#edits_said").contains("devtest_style.css"), 2000), "%s: 保存したと言う: %s", how, text("#edits_said"));
        away();
        shot("style-" + (how.startsWith("手元") ? "3-own-saved" : "4-served-saved"));
        sleep(1500); // 見張りの回と、サーバーの送り直しを待つ
        say(style("background-color").equals("rgb(0, 0, 255)") && value().equals(typed) && typed.contains("x"), "%s: 保存した後も、ページの欄に打った字は残る: %s", how, value());

        press(line("padding", "[onclick^=remove]"));
        say(until(() -> !style("padding-left").equals("12px"), 3000), "%s: 外すとすぐページに出る: %s", how, style("padding-left"));
        String add = read(p -> {
            for (var each : p.dom().querySelectorAll(".details p.head")) if (each instanceof Element row && row.querySelector(".n").getTextContent().equals(".buy")) return row.querySelector("[onclick^=add]").getAttribute("onclick");
            return "";
        }, "");
        press("[onclick='" + add + "']");
        type("top:4px");
        doing(() -> CompatCheck.key(InputConstants.KEY_RETURN));
        doing(() -> CompatCheck.key(InputConstants.KEY_ESCAPE));
        say(until(() -> has(line("top", ".v")), 3000) && on(() -> MC.screen instanceof EnderScreen), "%s: 足せる。Esc は欄を閉じるだけ: %s", how, text(".details"));
        press(line("top", ".v"));
        until(() -> read(p -> p.dom().querySelector(INPUT) instanceof HTMLInputElement in && p.dom().getActiveElement() == in, false), 3000);
        doing(() -> CompatCheck.key(InputConstants.KEY_UP));
        say(until(() -> style("top").equals("5px"), 3000), "%s: 上のキーで 1 増える: %s", how, style("top"));
        enter();
        for (int i = 0; i < 3; i++) button("edits:undo");
        say(until(() -> style("padding-left").equals("12px") && !has(line("top", ".v")), 3000), "%s: 元に戻せる: %s", how, style("padding-left"));
        button("edits:redo");
        button("edits:undo");
        button("edits:undo");
        button("edits:save");
        say(until(() -> file().equals(TEXT), 3000), "%s: 保存した後の分も元に戻して保存すると、ファイルは初めと 1 字も違わない: %s", how, changed());
        sleep(800);
    }

    private static String value() { return OnPage.read(s -> ((HTMLInputElement) s.element("name")).getValue(), ""); }
}
