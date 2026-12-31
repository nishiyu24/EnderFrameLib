package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.DevTools;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.Nullable;

/**
 * 開いているページ 1 枚を、その場で書き替える（EF13-1・EF13-9）。書き替えるのは、いつもファイルの本文の、直す所だけ: ページに出すのも、保存するのも、同じ
 * 本文なので、見えているとおりに保存され、変わる行は、直した行だけになる。{@link #save} までは、ファイルに触らない。CSS は {@link #styles}、HTML は
 * {@link #html} で、元に戻す・やり直す・保存は、どちらも合わせて 1 つ。
 *
 * <p>頼むのはどのスレッドからでもよく、動くのはページの論理の側。答えは、できなかった訳（言語の鍵。できたら null）。</p>
 */
public final class PageEdits {
    /** 元に戻せる数。 */
    private static final int MOST_STEPS = 500;

    /** 書き替える本文 1 つ。 */
    interface Text {
        /** 今の本文（もう無ければ null）。 */
        @Nullable String now();

        /** 本文を {@code from} から {@code to} に替え、ページに出す。出せなければ、何もせずに訳を答える。 */
        @Nullable String show(String from, String to);
    }

    /** 書き替え 1 回。{@code typing} は、打っている欄の番号（同じ欄の間は、1 回にまとめる。0 ならまとめない）。 */
    private record Step(Text text, String before, String after, long typing) {
        boolean shows(boolean undone) { return (undone ? before : after).equals(text.now()); }
    }

    private final SessionContext session;
    private final ArrayDeque<Step> done = new ArrayDeque<>(), undone = new ArrayDeque<>();
    /** 最後に確かめたときの、ページとファイルの版。 */
    private int document = -1, files = -1, lost;
    private volatile EditState state = EditState.NONE;
    private final StyleEdits styles;
    private final HtmlEdits html;

    public PageEdits(SessionContext session) {
        this.session = session;
        styles = new StyleEdits(session, this);
        html = new HtmlEdits(session, this);
    }

    public StyleEdits styles() { return styles; }

    public HtmlEdits html() { return html; }

    public EditState state() { return state; }

    // ------------------------------------------------------------------ 書き替えの歴史（論理の側）

    /** 欄 {@code typing} に打ち始める前の本文（ほかの書き替えなら、今の本文 {@code now}）。 */
    String before(String now, long typing) { return goesOn(now, typing) ? done.peek().before : now; }

    private boolean goesOn(String now, long typing) { return typing != 0 && !done.isEmpty() && done.peek().typing == typing && done.peek().after.equals(now); }

    /** 本文を、今の {@code now} から {@code to} にする。 */
    @Nullable String change(Text text, String now, String to, long typing) {
        if (to.equals(now)) return null;
        String refused = text.show(now, to);
        if (refused != null) return refused;
        String before = before(now, typing);
        if (goesOn(now, typing)) done.pop();
        done.push(new Step(text, before, to, typing));
        if (done.size() > MOST_STEPS) done.removeLast();
        undone.clear();
        lost = 0;
        tell();
        return null;
    }

    public CompletableFuture<@Nullable String> undo() { return move(done, undone, false); }

    public CompletableFuture<@Nullable String> redo() { return move(undone, done, true); }

    private CompletableFuture<@Nullable String> move(ArrayDeque<Step> from, ArrayDeque<Step> to, boolean again) {
        return session.ask(() -> {
            Step step = from.peek();
            if (step == null) return null;
            String refused = !step.shows(again) ? "enderframelib_devtools.panel.edit.gone" : again ? step.text.show(step.before, step.after) : step.text.show(step.after, step.before);
            if (refused == null) to.push(from.pop());
            lost = 0;
            tell();
            return refused;
        });
    }

    /** 欄 {@code typing} に打った分を、打つ前に戻す（やり直しにも残さない）。 */
    public CompletableFuture<@Nullable String> cancel(long typing) {
        return session.ask(() -> {
            Step last = done.peek();
            if (last == null || last.typing != typing || !last.shows(false)) return null;
            done.pop();
            String refused = last.text.show(last.after, last.before);
            tell();
            return refused;
        });
    }

    /** ページかファイルが読み直されていたら、もう出ていない書き替えを、やり直せる方へ移す。替わっていなければ、何も読まない。 */
    public void settle() {
        session.post(() -> {
            if (done.isEmpty() && undone.isEmpty() || session.documentVersion() == document && session.files().version() == files) return;
            while (!done.isEmpty() && !done.peek().shows(false)) {
                undone.push(done.pop());
                lost++;
            }
            tell();
        });
    }

    private void tell() {
        document = session.documentVersion();
        files = session.files().version();
        state = new EditState(!done.isEmpty(), !undone.isEmpty() && undone.peek().shows(true), session.files().rewritten().stream().map(PageEdits::name).toList(), lost);
    }

    private static String name(PageFiles.Rewritten file) { return file.at() != null ? file.at() : file.written().isEmpty() ? "HTML" : file.written(); }

    // ------------------------------------------------------------------ 保存する

    /**
     * まだ書いていない書き替えを、ファイルに書く。
     *
     * @param places ファイルの名前 → 書ける場所（{@link PageSources}。無いものは、書かずにそう答える）
     */
    public CompletableFuture<List<SavedFile>> save(Map<String, @Nullable Path> places) {
        return session.ask(() -> {
            List<SavedFile> all = new ArrayList<>();
            for (PageFiles.Rewritten each : session.files().rewritten()) {
                Path file = each.at() == null ? null : places.get(each.at());
                String said = file == null ? "enderframelib_devtools.panel.edit.packed" : write(file, each);
                boolean saved = said.equals("enderframelib_devtools.panel.edit.saved");
                if (saved) session.files().saved(each);
                all.add(new SavedFile(name(each), said, saved));
            }
            tell();
            return all;
        });
    }

    /** ファイルが、読んだときの本文のままのときだけ書く（ほかで直した分を消さない。文字の符号が違うファイルも壊さない）。 */
    private static String write(Path file, PageFiles.Rewritten text) {
        try {
            byte[] now = Files.readAllBytes(file);
            String mark = new String(now, StandardCharsets.UTF_8).startsWith("\uFEFF") && !text.from().startsWith("\uFEFF") ? "\uFEFF" : "";
            if (!Arrays.equals((mark + text.from()).getBytes(StandardCharsets.UTF_8), now)) return "enderframelib_devtools.panel.edit.changed";
            Files.write(file, (mark + text.to()).getBytes(StandardCharsets.UTF_8), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
            return "enderframelib_devtools.panel.edit.saved";
        } catch (IOException e) {
            DevTools.LOGGER.warn("could not write {}", file, e);
            return "enderframelib_devtools.panel.edit.failed";
        }
    }
}
