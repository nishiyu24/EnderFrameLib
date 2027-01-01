package com.nishiyu.enderframelib.devtools.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.Contrast;
import com.nishiyu.enderframelib.devtools.DevToolsConfig;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import io.github.bulixengine.web.Element;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** F12 のパネルのテーマ（EF15-3）。設定の画面で選ぶ。絵は {@code build/panel} に残す。 */
class PanelThemeTest extends PanelFixture {
    @AfterEach
    void own() {
        DevToolsConfig.CURRENT.panelTheme = DevToolsConfig.OWN;
        SessionTesting.scripts(null);
    }

    @Test
    @DisplayName("設定の一覧は、初めの見た目と、組み込みのテーマの全て。設定の文は、2 つの言語に過不足なくある")
    void listsEveryTheme() throws Exception {
        List<String> options = List.of(DevToolsConfig.class.getField("panelTheme").getAnnotation(ConfigEntry.class).options());
        List<String> wanted = new ArrayList<>(List.of(DevToolsConfig.OWN));
        wanted.addAll(McResources.THEMES);
        assertEquals(wanted, options);
        assertEquals(DevToolsConfig.OWN, new DevToolsConfig().panelTheme, "選ぶまでは、今までの見た目");
        for (String code : List.of("en_us", "ja_jp")) {
            String prefix = "enderframelib_devtools.configuration.";
            assertEquals(Set.of("title", "category.panel", "panelTheme", "panelTheme.tooltip", "panelTheme." + DevToolsConfig.OWN),
                    LanguageFiles.readDevTools(code).keySet().stream().filter(key -> key.startsWith(prefix)).map(key -> key.substring(prefix.length())).collect(Collectors.toSet()), code);
        }
    }

    @Test
    @DisplayName("設定を替えると、開いているパネルの見た目がすぐ替わる。出していた所は動かない。知らない名前なら、初めの見た目")
    void changesWhileItIsShown() throws IOException {
        showStyles();
        press(button("detail:box"));
        String own = ground();
        assertEquals("rgb(20, 24, 29)", own);
        List<String> seen = new ArrayList<>(List.of(own));
        for (String theme : List.of("paper", "oak", "terminal")) {
            DevToolsConfig.CURRENT.panelTheme = theme;
            frames();
            assertTrue(!seen.contains(ground()), theme + " " + ground());
            seen.add(ground());
            assertTrue(displayed(".box"), theme);
        }
        DevToolsConfig.CURRENT.panelTheme = "no such theme";
        frames();
        assertEquals(own, ground());
    }

    private static String ground() { return SessionTesting.read(shown(), () -> new Contrast(shown()).style(shown().dom().getBody()).getPropertyValue("background-color")); }

    @Test
    @DisplayName("どのテーマでも、パネルの全ての所の文字が読める濃さで、行がはみ出さない。エンジンの読めない CSS も無い")
    void everyThemeCanBeRead() throws IOException {
        List<String> wrong = new ArrayList<>();
        List<String> themes = new ArrayList<>(McResources.THEMES);
        themes.add(DevToolsConfig.OWN);
        Runnable back = LanguageFiles.useDevTools("en_us");
        try {
            for (String theme : themes) {
                DevToolsConfig.CURRENT.panelTheme = theme;
                stop();
                found.clear();
                start();
                walk(theme, wrong);
                new OpenPage(shown()).check().join().with(List.of()).forEach(each -> wrong.add(theme + ": " + each));
                panel.toggle();
            }
        } finally {
            back.run();
        }
        assertEquals("", String.join("\n", wrong));
    }

