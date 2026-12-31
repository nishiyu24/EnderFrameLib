package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.EditState;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageEdits;
import com.nishiyu.enderframelib.devtools.page.SavedFile;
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
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 選んだ要素の行を、その場で書き替える（EF13-1・EF13-9）。どの行を書き替えられるかと、打っている欄を持つ。書き替えるのは {@link PageEdits} で、ページごとに
 * 1 つ。パネルを閉じても、書き替えたページと、元に戻す分は残る。Minecraft のスレッドだけ。
 */
final class EditRows {
    /** 値の欄の、要素の ID の始まり（後ろに行の鍵が付く）。 */
    private static final String FIELD = "edit_k_";
    /** ページのファイルを調べる答えを待つ回数（調べられないページでも、行を止めたままにしない）。 */
    private static final int MOST_WAITS = 12;

    /**
     * 書き替えられる行。
     *
     * @param text   欄に初めに入っている字
     * @param how    打った字の使い方
     * @param set    打った字と、欄の番号（打つたびに使うときだけ。でなければ 0）で書き替える。答えは、できなかった訳
     * @param remove 外す（外せない行なら null）
     */
    record Row(String text, How how, BiFunction<String, Long, CompletableFuture<@Nullable String>> set, @Nullable Supplier<CompletableFuture<@Nullable String>> remove) {}

    enum How {
        /** CSS の値: 打つたびにページに出す。色も選べる。 */
        VALUE,
        /** 打つたびにページに出す。 */
        LIVE,
        /** 決めたとき（Enter か、欄を離れたとき）に 1 度。 */
        ONCE,
        /** 決めたときに足し、Enter なら続けて足せる。 */
        ADDS;

        boolean isLive() { return this == VALUE || this == LIVE; }
    }

    /** ページ 1 枚の書き替えと、同じ規則が何か所にもあるときに、使う人が選んだ所。 */
    record Page(PageEdits edits, List<WrittenRule> chosen) {}

    /** 打っている欄。 */
    private static final class Field {
        final String key, line;
        final Row row;
        final long number;
        /** 打った字（まだ打っていなければ null）。 */
        @Nullable String typed;
        /** 欄に入ったか（入った後で離れたら、欄を閉じる）。 */
        boolean entered;

        Field(String line, Row row, long number) {
            this.line = line;
            this.key = line + "/" + number;
            this.row = row;
            this.number = number;
        }

        /** 決めたときに使う字があるか。 */
        boolean holds() { return !row.how.isLive() && typed != null && (row.how == How.ADDS ? !typed.isBlank() : !typed.equals(row.text)); }
    }

    private final OwnPage panel;
    private final PanelWindow window;
    private final Map<SessionContext, Page> pages = new WeakHashMap<>();
    /** 今出している行と、作っている途中の行（鍵は短い番号。長い名前は {@link #keys}）。 */
    private Map<String, Row> rows = Map.of(), fresh = new HashMap<>();
    private List<Map<String, String>> shown = List.of();
    private String part = "";
    private int waited, missing;
    private final Map<String, String> keys = new HashMap<>();
    private @Nullable SessionContext target;
    private @Nullable ElementHandle element;
    private @Nullable Field field;
    private long fields;
    private String said = "";
    /** 書き替えられるタブを出しているか。 */
    private boolean on;

    EditRows(OwnPage panel, PanelWindow window) {
        this.panel = panel;
        this.window = window;
    }

    Page page() { return pages.computeIfAbsent(target, session -> new Page(new PageEdits(session), new ArrayList<>())); }

    PageEdits edits() { return page().edits; }

    /** 行を出している要素。 */
    ElementHandle element() { return element; }

    // ------------------------------------------------------------------ 行（Details が作る間）

    /**
     * ページ {@code session} の要素 {@code at} の、{@code of} のタブの行。
     *
     * @param known ページのファイルを調べ終えたか。終えるまでと、打っている欄の行が一時だけ無い間（{@code display: none} と打つと、箱が無くなる）は、
     *              前の行のまま: 作り直すと、打っている途中で欄が消える
     */
    List<Map<String, String>> rows(SessionContext session, ElementHandle at, String of, boolean known, Supplier<List<Map<String, String>>> make) {
        if (session != target || !at.equals(element) || !of.equals(part)) {
            leave();
            if (session != target || !at.equals(element)) said = "";
            target = session;
            element = at;
            part = of;
        } else if (!known && !shown.isEmpty() && waited++ < MOST_WAITS) {
            return shown;
        }
        waited = 0;
        fresh = new HashMap<>();
        List<Map<String, String>> made = make.get();
        boolean lost = field != null && made.stream().noneMatch(row -> field.key.equals(row.get("key")));
        missing = lost ? missing + 1 : 0;
        if (lost && missing < MOST_WAITS) return shown;
        if (lost) field = null;
        rows = fresh;
        shown = made;
        return made;
    }

