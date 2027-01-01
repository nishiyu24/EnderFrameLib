package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.DevToolsConfig;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageLayers;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.devtools.time.FrameSource;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import com.nishiyu.enderframelib.resource.PageProblem;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;

/**
 * パネルに出すこと（EF13-12・EF13-16）: 何を見て（{@link Look}）、どのタブを出しているか。出している間だけ {@link #frame} を呼ぶので、閉じたパネルは何も
 * しない。Minecraft のスレッドだけ。
 */
final class PanelContent implements OwnPage.Listener {
    /** パネルの外でしてもらうこと。 */
    interface Around {
        void pick();

        void side();

        void hide();
    }

    private static final List<String> TABS = List.of("elements", "problems", "console", "time", "pages", "tools"), DETAILS = List.of("style", "attributes", "box", "layers");
    /** 欄に出すページの名前の長さ（後ろの、どこのページかと大きさが隠れないように）。 */
    private static final int LONGEST_NAME = 24;
    /** ツールの答えの行の上限。 */
    private static final int MOST_LINES = 300;

    final OwnPage page = new OwnPage(DevPanel.ID);
    private final PanelProblems problems;
    private final PanelTools tools;
    private final PanelWindow window;
    private final Around around;
    private final TimeTab time;
    private final PagesTab known;
    private final ConsoleTab console;
    private final DepthView depth;
    private final EditRows edits;
    private final ColorPick colors;
    private final StyleTab styles;
    private final HtmlTab html;
    /** 最後にページへ渡した値。 */
    private final Map<String, Object> given = new HashMap<>();
    private String tab = "elements", detail = "style";
    private long listedAt;

    private final GameLook game;
    private Look look;
    /** 使う人が選んだ物か（でなければ、一番手前のページか、ゲームの画面に付いていく）。 */
    private boolean chosenLook;

    /** 木の行を出す所。 */
    private final class Lines {
        private final TreeList list;
        private @Nullable TreeList.Shown shown;
        private int in = -1;

        Lines(String at, Supplier<Look> look, BiConsumer<Outline.Row<?>, Boolean> pressed) {
            list = new TreeList(at, new TreeList.Touched() {
                @Override
                public void pressed(Outline.Row<?> row, boolean fold) {
                    ClientLogicThreads.toGame(() -> {
                        keys = at;
                        pressed.accept(row, fold);
                        listedAt = 0;
                    });
                }

                @Override public void over(@Nullable Object at) { ClientLogicThreads.toGame(() -> { if (look.get() != null) look.get().over(at); }); }
            });
        }

        /** パネルのページへ渡す（変わったときだけ）。 */
        void show(Branches<?> tree) {
            SessionContext panel = page.session();
            if (panel == null || !panel.hasDocument()) return;
            int to = tree.takeScroll(), now = panel.documentVersion();
            TreeList.Shown next = new TreeList.Shown(tree.outline(), tree.chosen(), shown == null ? text("enderframelib_devtools.panel.more") : shown.more());
            if (now == in && next.equals(shown) && to < 0) return;
            in = now;
            shown = next;
            panel.onLogic(() -> list.show(panel.dom(), next, to));
        }

        void forget() {
            shown = null;
            in = -1;
        }
    }

    private final Lines elements = new Lines("tree", () -> look, (row, fold) -> look.press(row, fold)), times;
    /** 矢印のキーで動く木（{@link TreeList} の名前。無ければ空）。 */
    private String keys = "";
    private final List<Map<String, String>> output = new ArrayList<>();

    PanelContent(PanelProblems problems, PanelTools tools, PanelWindow window, FrameSource clock, Around around) {
        this.problems = problems;
        this.tools = tools;
        this.window = window;
        this.around = around;
        time = new TimeTab(clock, this::graph);
        times = new Lines("times", () -> null, this::pressTime);
        look = game = new GameLook(window);
        put("style", DevToolsConfig.CURRENT.panelStyle());
        page.show(DevPanel.ID, "", 0, 0);
        page.keep();
        page.listener(this);
        put("notice", "");
        showOutput();
        known = new PagesTab(window, page);
        console = new ConsoleTab(page, window, (session, at) -> choose(new PageMarks.OnPage(session, at)));
        depth = new DepthView(new DepthView.Touched() {
            @Override
            public void chosen(ElementHandle at) {
                ClientLogicThreads.toGame(() -> {
                    if (look instanceof PageLook of) of.show(at);
                    listedAt = 0;
                });
            }

            @Override public void over(@Nullable ElementHandle at) { ClientLogicThreads.toGame(() -> look.over(at)); }
        });
        edits = new EditRows(page, window);
        colors = new ColorPick((id, text) -> ClientLogicThreads.toGame(() -> edits.typed(id, text)));
        styles = new StyleTab(edits);
        html = new HtmlTab(edits, page, window, at -> {
            if (look instanceof PageLook of) of.show(at);
            listedAt = 0;
        });
    }

