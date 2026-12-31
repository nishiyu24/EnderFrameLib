package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageChanges;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageOutline;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.resource.PageProblem;
import io.github.bulixengine.host.ElementHandle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * パネルに出すこと（EF13-12）: どの頁の、どの札を見ているか。頁は変わったときだけ、間を空けて読み、読むのは頁の論理の側。出している間だけ
 * {@link #frame} を呼ぶので、閉じたパネルは何もしない。Minecraft のスレッドだけ。
 */
final class PanelContent implements OwnPage.Listener {
    /** パネルの外でしてもらうこと。 */
    interface Around {
        void pick();

        void side();

        void hide();
    }

    /** 頁を読み直す最短の間隔（ミリ秒）。使う人が木を触ったときは、すぐ読む。 */
    static final int EVERY_MS = 300;
    /** 欄に出す頁の名前の長さ（後ろの、どこの頁かと大きさが隠れないように）。 */
    private static final int LONGEST_NAME = 24;
    /** 道具の答えの行の上限。 */
    private static final int MOST_LINES = 300;

    final OwnPage page = new OwnPage(DevPanel.ID);
    private final PanelProblems problems;
    private final PanelTools tools;
    private final PanelWindow window;
    private final Around around;
    /** 最後に頁へ渡した値。 */
    private final Map<String, Object> given = new HashMap<>();
    private String tab = "elements", detail = "style";
    private long listedAt;

    // 見ている頁
    private @Nullable SessionContext target;
    /** 使う人が選んだ頁か（でなければ、一番手前の頁に付いていく）。 */
    private boolean chosenPage;
    private @Nullable PageChanges changes;
    private @Nullable PageOutline outline;
    /** {@link #open} の枝がある頁の版。 */
    private int version = -1;
    /** 開いてある枝（初めて読むまで null）と、使う人が開け閉めした回数。 */
    private @Nullable Set<ElementHandle> open;
    private int folds;
    private boolean asking, stale, now;
    private long readAt;

    // 選んだ要素
    private @Nullable ElementHandle chosen, pointed;
    /** この要素の行が見えるように、次に読むときに開いて送る。 */
    private @Nullable ElementHandle reveal;
    private @Nullable ElementFacts facts;
    private @Nullable SessionFrame factsFrame;
    private boolean askingFacts;
    private long factsAt;

    // 木の行
    private final TreeList tree = new TreeList(new TreeList.Touched() {
        @Override public void pressed(PageOutline.Row row, boolean fold) { ClientLogicThreads.toGame(() -> rowPressed(row, fold)); }

        @Override public void over(@Nullable ElementHandle at) { ClientLogicThreads.toGame(() -> pointed = at); }
    });
    private @Nullable TreeList.Shown shownTree;
    private int shownIn = -1;
    private boolean onTree;
    private final List<Map<String, String>> output = new ArrayList<>();

    PanelContent(PanelProblems problems, PanelTools tools, PanelWindow window, Around around) {
        this.problems = problems;
        this.tools = tools;
        this.window = window;
        this.around = around;
        page.show(DevPanel.ID, "", 0, 0);
        page.keep();
        page.listener(this);
        put("notice", "");
        showOutput();
    }

    /** 画面の無い所で開いた。見る頁が 1 つも無ければ、道具から始める。 */
    void openedAlone() { if (OpenPage.all().isEmpty()) tab = "tools"; }

    @Nullable SessionContext target() { return target; }

    @Nullable PageMarks.Spot chosen() { return target == null || chosen == null ? null : new PageMarks.Spot(target, chosen); }

    @Nullable PageMarks.Spot pointed() { return target == null || pointed == null || pointed.equals(chosen) ? null : new PageMarks.Spot(target, pointed); }

    /** 画面の要素を選んだ。 */
    void choose(PageMarks.Spot spot) {
        if (spot.session() != target) look(spot.session());
        chosenPage = true;
        put("tab", tab = "elements");
        choose(spot.at());
        reveal = spot.at();
        again();
    }

    private void choose(ElementHandle at) {
        if (at.equals(chosen)) return;
        chosen = at;
        facts = null;
        factsFrame = null;
    }

    private void again() {
        stale = true;
        now = true;
        listedAt = 0;
    }

    private void look(@Nullable SessionContext at) {
        if (at == target) return;
        rest();
        target = at;
        chosen = null;
        pointed = null;
        reveal = null;
        facts = null;
        factsFrame = null;
        outline = null;
        open = null;
        again();
    }

    /** 見るのをやめる（パネルを閉じた・隠れた）。見ていた頁に、何も残さない。 */
    void rest() {
        if (changes != null) changes.close();
        changes = null;
        pointed = null;
    }

    // ------------------------------------------------------------------ 1 フレーム

    /**
     * @param time  今の時刻（ミリ秒）
     * @param front 窓の一番手前に描いた頁
     */
    void frame(long time, @Nullable SessionContext front) {
        if (target != null && ClientWebManager.getSession(target.sessionId()) != target) {
            SessionContext again = ClientWebManager.getSession(target.sessionId()); // 同じ名前で開き直した頁なら、見続ける
            boolean kept = chosenPage && again != null;
            look(again);
            chosenPage = kept;
        }
        if (!chosenPage && front != null) look(front);
        List<OpenPage> all = target == null || time - listedAt >= EVERY_MS ? OpenPage.all() : List.of();
        if (target == null && !all.isEmpty()) look(all.getFirst().session());
        OpenPage at = target == null ? null : new OpenPage(target);
        if (at != null && tab.equals("elements")) {
            readTree(time, at);
            readFacts(time, at);
        }
        if (time - listedAt >= EVERY_MS) {
            listedAt = time;
            lists(all.isEmpty() ? OpenPage.all() : all, at);
        }
        showTree();
    }

    /** 上のボタンの様子。 */
    void showState(boolean picking, boolean beside) {
        put("picking", picking);
        put("beside", beside);
    }

    private void readTree(long time, OpenPage at) {
        if (changes == null) changes = new PageChanges(target);
        if (changes.take()) stale = true;
        if (target.documentVersion() != version) { // 頁を初めから読み直した: 前の頁の枝と要素は、もう無い
            version = target.documentVersion();
            open = null;
            stale = true;
        }
        if (!stale || asking || !now && time - readAt < EVERY_MS) return;
        stale = false;
        now = false;
        asking = true;
        readAt = time;
        SessionContext of = target;
        ElementHandle to = reveal;
        reveal = null;
        int foldsThen = folds;
        at.outline(open, to).whenComplete((got, e) -> ClientLogicThreads.toGame(() -> {
            asking = false;
            if (of != target) return;
            if (got == null) {
                if (!(e instanceof CancellationException)) DevTools.LOGGER.warn("could not read the elements of {}", of.sessionId(), e);
                return;
            }
            outline = got;
            if (open == null || folds == foldsThen) open = new HashSet<>(got.open());
            if (to != null) shownTree = null;
            showTree(got.indexOf(to));
        }));
    }

    private void readFacts(long time, OpenPage at) {
        if (chosen == null || askingFacts) return;
        SessionFrame frame = target.frame();
        if (facts != null && (frame == factsFrame || time - factsAt < EVERY_MS)) return;
        askingFacts = true;
        factsAt = time;
        factsFrame = frame;
        ElementHandle of = chosen;
        at.facts(of).whenComplete((got, e) -> ClientLogicThreads.toGame(() -> {
            askingFacts = false;
            if (!of.equals(chosen)) return;
            facts = got == null ? null : got.orElse(null);
            if (facts == null) chosen = null; // もう頁に無い
            showDetails();
        }));
    }

    private void showTree() { showTree(-1); }

    /** 木をパネルの頁へ渡す（変わったときだけ）。 */
    private void showTree(int to) {
        SessionContext panel = page.session();
        if (panel == null || !panel.hasDocument()) return;
        TreeList.Shown next = new TreeList.Shown(outline == null ? PageOutline.EMPTY : outline, chosen, shownTree == null ? text("enderframelib_devtools.panel.more") : shownTree.more());
        int in = panel.documentVersion();
        if (in == shownIn && next.equals(shownTree) && to < 0) return;
        shownIn = in;
        shownTree = next;
        panel.onLogic(() -> tree.show(panel.dom(), next, to));
    }

    // ------------------------------------------------------------------ 値

    private void put(String key, Object value) {
        if (value.equals(given.put(key, value))) return;
        page.set(key, value);
    }

    private void lists(List<OpenPage> all, @Nullable OpenPage at) {
        put("tab", tab);
        for (String each : List.of("elements", "problems", "tools")) put("tab_" + each, each.equals(tab));
        for (String each : List.of("style", "attributes", "box")) put("detail_" + each, each.equals(detail));
        put("pages", all.isEmpty() ? List.of(Map.of("id", "", "name", text("enderframelib_devtools.panel.no_page.name")))
                : all.stream().map(p -> Map.of("id", p.session().sessionId(), "name", label(p))).toList());
        put("page", target == null ? "" : target.sessionId());
        put("no_page", all.isEmpty());
        put("closable", target != null && window.closes(target));
        put("total", outline == null ? "" : String.valueOf(outline.total()));
        List<PageProblem> found = at == null ? List.of() : problems.of(at);
        put("bad", found.isEmpty() ? "" : String.valueOf(found.size()));
        put("no_problems", found.isEmpty());
        if (tab.equals("problems")) put("problems", found.stream().map(PanelContent::problem).toList());
        if (tab.equals("tools")) tools.state().forEach(this::put);
        if (tab.equals("elements")) showDetails();
    }

    private static Map<String, String> problem(PageProblem problem) {
        return Map.of("place", ProblemLines.place(problem), "what", ProblemLines.what(problem).getString(), "times", problem.count() > 1 ? "×" + problem.count() : "");
    }

    private String label(OpenPage page) {
        SessionContext session = page.session();
        String where = window.isScreen(session) ? "enderframelib_devtools.panel.where.screen" : window.isHud(session) ? "enderframelib_devtools.panel.where.hud"
                : page.summary().shown() ? "enderframelib_devtools.panel.where.world" : "enderframelib_devtools.panel.where.hidden";
        int found = problems.known(session);
        String name = page.name();
        if (name.length() > LONGEST_NAME) name = name.substring(0, LONGEST_NAME) + "…";
        return (found == 0 ? "" : "⚠" + found + " ") + name + " · " + text(where) + " · " + session.width() + "×" + session.height();
    }

    private void showDetails() {
        boolean none = chosen == null;
        put("chosen", !none);
        List<Map<String, String>> rows;
        if (none) rows = Details.note("enderframelib_devtools.panel.choose");
        else if (facts == null) rows = Details.note("enderframelib_devtools.panel.reading");
        else if (detail.equals("attributes")) rows = Details.attributes(facts);
        else if (detail.equals("box")) rows = facts.report() == null ? Details.note("enderframelib_devtools.panel.not_shown") : List.of();
        else {
            PageCheck check = problems.check(new OpenPage(target));
            rows = Details.style(facts, check);
        }
        put("details", rows);
        boolean box = detail.equals("box") && facts != null && facts.report() != null;
        put("has_box", box);
        if (box) Details.box(facts.report()).forEach(this::put);
    }

    // ------------------------------------------------------------------ 押された

    @Override
    public void action(OwnPage.Action action) {
        String value = action.value();
        put("notice", "");
        switch (action.name()) {
            case "pick" -> around.pick();
            case "side" -> around.side();
            case "hide" -> around.hide();
            case "reload" -> {
                String said = target == null ? null : window.reload(target);
                if (said != null) put("notice", text(said));
            }
            case "shut" -> { if (target != null) window.close(target); }
            case "page" -> {
                SessionContext session = ClientWebManager.getSession(value);
                if (session == null || session.ofTool()) return;
                given.put("page", value); // 欄が、もうこの値にしてある
                look(session);
                chosenPage = true;
            }
            case "tab" -> { if (Set.of("elements", "problems", "tools").contains(value)) tab = value; }
            case "detail" -> { if (Set.of("style", "attributes", "box").contains(value)) detail = value; }
            case "tool" -> run(value);
            case "copy" -> window.copy(output.stream().map(line -> line.get("text")).collect(Collectors.joining("\n")));
            default -> DevTools.LOGGER.warn("the panel has no action {}", action.name());
        }
        listedAt = 0;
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

    /** パネルを押した（木の行なら、この後 {@link #rowPressed} が来る）。 */
    void pressed() { onTree = false; }

    private void rowPressed(PageOutline.Row row, boolean fold) {
        onTree = true;
        if (row.parent() && (fold || row.at().equals(chosen))) fold(row);
        if (!fold) choose(row.at());
        listedAt = 0;
    }

    private void fold(PageOutline.Row row) {
        if (open == null) return;
        folds++;
        if (!open.remove(row.at())) open.add(row.at());
        stale = true;
        now = true;
    }

    /** 木を押した後の矢印のキー。使ったら true。 */
    boolean key(int code) {
        if (!onTree || !tab.equals("elements") || outline == null) return false;
        int at = outline.indexOf(chosen);
        if (at < 0) return false;
        List<PageOutline.Row> rows = outline.rows();
        PageOutline.Row row = rows.get(at);
        switch (code) {
            case GLFW.GLFW_KEY_UP -> moveTo(at - 1);
            case GLFW.GLFW_KEY_DOWN -> moveTo(at + 1);
            case GLFW.GLFW_KEY_RIGHT -> {
                if (row.parent() && !row.open()) fold(row);
                else if (row.parent()) moveTo(at + 1);
            }
            case GLFW.GLFW_KEY_LEFT -> {
                if (row.open()) {
                    fold(row);
                    return true;
                }
                int up = at - 1;
                while (up >= 0 && rows.get(up).depth() >= row.depth()) up--;
                moveTo(up);
            }
            default -> { return false; }
        }
        return true;
    }

    private void moveTo(int row) {
        if (row < 0 || row >= outline.rows().size()) return;
        choose(outline.rows().get(row).at());
        listedAt = 0;
        showTree(row);
    }

    /** パネルの頁のセッションが閉じた（隠したか、世界を離れた）。値は残る。 */
    @Override
    public void gone() {
        shownTree = null;
        shownIn = -1;
        onTree = false;
    }

    private static String text(String key) { return Component.translatable(key).getString(); }

    /** 見ている頁の変化を待っているか（試験）。 */
    boolean watches() { return changes != null; }
}