    /** 行 {@code name} の鍵。もう出した行なら空。 */
    String key(String name, Row row) {
        String key = keys.computeIfAbsent(name, each -> "e" + keys.size());
        return fresh.putIfAbsent(key, row) == null ? key : "";
    }

    /** 行 {@code key} に欄を出すなら、その欄の行の鍵（でなければ null）。 */
    @Nullable String fieldAt(String key) { return field != null && field.line.equals(key) ? field.key : null; }

    /** 打っている CSS の値の欄の、要素の ID（無ければ null）。 */
    @Nullable String valueField() { return field != null && field.row.how == How.VALUE ? FIELD + field.key : null; }

    /** 欄に初めに入っている字。 */
    String fieldText() { return field == null ? "" : field.row.text; }

    // ------------------------------------------------------------------ 値

    /** @param on 書き替えられるタブを出しているか */
    void show(BiConsumer<String, Object> put, boolean on) {
        this.on = on;
        Page page = target == null ? null : pages.get(target);
        EditState state = page == null ? EditState.NONE : page.edits.state();
        if (on && state.any()) page.edits.settle();
        put.accept("edits", on && state.any());
        put.accept("edits_no_undo", !state.undo());
        put.accept("edits_no_redo", !state.redo());
        put.accept("edits_no_save", state.unsaved().isEmpty());
        put.accept("edits_text", state.unsaved().isEmpty() ? text("enderframelib_devtools.panel.edit.nothing") : text("enderframelib_devtools.panel.edit.unsaved", String.join(", ", state.unsaved())));
        String told = !said.isEmpty() ? said : state.lost() > 0 ? text("enderframelib_devtools.panel.edit.lost", state.lost()) : "";
        put.accept("edits_said", on ? told : "");
    }

    private static String text(String key, Object... with) { return Component.translatable(key, with).getString(); }

    /** 書き替えの答えを待ち、できなければ訳を見せる。 */
    void tell(CompletableFuture<@Nullable String> answer) {
        answer.whenComplete((refused, e) -> ClientLogicThreads.toGame(() -> {
            if (e != null) failed(e);
            else said = refused == null ? "" : text(refused);
        }));
    }

    private static void failed(Throwable e) { if (!(e instanceof CancellationException)) DevTools.LOGGER.warn("could not change a page", e); }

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

    /** 欄を閉じる。決めたときに使う字が打ってあれば、使う。 */
    void leave() {
        Field was = field;
        field = null;
        if (was != null && was.holds()) tell(was.row.set.apply(was.typed, 0L));
    }

    /** @param action 押したボタン（{@code edit}・{@code add}・{@code remove}・{@code edits}） */
    void press(String action, String key) {
        said = "";
        if (target == null) return;
        Row row = rows.get(key);
        leave();
        switch (action) {
            case "edits" -> button(key);
            case "edit", "add" -> { if (row != null) field = new Field(key, row, ++fields); }
            case "remove" -> { if (row != null && row.remove != null) tell(row.remove.get()); }
            default -> { }
        }
    }

    private void button(String name) {
        switch (name) {
            case "undo" -> tell(edits().undo());
            case "redo" -> tell(edits().redo());
            case "save" -> edits().save(window.sources(new OpenPage(target))).whenComplete((files, e) -> ClientLogicThreads.toGame(() -> {
                if (files != null) said = files.stream().map(EditRows::told).collect(Collectors.joining(" "));
                else failed(e);
            }));
            default -> { }
        }
    }

    private static String told(SavedFile file) { return text(file.said(), file.at()); }

    /** 欄 {@code id} に打った。打つたびに使う欄なら、すぐページに出す。 */
    void typed(String id, String text) {
        if (field == null || !id.equals(FIELD + field.key)) return;
        field.typed = text;
        if (field.row.how.isLive()) tell(field.row.set.apply(text, field.number));
    }

    /** 欄を出している間のキー（出たばかりで、まだ入っていなくても）。使ったら true。 */
    boolean key(int code, int modifiers) {
        if (field == null) return false;
        switch (code) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
                Field was = field;
                boolean more = was.row.how == How.ADDS && was.holds();
                leave();
                if (more) field = new Field(was.line, was.row, ++fields);
            }
            case GLFW.GLFW_KEY_ESCAPE -> {
                if (field.row.how.isLive()) tell(edits().cancel(field.number));
                field = null;
            }
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> step(code == GLFW.GLFW_KEY_UP, modifiers);
            default -> { return false; }
        }
        return true;
    }

    /** 欄を出していない間の、元に戻す（Ctrl+Z）とやり直す（Ctrl+Y・Ctrl+Shift+Z）。使ったら true。 */
    boolean turn(int code, int modifiers) {
        if (!on || field != null || (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0 || code != GLFW.GLFW_KEY_Z && code != GLFW.GLFW_KEY_Y) return false;
        press("edits", code == GLFW.GLFW_KEY_Y || (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? "redo" : "undo");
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
