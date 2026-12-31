package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import java.util.ArrayDeque;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * ページ 1 枚の、スクリプトの出力と失敗（EF13-9）。覚えるのは最後の {@link #MOST} 行だけで、見せるのは DevTools。ページを読み直しても残り、読み直した所が
 * 1 行入る。読むのはどのスレッドからでもよい。
 */
public final class PageConsole {
    /** 覚える行の数。 */
    static final int MOST = 300;
    /** 1 行の字の数。 */
    static final int LONGEST = 2_000;

    private final PageScripts scripts;
    private final ArrayDeque<ConsoleLine> lines = new ArrayDeque<>();
    private long numbers;
    private volatile long version;

    PageConsole(PageScripts scripts) { this.scripts = scripts; }

    /** ページ {@code session} のもの（スクリプトの用意が無ければ null。ゲームでは、いつもある）。 */
    public static @Nullable PageConsole of(SessionContext session) { return session.scripts() == null ? null : session.scripts().console(); }

    /** 行が替わるたびに増える数。 */
    public long version() { return version; }

    /** 古い順（コピー）。 */
    public synchronized List<ConsoleLine> lines() { return List.copyOf(lines); }

    public synchronized void clear() {
        lines.clear();
        version++;
    }

    public void add(ConsoleLevel level, String text, List<Element> elements) { add(level, text, "", elements); }

    synchronized void add(ConsoleLevel level, String text, String place, List<Element> elements) {
        String shown = text.length() > LONGEST ? text.substring(0, LONGEST) + "…" : text;
        ConsoleLine last = lines.peekLast();
        version++;
        if (last != null && elements.isEmpty() && last.elements().isEmpty() && last.level() == level && last.text().equals(shown) && last.place().equals(place)) {
            lines.removeLast();
            lines.add(new ConsoleLine(last.number(), level, shown, place, last.times() + 1, List.of()));
            return;
        }
        if (lines.size() == MOST) lines.removeFirst();
        lines.add(new ConsoleLine(++numbers, level, shown, place, 1, elements.stream().map(ConsoleElement::of).toList()));
    }

    /** ページを読み直した。前の行があるときだけ、区切りを入れる。 */
    synchronized void opened(String page) { if (!lines.isEmpty()) add(ConsoleLevel.PAGE, page, "", List.of()); }

    /** Rhino があるか（無ければ、どのページでも {@link #type} は使えない）。 */
    public boolean hasRuntime() { return scripts.hasRuntime(); }

    /** このページで {@link #type} を使えるか（スクリプトの動くページと同じ。サーバーのページでは動かない）。 */
    public boolean canType() { return scripts.canType(); }

    /**
     * 打った JavaScript {@code code} をページの大域で動かし、答えを行に出す。{@code $}・{@code $$}（{@code querySelector} と
     * {@code querySelectorAll}）と {@code $0}（選んでいる要素 {@code chosen}）も使える。論理の側だけ。
     */
    public void type(Window window, String code, @Nullable Element chosen) {
        add(ConsoleLevel.TYPED, code, List.of());
        if (canType()) scripts.type(window, code, chosen);
    }
}