    /** パネルの全ての所を出して回る。 */
    private void walk(String theme, List<String> wrong) throws IOException {
        SessionTesting.scripts(game.resolve("kept"));
        page = open(PAGE, "");
        found.add(new PageProblem(ProblemKind.CSS, "colour: red", "DECLARATION", "pages:shop.css", 3, 2));
        found.add(new PageProblem(ProblemKind.IMAGE, "gem.png", "", null, 0, 1));
        showStyles();
        Files.writeString(game.resolve("enderframelib/pages/shop.html"), "<link rel=stylesheet href=shop.css><style>body{margin:0}</style><button id=buy class=b style='width: 80px'>Buy</button>\n"
                + "<script>console.log('one', 5); console.log('one', 5); console.warn('two'); none.x = 1;</script>");
        page.post(() -> page.loadLocalHtml(McResourceText.find("pages:shop.html"), () -> McResourceText.find("pages:shop.html").text(), 400, 300));
        SessionTesting.step(page);
        chooseTheButton();
        look(theme, "style", wrong);
        press(line("opacity", ".v"));
        type(INPUT, "5");
        look(theme, "editing", wrong);
        press(button("detail:attributes"));
        look(theme, "attributes", wrong);
        press(button("act:edit"));
        look(theme, "html", wrong);
        press(button("act:cancel"));
        press(button("detail:box"));
        look(theme, "box", wrong);
        press(button("detail:layers"));
        look(theme, "layers", wrong);
        press(button("tab:problems"));
        look(theme, "problems", wrong);
        press(button("tab:console"));
        press("#console_code");
        for (char c : "$$('button')".toCharArray()) input.typed(String.valueOf(c));
        frame();
        key(GLFW.GLFW_KEY_ENTER);
        frames();
        look(theme, "console", wrong);
        press(button("tab:time"));
        fakeSecond();
        frames();
        look(theme, "time", wrong);
        press(button("time:page"));
        over(button("time:page")); // 入っているボタンに、ポインターが乗っている
        assertTrue(SessionTesting.read(shown(), () -> shown().dom().querySelector(button("time:page")).matches(":hover.on")));
        read(theme, "hovered", wrong);
        look(theme, "pagetime", wrong);
        window.pages = PAGES;
        press(button("tab:pages"));
        press(button("known:client/mymod:shop"));
        press(button("try:fill"));
        look(theme, "pages", wrong);
        press(button("tab:tools"));
        press(button("tool:themes"));
        look(theme, "tools", wrong);
    }

    /** 今の所の文字の濃さ・はみ出しを見て、絵を残す。 */
    private void look(String theme, String place, List<String> wrong) throws IOException {
        window.x = window.y = 1; // カーソルは外へ
        frames();
        new PageHands(shown(), new PageClock.Live(shown()), true).picture(1).write(Path.of("build/panel").resolve(theme + "-" + place + ".png"));
        read(theme, place, wrong);
    }

    private static void read(String theme, String place, List<String> wrong) {
        SessionTesting.read(shown(), () -> {
            Contrast contrast = new Contrast(shown());
            if (!theme.equals(DevToolsConfig.OWN)) { // 今までの見た目は、色を変えない
                for (String each : contrast.low(contrast.texts("body", 15))) wrong.add(theme + " " + place + ": " + each);
            }
            wide(theme + " " + place, contrast, wrong);
            return null;
        });
    }

    /** 中身がはみ出しているボタンと行。 */
    private static void wide(String where, Contrast contrast, List<String> wrong) {
        wide(where, ".mc-btn, .tabs button, .bar, .tabs, .which, .console, .filters, .seek, .edits, .acts, .type, .tools, .step, .pair, .give", contrast, wrong);
    }

    private static void wide(String where, String selector, Contrast contrast, List<String> wrong) {
        for (Element each : contrast.all(selector)) {
            if (each.getClientWidth() > 0 && each.getScrollWidth() > each.getClientWidth() + 1) wrong.add(where + ": はみ出し " + each.getClassName() + " 「" + each.getTextContent().strip().split("\n")[0] + "」");
        }
    }

    @Test
    @DisplayName("端をつかんで一番狭くしても、コンソールのボタンが散らばらない")
    void consoleFitsInTheLeastWidth() throws IOException { everyThemeFits(PanelPlace.LEAST, "console"); }

