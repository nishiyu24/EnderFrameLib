package com.nishiyu.enderframelib.devtools.panel;

import com.google.gson.JsonParseException;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.page.GivenValue;
import com.nishiyu.enderframelib.devtools.page.KnownPage;
import com.nishiyu.enderframelib.devtools.page.PageCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** 「ページ」のタブ（EF13-3）: 入っているページの一覧。1 枚を選び、大きさと仮の値を決めて試しに開き、開くコードをコピーする。Minecraft のスレッドだけ。 */
final class PagesTab {
    /** 1 度に並べる数（多ければ、探して絞る）。 */
    static final int MOST_ROWS = 200;
    private static final int MOST_PX = 4096;
    /** 値の欄の、要素の ID の始まり。行の中の ID には、{@code _k_} と行の鍵が付く。鍵は、値の名前と {@link #made}。 */
    private static final String FIELD = "give_k_";

    private final PanelWindow window;
    private final OwnPage panel;
    private List<KnownPage> all = List.of();
    private @Nullable KnownPage chosen;
    /** 選んだページが読む値と、欄に書いた字。 */
    private Map<String, Set<String>> needs = Map.of();
    private final Map<String, String> texts = new LinkedHashMap<>();
    /** 値の欄を作り直すたびに増やす（同じ欄のままだと、打った字が残る）。 */
    private int made;
    private List<Map<String, String>> fields = List.of();
    private @Nullable TrialPage trial;
    private boolean asHud;
    private String said = "", bad = "";

    PagesTab(PanelWindow window, OwnPage panel) {
        this.window = window;
        this.panel = panel;
        for (String each : List.of("find", "try_wide", "try_high")) panel.set(each, "");
    }

    /** タブを出した: 一覧を読み直す（置いたばかりのページも出る）。 */
    void enter() { all = window.knownPages(); }

    private String typed(String key) { return String.valueOf(panel.values().getOrDefault(key, "")).strip(); }

    void show(BiConsumer<String, Object> put) {
        String find = typed("find").toLowerCase(Locale.ROOT);
        List<KnownPage> found = all.stream().filter(page -> page.name().contains(find) || page.from().toLowerCase(Locale.ROOT).contains(find)).toList();
        put.accept("known", found.stream().limit(MOST_ROWS).map(page -> Map.of("key", page.key(), "name", page.name(), "from", from(page), "look", page.equals(chosen) ? "on" : "")).toList());
        put.accept("known_none", found.isEmpty());
        put.accept("known_more", found.size() <= MOST_ROWS ? "" : text("enderframelib_devtools.panel.pages.more", found.size() - MOST_ROWS));
        put.accept("try_on", chosen != null);
        put.accept("try_name", chosen == null ? "" : chosen.name());
        put.accept("try_fields", fields);
        put.accept("try_needs", !fields.isEmpty());
        put.accept("try_open", trial != null && trial.isOpen());
        put.accept("try_said", bad.isEmpty() ? said : bad);
    }

    private static String from(KnownPage page) { return page.server() ? text("enderframelib_devtools.panel.pages.from.server") : page.from(); }

    private static String text(String key, Object... with) { return Component.translatable(key, with).getString(); }

    /** 一覧のページを選んだ。 */
    void choose(String key) {
        KnownPage page = all.stream().filter(each -> each.key().equals(key)).findFirst().orElse(null);
        if (page == null || page.equals(chosen)) return;
        close();
        chosen = page;
        needs = page.needs();
        texts.clear();
        said = bad = "";
        fields();
    }

    /** 値の欄を、今の字で作り直す。 */
    void fields() {
        made++;
        fields = needs.entrySet().stream().map(each -> Map.of("key", each.getKey() + "/" + made, "name", each.getKey(),
                "text", texts.getOrDefault(each.getKey(), ""), "shape", GivenValue.shape(each.getValue()))).toList();
    }

    /** 値の欄 {@code field} に打った。開いているページには、すぐ出る。 */
    void give(String field, String text) {
        if (!field.startsWith(FIELD) || !field.endsWith("/" + made)) return;
        String name = field.substring(FIELD.length(), field.lastIndexOf('/'));
        texts.put(name, text);
        Map<String, Object> values = values();
        if (trial != null && bad.isEmpty()) trial.value(name, values.get(name));
    }

    /** 欄に書いた値。読めない欄は抜き、{@link #bad} に言う。 */
    private Map<String, Object> values() {
        bad = "";
        Map<String, Object> values = new LinkedHashMap<>();
        texts.forEach((name, text) -> {
            try {
                Object value = GivenValue.read(text);
                if (value != null) values.put(name, value);
            } catch (JsonParseException e) {
                bad = text("enderframelib_devtools.panel.pages.bad", name, GivenValue.shape(Set.of("name")));
            }
        });
        return values;
    }

    /** 大きさ（決めていなければ 0 と 0。書き方が違えば null で、{@link #bad} に言う）。 */
    private int @Nullable [] size() {
        String wide = typed("try_wide"), high = typed("try_high");
        if (wide.isEmpty() && high.isEmpty()) return new int[2];
        int[] size = {px(wide), px(high)};
        if (size[0] > 0 && size[1] > 0) return size;
        bad = text("enderframelib_devtools.panel.pages.bad_size", MOST_PX);
        return null;
    }

    private static int px(String text) {
        int px = text.matches("[0-9]{1,5}") ? Integer.parseInt(text) : 0;
        return px <= MOST_PX ? px : 0;
    }

    /** 大きさの欄を決めた: 画面に出しているページなら、その大きさで開き直す。 */
    void sized() { if (trial != null && trial.isOpen() && !asHud) open(false); }

    void press(String button) {
        switch (button) {
            case "screen" -> open(false);
            case "hud" -> open(true);
            case "close" -> close();
            case "full" -> {
                panel.set("try_wide", "");
                panel.set("try_high", "");
                sized();
            }
            case "fill" -> {
                needs.forEach((name, inside) -> texts.put(name, GivenValue.sample(name, inside)));
                fields();
                Map<String, Object> values = values();
                if (trial != null) values.forEach(trial::value);
            }
            case "java", "kubejs" -> copy(button.equals("java"));
            default -> { }
        }
    }

    private void open(boolean hud) {
        Map<String, Object> values = values();
        int[] size = size();
        if (chosen == null || size == null) return;
        close();
        said = "";
        asHud = hud;
        trial = window.tryPage(chosen, new TrialPage.Way(size[0], size[1], hud, values), action -> said = text("enderframelib_devtools.panel.pages.acted", action.name(), action.value()));
    }

    private void copy(boolean java) {
        Map<String, Object> values = values();
        int[] size = size();
        if (chosen == null || size == null || !bad.isEmpty()) return;
        PageCode code = new PageCode(chosen.name(), size[0], size[1], values);
        window.copy(java ? code.java() : code.kubejs());
        said = text("enderframelib_devtools.panel.pages.copied");
    }

    /** 試しに開いたページを閉じる。画面が無くなるとカーソルがゲームへ戻るので、画面なら、先にパネルだけの画面へ替える。 */
    void close() {
        if (trial != null && trial.isOpen() && !asHud) window.openAlone();
        if (trial != null) trial.close();
        trial = null;
    }
}