    @SuppressWarnings("unchecked") // この木の行は、全て処理の名前
    private void pressTime(Outline.Row<?> row, boolean fold) { time.tree().press((Outline.Row<String>) row, fold); }

    /** 画面の無い所で開いた。見るページが 1 つも無ければ、ツールから始める。 */
    void openedAlone() { if (OpenPage.all().isEmpty()) tab = "tools"; }

    /** ページが開き始めた（どのスレッドからでも）。 */
    void opens(SessionContext session) { time.page.opens(session); }

    /** 見ているページ（ゲームの画面を見ていれば null）。 */
    @Nullable SessionContext target() { return look instanceof PageLook at ? at.session : null; }

    @Nullable PageMarks.Spot chosen() { return look.chosen(); }

    @Nullable PageMarks.Spot pointed() { return look.pointed(); }

    /** 画面の物を選んだ。 */
    void choose(PageMarks.Spot spot) {
        switch (spot) {
            case PageMarks.OnPage at -> {
                if (at.session() != target()) look(lookAt(at.session()));
                ((PageLook) look).show(at.at());
            }
            case PageMarks.OnScreen at -> {
                look(game);
                game.show(at.part());
            }
        }
        chosenLook = true;
        tab = "elements";
        listedAt = 0;
    }

    private PageLook lookAt(SessionContext session) { return new PageLook(session, problems, styles, html); }

    private void look(Look at) {
        if (at == look) return;
        look.rest();
        look = at;
        elements.forget();
        listedAt = 0;
    }

    /** 見るのをやめる（パネルを閉じた・隠れた）。見ていた物に、何も残さない。 */
    void rest() {
        look.rest();
        html.rest();
        time.leave();
    }

    // ------------------------------------------------------------------ 1 フレーム

    /**
     * @param now   今の時刻（ミリ秒）
     * @param front 窓の一番手前に描いたページ
     */
    void frame(long now, @Nullable SessionContext front) {
        SessionContext target = target();
        if (target != null && ClientWebManager.getSession(target.sessionId()) != target) {
            SessionContext again = ClientWebManager.getSession(target.sessionId()); // 同じ名前で開き直したページなら、見続ける
            chosenLook &= again != null;
            look(again == null ? game : lookAt(again));
        }
        if (!chosenLook) follow(front);
        put("style", DevToolsConfig.CURRENT.panelStyle()); // 設定の画面で替えたら、すぐ替わる
        edits.frame();
        showColors(edits.valueField());
        html.frame();
        if (tab.equals("elements")) {
            look.read(now);
            elements.show(look.tree());
            if (detail.equals("layers") && look instanceof PageLook of) showLayers(of.layers(now), of.tree().chosen());
        }
        if (tab.equals("console")) console.frame();
        if (tab.equals("time")) {
            time.frame(now, target(), this::put);
            times.show(time.tree());
        } else {
            time.leave();
        }
        if (now - listedAt >= Look.EVERY_MS) {
            listedAt = now;
            lists(OpenPage.all());
        }
    }

    private void showColors(@Nullable String field) {
        SessionContext panel = page.session();
        if (panel != null && panel.hasDocument()) panel.onLogic(() -> colors.show(panel.dom(), field));
    }

    private void showLayers(@Nullable PageLayers layers, @Nullable ElementHandle chosen) {
        SessionContext panel = page.session();
        if (panel == null || !panel.hasDocument()) return;
        panel.onLogic(() -> depth.show(panel.dom(), layers, chosen));
        put("depth_text", layers == null ? "" : text(layers.more() ? "enderframelib_devtools.panel.layers.more" : "enderframelib_devtools.panel.layers.text", layers.layers().size(), layers.deepest() + 1));
    }

    /** 使う人が選ぶまでは、一番手前のページ。ページの無い画面なら、ゲームの画面。 */
    private void follow(@Nullable SessionContext front) {
        if (front == null) look(game);
        else if (front != target()) look(lookAt(front));
    }