    /** ポインターの乗っているタブは、薄く塗られ、帯とはっきり違う色の枠が付き、文字も読める。 */
    private static void hovered(String where, Contrast contrast, List<String> wrong) {
        Element tab = shown().dom().querySelector(".tabs button:hover");
        if (tab == null) wrong.add(where + ": タブに乗っていない");
        else if (contrast.apart(tab, tab.getParentElement()) < 1.1 || contrast.framed(tab, tab.getParentElement()) < 3) wrong.add(where + ": 乗せたタブが目立たない。塗り %.2f 倍・枠 %.2f 倍".formatted(contrast.apart(tab, tab.getParentElement()), contrast.framed(tab, tab.getParentElement())));
        else contrast.low(List.of(tab, tab.querySelector("small"))).forEach(each -> wrong.add(where + ": 乗せたタブ " + each));
    }

    /** コンソールの種類のボタンは 1 行か 2 個ずつに、検索の欄とコピー・クリアは 1 行に並ぶ（狭くても、1 つだけ次の行へ落ちない）。 */
    private static void rows(String where, List<String> wrong) {
        for (List<String> row : List.of(List.of("[onclick='console:all']", "[onclick='console:log']", "[onclick='console:warn']", "[onclick='console:error']"), List.of("#console_find", "[onclick='console:copy']", "[onclick='console:clear']"))) {
            var lines = row.stream().collect(Collectors.groupingBy(each -> Math.round(shown().dom().querySelector(each).getBoundingClientRect().getY()), Collectors.counting())).values();
            if (lines.contains(1L) || Set.copyOf(lines).size() > 1) wrong.add(where + ": コンソールの行が分かれる " + row);
        }
    }

    @Test
    @DisplayName("一番狭い幅でも、どのテーマのどのタブも、どちらの言語でも、横にはみ出さず、コンソールのボタンが散らばらない。乗せたタブは、枠ではっきり分かる")
    void everyThemeFits() throws IOException {
        everyThemeFits(PanelPlace.NARROW, "tools", "pages", "time", "console", "problems", "elements");
    }

    private void everyThemeFits(int width, String... tabs) throws IOException {
        window.pages = PAGES;
        List<String> wrong = new ArrayList<>();
        List<String> themes = new ArrayList<>(McResources.THEMES);
        themes.add(DevToolsConfig.OWN);
        showStyles();
        widen(width);
        for (String code : List.of("ja_jp", "en_us")) {
            Runnable back = LanguageFiles.useDevTools(code);
            try {
                panel.toggle();
                ClientTemplateManager.clearCache();
                panel.toggle();
                frames();
                for (String theme : themes) {
                    DevToolsConfig.CURRENT.panelTheme = theme;
                    for (String tab : tabs) {
                        press(button("tab:" + tab));
                        assertTrue(displayed(".tabs " + button("tab:" + tab) + ".on"), theme + " " + tab);
                        SessionTesting.read(shown(), () -> {
                            if (width == PanelPlace.LEAST) wide(code + " " + theme + " " + tab, ".console, .filters, .seek, .console button", new Contrast(shown()), wrong);
                            else wide(code + " " + theme + " " + tab, new Contrast(shown()), wrong);
                            return null;
                        });
                        if (tab.equals("console")) {
                            over(button("tab:elements"));
                            SessionTesting.read(shown(), () -> {
                                hovered(code + " " + theme, new Contrast(shown()), wrong);
                                rows(code + " " + theme, wrong);
                                return null;
                            });
                            new PageHands(shown(), new PageClock.Live(shown()), true).picture(1).write(Path.of("build/panel").resolve(theme + "-narrow-" + code + "-" + wanted + ".png"));
                        }
                    }
                }
            } finally {
                back.run();
            }
        }
        assertEquals("", String.join("\n", wrong));
    }
}
