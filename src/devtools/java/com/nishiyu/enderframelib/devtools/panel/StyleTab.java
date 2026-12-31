package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.CssDeclaration;
import com.nishiyu.enderframelib.devtools.page.EditState;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.SavedFile;
import com.nishiyu.enderframelib.devtools.page.StyleEdits;
import com.nishiyu.enderframelib.devtools.page.WrittenRule;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.HTMLInputElement;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 「スタイル」の所で、宣言を書き替える（EF13-1）。どの行がどの規則かと、打っている欄を持つ。書き替えるのは {@link StyleEdits} で、頁ごとに 1 つ。
 * パネルを閉じても、書き替えた頁と、元に戻す分は残る。Minecraft のスレッドだけ。
 */
final class StyleTab {
    /** 値の欄の、要素の ID の始まり（後ろに行の鍵が付く）。 */
    private static final String FIELD = "edit_k_";
    /** 頁のファイルを調べる答えを待つ回数（調べられない頁でも、行を止めたままにしない）。 */
    private static final int MOST_WAITS = 12;

    /**
     * 書き替えられる行。
     *
     * @param at 規則の中の、何番目の宣言か（−1 なら規則そのもの）
     */
    private record Row(WrittenRule rule, int at, @Nullable CssDeclaration declaration) {}

    /** 頁 1 枚の書き替えと、同じ規則が何か所にもあるときに、使う人が選んだ所。 */
    private record Page(StyleEdits edits, List<WrittenRule> chosen) {}

    /** 打っている欄。 */
    private static final class Field {
        final String key, line;
        final Row row;
        final long number;
        String typed = "";
        /** 欄に入ったか（入った後で離れたら、欄を閉じる）。 */
        boolean entered;

        Field(String line, Row row, long number) {
            this.line = line;
            this.key = line + "/" + number;
            this.row = row;
            this.number = number;
        }

        boolean adds() { return row.at < 0; }
    }

    private final OwnPage panel;
    private final PanelWindow window;
    private final Map<SessionContext, Page> pages = new WeakHashMap<>();
    /** 今出している行と、作っている途中の行（鍵は短い番号。長い名前は {@link #keys}）。 */
    private Map<String, Row> rows = Map.of(), fresh = new HashMap<>();
    private List<Map<String, String>> shown = List.of();
    private int waited;
    private final Map<String, String> keys = new HashMap<>();
    private @Nullable SessionContext target;
    private @Nullable ElementHandle element;
    private @Nullable Field field;
    private long fields;
    private String said = "";

    StyleTab(OwnPage panel, PanelWindow window) {
        this.panel = panel;
        this.window = window;
    }

    private Page page() { return pages.computeIfAbsent(target, session -> new Page(new StyleEdits(session), new ArrayList<>())); }

    // ------------------------------------------------------------------ 行（Details が作る間）

    /**
     * 頁 {@code session} の要素 {@code at} の行。
     *
     * @param known 頁のファイルを調べ終えたか。終えるまでと、打っている欄の行が一時だけ無い間（{@code display: none} と打つと、箱が無くなる）は、
     *              前の行のまま: 作り直すと、打っている途中で欄が消える
     */
    List<Map<String, String>> rows(SessionContext session, ElementHandle at, boolean known, Supplier<List<Map<String, String>>> make) {
        boolean other = session != target || !at.equals(element);
        if (other) {
            leave();
            said = "";
            target = session;
            element = at;
        } else if (!known && !shown.isEmpty() && waited++ < MOST_WAITS) {
            return shown;
        }
        waited = 0;
        fresh = new HashMap<>();
        List<Map<String, String>> made = make.get();
        if (field != null && made.stream().noneMatch(row -> field.key.equals(row.get("key")))) return shown;
        rows = fresh;
        shown = made;
        return made;
    }

    /** 書いてある所の候補のうち、書き替える 1 つ（決められなければ null）。 */
    @Nullable WrittenRule which(List<WrittenRule> written) {
        if (written.size() == 1) return written.getFirst();
        for (WrittenRule chosen : page().chosen) for (WrittenRule each : written) if (each.isAt(chosen)) return each;
        return null;
    }

    /** 規則の行の鍵。もう出した規則（{@code !important} の分と分かれて、2 度出る）なら空。 */
    String ruleKey(WrittenRule rule) {
        String key = key(rule, -1);
        return fresh.putIfAbsent(key, new Row(rule, -1, null)) == null ? key : "";
    }

    String declarationKey(WrittenRule rule, int at) {
        String key = key(rule, at);
        fresh.put(key, new Row(rule, at, rule.rule().declarations().get(at)));
        return key;
    }

    private String key(WrittenRule rule, int at) { return keys.computeIfAbsent(rule.sheet() + " " + rule.index() + " " + at, name -> "e" + keys.size()); }

    /** 行 {@code key} に欄を出すなら、その欄の行の鍵（でなければ null）。 */
    @Nullable String fieldAt(String key) { return field != null && field.line.equals(key) ? field.key : null; }

    /** 欄に初めに入っている字。 */
    String fieldText() { return field == null || field.adds() ? "" : field.row.declaration.value(); }

    // ------------------------------------------------------------------ 値