    /**
     * 上のボタンの様子。
     *
     * @param playing カーソルがゲームにある間の案内（パネルを触れるなら null）
     */
    void showState(boolean picking, boolean beside, @Nullable String playing) {
        put("picking", picking);
        put("beside", beside);
        put("playing", playing != null);
        if (playing != null) put("playing_text", playing);
    }

    private void graph(String bars, String line) {
        SessionContext panel = page.session();
        if (panel == null || !panel.hasDocument()) return;
        panel.onLogic(() -> {
            for (Map.Entry<String, String> each : Map.of("graph_bars", bars, "graph_line", line).entrySet()) {
                Element path = panel.element(each.getKey());
                if (path != null) path.setAttribute("d", each.getValue());
            }
        });
    }

    // ------------------------------------------------------------------ 値

    private void put(String key, Object value) {
        if (value.equals(given.put(key, value))) return;
        page.set(key, value);
    }

    private void lists(List<OpenPage> all) {
        SessionContext target = target();
        boolean ofPage = target != null;
        for (String each : TABS) put("tab_" + each, each.equals(tab));
        for (String each : DETAILS) put("detail_" + each, ofPage ? each.equals(detail) : each.equals("attributes"));
        put("of_page", ofPage);
        List<Map<String, String>> looks = new ArrayList<>(List.of(Map.of("id", GameLook.ID, "name", gameLabel())));
        for (OpenPage each : all) looks.add(Map.of("id", each.session().sessionId(), "name", label(each)));
        put("pages", looks);
        put("page", look.id());
        put("closable", ofPage ? window.closes(target) : window.gameScreen() != null);
        put("shut", text(ofPage ? "enderframelib_devtools.panel.shut" : "enderframelib_devtools.panel.shut.screen"));
        put("total", look.tree().outline().total() == 0 ? "" : String.valueOf(look.tree().outline().total()));
        List<PageProblem> found = ofPage ? problems.of(new OpenPage(target)) : all.stream().flatMap(each -> problems.of(each).stream()).toList();
        put("bad", found.isEmpty() ? "" : String.valueOf(found.size()));
        put("no_problems", found.isEmpty());
        if (tab.equals("problems")) put("problems", found.stream().map(PanelContent::problem).toList());
        if (tab.equals("pages")) known.show(this::put);
        if (tab.equals("console")) console.show(this::put, target, look instanceof PageLook of ? of.tree().chosen() : null);
        if (tab.equals("tools")) tools.state().forEach(this::put);
        if (tab.equals("elements")) showDetails();
    }

    private static Map<String, String> problem(PageProblem problem) {
        return Map.of("place", ProblemLines.place(problem), "what", ProblemLines.what(problem).getString(), "times", problem.count() > 1 ? "×" + problem.count() : "");
    }

    private String gameLabel() {
        Screen screen = window.gameScreen();
        return text("enderframelib_devtools.panel.game") + (screen == null ? "" : " · " + shorter(screen.getClass().getSimpleName()));
    }

    private static String shorter(String name) { return name.length() > LONGEST_NAME ? name.substring(0, LONGEST_NAME) + "…" : name; }

    private String label(OpenPage page) {
        SessionContext session = page.session();
        String where = window.isScreen(session) ? "enderframelib_devtools.panel.where.screen" : window.isHud(session) ? "enderframelib_devtools.panel.where.hud"
                : page.summary().shown() ? "enderframelib_devtools.panel.where.world" : "enderframelib_devtools.panel.where.hidden";
        int found = problems.known(session);
        return (found == 0 ? "" : "⚠" + found + " ") + shorter(page.name()) + " · " + text(where) + " · " + session.width() + "×" + session.height();
    }

    private void showDetails() {
        put("details", look.details(detail));
        boolean layers = detail.equals("layers") && look instanceof PageLook;
        put("depth_on", layers);
        put("depth_off", !layers);
        PageLook of = look instanceof PageLook at ? at : null;
        edits.show(this::put, of != null && (detail.equals("style") || detail.equals("attributes")));
        html.show(this::put, target(), of == null ? null : of.tree().chosen(), of == null ? "" : of.chosenName(), detail.equals("attributes"));
        Map<String, String> box = detail.equals("box") ? look.box() : null;
        put("has_box", box != null);
        if (box != null) box.forEach(this::put);
    }

    // ------------------------------------------------------------------ 押された

