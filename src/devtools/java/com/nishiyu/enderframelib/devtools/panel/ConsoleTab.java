package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ConsoleElement;
import com.nishiyu.enderframelib.client.ConsoleLevel;
import com.nishiyu.enderframelib.client.ConsoleLine;
import com.nishiyu.enderframelib.client.PageConsole;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 「コンソール」のタブ（EF13-9）: 見ているページのスクリプトの出力と失敗を並べ、JavaScript を打って動かす。スクリプトの動かないページでは、CSS のセレクターで要素を
 * 探す。Minecraft のスレッドだけ。
 */
final class ConsoleTab {
    /** 打つ欄と、行を並べる所の、要素の ID。 */
    private static final String FIELD = "console_code", LINES = "console_lines";
    /** 覚えておく、打ったものの数。 */
    private static final int MOST_TYPED = 100;
    private static final List<String> LEVELS = List.of("all", "log", "warn", "error");

    /** 行の中の要素を選んだときに、渡す所。 */
    interface Chooses {
        void choose(SessionContext page, ElementHandle at);
    }

    private final OwnPage panel;
    private final PanelWindow window;
    private final Chooses chooses;
    private String level = "all", said = "";
    private @Nullable SessionContext target;
    private @Nullable ElementHandle chosen;
    private List<ConsoleLine> shown = List.of();
    /** 押せる行の鍵 → その要素。 */
    private Map<String, ConsoleElement> links = Map.of();
    private final List<String> typed = new ArrayList<>();
    /** 上下のキーで出している、{@link #typed} の番号（出していなければ、その数）。 */
    private int recalled;
    /** 行を並べる所の、最後に見た中身の高さ（パネルの論理の側だけ）。 */
    private double height;

    ConsoleTab(OwnPage panel, PanelWindow window, Chooses chooses) {
        this.panel = panel;
        this.window = window;
        this.chooses = chooses;
        panel.set("console_find", "");
    }

    private @Nullable PageConsole console() { return target == null ? null : PageConsole.of(target); }

    private static String text(String key, Object... with) { return Component.translatable(key, with).getString(); }

    // ------------------------------------------------------------------ 値

    /**
     * @param page 見ているページ（ゲームの画面なら null）
     * @param at   その中で選んでいる要素（{@code $0}）
     */
    void show(BiConsumer<String, Object> put, @Nullable SessionContext page, @Nullable ElementHandle at) {
        if (page != target) said = "";
        target = page;
        chosen = at;
        PageConsole console = console();
        String find = String.valueOf(panel.values().getOrDefault("console_find", "")).strip().toLowerCase(Locale.ROOT);
        shown = console == null ? List.of() : console.lines().stream().filter(line -> shows(line) && line.text().toLowerCase(Locale.ROOT).contains(find)).toList();
        Map<String, ConsoleElement> links = new HashMap<>();
        List<Map<String, String>> rows = new ArrayList<>();
        for (ConsoleLine line : shown) {
            List<ConsoleElement> in = line.elements();
            String key = String.valueOf(line.number());
            rows.add(row(key, line.level().name().toLowerCase(Locale.ROOT), line.text(), line.place(), line.times(), in.size() == 1));
            if (in.size() == 1) links.put(key, in.getFirst());
            for (int i = 0; in.size() > 1 && i < in.size(); i++) {
                rows.add(row(key + "/" + i, "part", in.get(i).name(), "", 1, true));
                links.put(key + "/" + i, in.get(i));
            }
        }
        this.links = links;
        put.accept("console", rows);
        for (String each : LEVELS) put.accept("console_" + each, each.equals(level));
        put.accept("console_on", console != null);
        put.accept("console_none", rows.isEmpty());
        put.accept("console_empty", text(page == null ? "enderframelib_devtools.panel.console.no_page" : console != null && !console.lines().isEmpty() ? "enderframelib_devtools.panel.console.not_found"
                : "enderframelib_devtools.panel.console.none"));
        put.accept("console_hint", text(console != null && console.canType() ? "enderframelib_devtools.panel.console.type" : "enderframelib_devtools.panel.console.select"));
        put.accept("console_why", console == null || console.canType() ? "" : text(console.hasRuntime() ? "enderframelib_devtools.panel.console.server" : "enderframelib_devtools.panel.console.no_rhino"));
        put.accept("console_said", said);
    }