    /** @param shown 「スタイル」を出しているか */
    void show(BiConsumer<String, Object> put, boolean shown) {
        Page page = target == null ? null : pages.get(target);
        EditState state = page == null ? EditState.NONE : page.edits.state();
        if (shown && state.any()) page.edits.settle();
        put.accept("edits", shown && state.any());
        put.accept("edits_no_undo", !state.undo());
        put.accept("edits_no_redo", !state.redo());
        put.accept("edits_no_save", state.unsaved().isEmpty());
        put.accept("edits_text", state.unsaved().isEmpty() ? text("enderframelib_devtools.panel.edit.nothing") : text("enderframelib_devtools.panel.edit.unsaved", String.join(", ", state.unsaved())));
        String told = !said.isEmpty() ? said : state.lost() > 0 ? text("enderframelib_devtools.panel.edit.lost", state.lost()) : "";
        put.accept("edits_said", shown ? told : "");
    }

    private static String text(String key, Object... with) { return Component.translatable(key, with).getString(); }

    // ------------------------------------------------------------------ 押された・打った

    /** 1 フレームごと: 出たばかりの欄に入り、離れた欄を閉じる。 */
    void frame() {
        SessionContext shown = panel.session();
        Field now = field;
        if (now == null || shown == null) return;
        boolean entered = now.entered;
        shown.onLogic(() -> {
            if (!(shown.element(FIELD + now.key) instanceof HTMLInputElement in)) return; // まだ出ていない
            boolean inside = shown.dom().getActiveElement() == in;
            if (!inside && !entered) {
                in.focus();
                in.select();
            }
            ClientLogicThreads.toGame(() -> {
                if (field != now) return;
                if (inside) now.entered = true;
                else if (entered) leave();
            });
        });
    }

    /** 欄を閉じる。足す欄に打ってあれば、足す。 */
    void leave() {
        Field was = field;
        field = null;
        if (was != null && was.adds() && !was.typed.isBlank()) tell(page().edits.add(was.row.rule, was.typed, element));
    }

    /** @param action 押したボタン（{@code edit}・{@code add}・{@code remove}・{@code where}・{@code edits}） */
    void press(String action, String key) {
        said = "";
        Row row = rows.get(key);
        switch (action) {
            case "edits" -> button(key);
            case "edit", "add" -> {
                leave();
                if (row != null && action.equals("add") == row.at < 0) field = new Field(key, row, ++fields);
            }
            case "remove" -> {
                leave();
                if (row != null && row.at >= 0) tell(page().edits.remove(row.rule, row.at, row.declaration.name(), element));
            }
            case "where" -> { if (row != null) page().chosen.addFirst(row.rule); }
            default -> { }
        }
    }

    private void button(String name) {
        if (target == null) return;
        leave();
        StyleEdits edits = page().edits;
        switch (name) {
            case "undo" -> tell(edits.undo());
            case "redo" -> tell(edits.redo());
            case "save" -> edits.save(window.sources(new OpenPage(target))).whenComplete((files, e) -> ClientLogicThreads.toGame(() -> {
                if (files != null) said = files.stream().map(StyleTab::told).collect(Collectors.joining(" "));
                else failed(e);
            }));
            default -> { }
        }
    }

    private static String told(SavedFile file) { return text(file.said(), file.at()); }

    private void tell(CompletableFuture<@Nullable String> answer) {
        answer.whenComplete((refused, e) -> ClientLogicThreads.toGame(() -> {
            if (e != null) failed(e);
            else said = refused == null ? "" : text(refused);
        }));
    }

    private static void failed(Throwable e) { if (!(e instanceof CancellationException)) DevTools.LOGGER.warn("could not change the style of a page", e); }

    /** 欄 {@code id} に打った。値の欄なら、すぐ頁に出す。 */
    void typed(String id, String text) {
        if (field == null || !id.equals(FIELD + field.key)) return;
        field.typed = text;
        if (!field.adds()) tell(page().edits.value(field.row.rule, field.row.at, field.row.declaration.name(), text, element, field.number));
    }

    /** 欄を出している間のキー（出たばかりで、まだ入っていなくても）。使ったら true。 */
    boolean key(int code, int modifiers) {
        if (field == null) return false;
        switch (code) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                Field was = field;
                boolean more = was.adds() && !was.typed.isBlank();
                leave();
                if (more) field = new Field(was.line, was.row, ++fields); // 続けて足せる
            }
            case GLFW.GLFW_KEY_ESCAPE -> {
                if (!field.adds()) tell(page().edits.cancel(field.number));
                field = null;
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> step(code == GLFW.GLFW_KEY_UP, modifiers);
            default -> { return false; }
        }
        return true;
    }

    /** 数を 1 つ（Shift で 10、Ctrl で 100、Alt で 0.1）動かす。 */
    private void step(boolean up, int modifiers) {
        BigDecimal by = new BigDecimal((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? "10" : (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 ? "100" : (modifiers & GLFW.GLFW_MOD_ALT) != 0 ? "0.1" : "1");
        SessionContext shown = panel.session();
        String id = FIELD + field.key;
        shown.onLogic(() -> {
            if (!(shown.element(id) instanceof HTMLInputElement in)) return;
            NumberStep next = NumberStep.of(in.getValue(), in.getSelectionStart() == null ? 0 : in.getSelectionStart(), up ? by : by.negate());
            if (next == null) return;
            in.setValue(next.text());
            in.setSelectionRange(next.from(), next.to());
            ClientLogicThreads.toGame(() -> typed(id, next.text()));
        });
    }
}