    @Override
    public void action(OwnPage.Action action) {
        String value = action.value();
        SessionContext target = target();
        put("notice", "");
        switch (action.name()) {
            case "pick" -> around.pick();
            case "side" -> around.side();
            case "hide" -> around.hide();
            case "reload" -> reload(target);
            case "shut" -> {
                if (target == null) window.closeScreen();
                else window.close(target);
            }
            case "page" -> {
                SessionContext session = ClientWebManager.getSession(value);
                if (value.equals(GameLook.ID)) look(game);
                else if (session == null || session.ofTool()) return;
                else if (session != target) look(lookAt(session));
                given.put("page", value); // 欄が、もうこの値にしてある
                chosenLook = true;
            }
            case "tab" -> {
                if (TABS.contains(value)) tab = value;
                edits.leave();
                if (tab.equals("pages")) known.enter();
            }
            case "console" -> console.press(value);
            case "console_element" -> console.pressElement(value);
            case "known" -> known.choose(value);
            case "give" -> known.give(action.element(), value);
            case "find" -> { } // 欄の字は、値として届いている
            case "sized" -> known.sized();
            case "try" -> known.press(value);
            case "detail" -> {
                if (DETAILS.contains(value)) detail = value;
                edits.leave();
            }
            case "depth" -> { if (page.session() != null) page.session().onLogic(depth::reset); }
            case "edit", "add", "remove", "edits" -> edits.press(action.name(), value);
            case "where" -> styles.choose(value);
            case "act" -> html.press(value);
            case "html" -> html.typed(value);
            case "" -> { } // 書き替えられない行
            case "typed" -> edits.typed(action.element(), value);
            case "time" -> {
                if (value.equals("reload")) {
                    time.page.follow();
                    reload(target);
                } else {
                    time.press(value);
                }
            }
            case "tool" -> run(value);
            case "copy" -> window.copy(output.stream().map(line -> line.get("text")).collect(Collectors.joining("\n")));
            default -> DevTools.LOGGER.warn("the panel has no action {}", action.name());
        }
        listedAt = 0;
    }

    private void reload(@Nullable SessionContext target) {
        String said = target == null ? null : window.reload(target);
        if (target == null) window.rebuild();
        if (said != null) put("notice", text(said));
    }

    private void run(String tool) {
        output.clear();
        tools.run(tool, line -> {
            if (output.size() == MOST_LINES) output.removeFirst();
            output.add(Map.of("text", line.getString(), "look", TextColor.fromLegacyFormat(ChatFormatting.RED).equals(line.getStyle().getColor()) ? "bad" : "good"));
            showOutput();
        });
        showOutput();
        listedAt = 0;
    }

    private void showOutput() {
        put("output", List.copyOf(output));
        put("has_output", !output.isEmpty());
    }

    /** 欄に打つのをやめる。 */
    void leaveField() {
        SessionContext panel = page.session();
        if (panel == null) return;
        panel.onLogic(() -> {
            Element active = panel.dom().getActiveElement();
            if (active != null) active.blur();
        });
    }

    /** パネルを押した（木の行なら、この後に行を押した知らせが来る）。 */
    void pressed() { keys = ""; }

    /** 書き替えの欄に打つ間のキーと、木を押した後の矢印のキー。使ったら true。 */
    boolean key(int code, int modifiers) {
        if (edits.key(code, modifiers) || html.key(code, modifiers) || tab.equals("elements") && !html.writes() && edits.turn(code, modifiers)) {
            listedAt = 0;
            return true;
        }
        if (tab.equals("console") && console.key(code, modifiers, page.session().inputState().editing())) {
            listedAt = 0;
            return true;
        }
        Branches<?> tree = keys.equals("tree") && tab.equals("elements") ? look.tree() : keys.equals("times") && tab.equals("time") ? time.tree() : null;
        if (tree == null || !tree.key(code)) return false;
        listedAt = 0;
        return true;
    }

    /** パネルのページのセッションが閉じた（隠したか、ワールドを離れた）。値は残る。 */
    @Override
    public void gone() {
        elements.forget();
        times.forget();
        known.fields();
        edits.leave();
        keys = "";
    }

    private static String text(String key, Object... with) { return Component.translatable(key, with).getString(); }

    DepthView depth() { return depth; }

    /** 見ているページの変化を待っているか（試験）。 */
    boolean watches() { return look instanceof PageLook at && at.watches(); }
}