    private boolean shows(ConsoleLine line) { return level.equals("all") || line.level().name().equalsIgnoreCase(level); }

    private static Map<String, String> row(String key, String look, String text, String place, int times, boolean link) {
        return Map.of("key", key, "look", look + (link ? " link" : ""), "text", text, "place", place, "times", times > 1 ? "×" + times : "", "action", link ? "console_element" : "");
    }

    /** 1 フレームごと: 一番下を見ていたら、足された行も見えるように送る。 */
    void frame() {
        SessionContext shown = panel.session();
        if (shown == null) return;
        shown.onLogic(() -> {
            Element lines = shown.element(LINES);
            if (lines == null || lines.getScrollHeight() == height) return;
            boolean end = lines.getScrollTop() + lines.getClientHeight() >= height - 4;
            height = lines.getScrollHeight();
            if (end) lines.setScrollTop(height);
        });
    }

    // ------------------------------------------------------------------ 押された・打った

    void press(String button) {
        said = "";
        PageConsole console = console();
        switch (button) {
            case "clear" -> { if (console != null) console.clear(); }
            case "copy" -> window.copy(shown.stream().map(ConsoleTab::copied).collect(Collectors.joining("\n")));
            default -> { if (LEVELS.contains(button)) level = button; }
        }
    }

    private static String copied(ConsoleLine line) {
        String before = line.level() == ConsoleLevel.TYPED ? "> " : line.level() == ConsoleLevel.ANSWER ? "< " : "[" + line.level().name().toLowerCase(Locale.ROOT) + "] ";
        return before + line.text() + (line.times() > 1 ? " ×" + line.times() : "") + (line.place().isEmpty() ? "" : " (" + line.place() + ")");
    }

    /** 行の中の要素を押した。 */
    void press(ConsoleElement at) {
        SessionContext page = target;
        page.ask(() -> at.element().get() instanceof Element el && el.isConnected() ? page.view().elements().handle(el) : null).thenAccept(handle -> ClientLogicThreads.toGame(() -> {
            if (handle != null) chooses.choose(page, handle);
            else said = text("enderframelib_devtools.panel.console.gone");
        }));
    }

    void pressElement(String key) { if (target != null && links.get(key) != null) press(links.get(key)); }

    /**
     * 欄に打っている間のキー: Enter で動かし、上下で前に打ったものを出し、Ctrl+L で消す。使ったら true。
     *
     * @param typing パネルの欄に打っているか
     */
    boolean key(int code, int modifiers, boolean typing) {
        if ((modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0 && code == GLFW.GLFW_KEY_L) {
            press("clear");
            return true;
        }
        if (!typing) return false;
        switch (code) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> inField(in -> {
                String text = in.getValue().strip();
                in.setValue("");
                ClientLogicThreads.toGame(() -> run(text));
            });
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN -> {
                int next = Math.clamp(recalled + (code == GLFW.GLFW_KEY_UP ? -1 : 1), 0, typed.size());
                String text = next == typed.size() ? "" : typed.get(next);
                inField(in -> {
                    in.setValue(text);
                    in.setSelectionRange(text.length(), text.length());
                    ClientLogicThreads.toGame(() -> recalled = next);
                });
            }
            default -> { return false; }
        }
        return true;
    }

    /** 打つ欄にいるときだけ（探す欄なら、何もしない）。 */
    private void inField(java.util.function.Consumer<HTMLInputElement> then) {
        SessionContext shown = panel.session();
        shown.onLogic(() -> { if (shown.element(FIELD) instanceof HTMLInputElement in && shown.dom().getActiveElement() == in) then.accept(in); });
    }

    private void run(String text) {
        if (text.isEmpty() || target == null || console() == null) return;
        typed.remove(text);
        if (typed.size() == MOST_TYPED) typed.removeFirst();
        typed.add(text);
        recalled = typed.size();
        level = "all"; // 答えが見えるように
        panel.set("console_find", "");
        new OpenPage(target).type(text, chosen);
    }
}
