package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.dom.ServerPage;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.Text;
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
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * 開いている頁 1 枚の CSS を、その場で書き替える（EF13-1）。書き替えるのは、いつもファイルの本文の、宣言 1 つの所だけ: 頁に出すのも、保存するのも、
 * 同じ本文なので、見えているとおりに保存され、変わる行は、直した行だけになる。{@link #save} までは、ファイルに触らない。
 *
 * <p>頼むのはどのスレッドからでもよく、動くのは頁の論理の側。答えは、できなかった訳（言語の鍵。できたら null）。</p>
 */
public final class StyleEdits {
    /** 元に戻せる数。 */
    private static final int MOST_STEPS = 500;

    /**
     * 書き替え 1 回。
     *
     * @param element {@code style="…"} を書き替えた要素
     * @param typing  打っている欄の番号（同じ欄の間は、1 回にまとめる。0 ならまとめない）
     */
    private record Step(WrittenRule rule, @Nullable ElementHandle element, String before, String after, long typing) {}

    private final SessionContext session;
    private final ArrayDeque<Step> done = new ArrayDeque<>(), undone = new ArrayDeque<>();
    /** 最後に確かめたときの、頁とファイルの版。 */
    private int document = -1, files = -1, lost;
    private volatile EditState state = EditState.NONE;

    public StyleEdits(SessionContext session) { this.session = session; }

    public EditState state() { return state; }

    // ------------------------------------------------------------------ 書き替える

    /**
     * {@code rule} の {@code at} 番目の宣言 {@code name} の値を {@code value} にする。
     *
     * @param element 選んでいる要素（{@code style="…"} は、この要素のもの）
     * @param typing  打っている欄の番号（{@link Step#typing}）
     */
    public CompletableFuture<@Nullable String> value(WrittenRule rule, int at, String name, String value, ElementHandle element, long typing) {
        if (!CssEdit.fits(value)) return CompletableFuture.completedFuture("enderframelib_devtools.panel.edit.unreadable");
        return change(rule, element, typing, (css, in) -> has(in, at, name) ? CssEdit.value(css, in.declarations().get(at), value) : null);
    }

    public CompletableFuture<@Nullable String> remove(WrittenRule rule, int at, String name, ElementHandle element) {
        return change(rule, element, 0, (css, in) -> has(in, at, name) ? CssEdit.without(css, in.declarations().get(at)) : null);
    }

    /** {@code rule} の終わりに、打った「{@code 名前: 値}」を足す。 */
    public CompletableFuture<@Nullable String> add(WrittenRule rule, String typed, ElementHandle element) {
        String more = CssEdit.declarations(typed);
        if (more == null) return CompletableFuture.completedFuture("enderframelib_devtools.panel.edit.unreadable");
        return change(rule, element, 0, (css, in) -> CssEdit.with(css, in, more));
    }

    private static boolean has(CssRule rule, int at, String name) { return at < rule.declarations().size() && rule.declarations().get(at).name().equals(name); }

    private CompletableFuture<@Nullable String> change(WrittenRule rule, ElementHandle element, long typing, BiFunction<String, CssRule, @Nullable String> edit) {
        return session.ask(() -> {
            String now = css(rule, element);
            Step last = done.peek();
            boolean goesOn = typing != 0 && last != null && last.typing == typing && last.after.equals(now);
            String from = goesOn ? last.before : now;
            CssRule in = from == null ? null : same(from, rule);
            String to = in == null ? null : edit.apply(from, in);
            if (to == null) return "enderframelib_devtools.panel.edit.gone";
            if (to.equals(now)) return null;
            String refused = show(rule, element, now, to);
            if (refused != null) return refused;
            if (goesOn) done.pop();
            done.push(new Step(rule, element, from, to, typing));
            if (done.size() > MOST_STEPS) done.removeLast();
            undone.clear();
            lost = 0;
            tell();
            return null;
        });
    }

    /** 本文 {@code css} の中の、{@code rule} と同じ番号・同じ選択子の規則。 */
    private static @Nullable CssRule same(String css, WrittenRule rule) {
        List<CssRule> all = rule.sheet().kind() == SheetId.Kind.ATTRIBUTE ? List.of(CssReader.inside(css)) : CssReader.rules(css);
        return rule.index() < all.size() && all.get(rule.index()).selectors().equals(rule.rule().selectors()) ? all.get(rule.index()) : null;
    }

    public CompletableFuture<@Nullable String> undo() { return move(done, undone, false); }

    public CompletableFuture<@Nullable String> redo() { return move(undone, done, true); }

    /** 欄 {@code typing} に打った分を、打つ前に戻す（やり直しにも残さない）。 */
    public CompletableFuture<@Nullable String> cancel(long typing) {
        return session.ask(() -> {
            Step last = done.peek();
            if (last == null || last.typing != typing || !last.after.equals(css(last.rule, last.element))) return null;
            done.pop();
            String refused = show(last.rule, last.element, last.after, last.before);
            tell();
            return refused;
        });
    }

    private CompletableFuture<@Nullable String> move(ArrayDeque<Step> from, ArrayDeque<Step> to, boolean again) {
        return session.ask(() -> {
            Step step = from.peek();
            if (step == null) return null;
            String now = again ? step.before : step.after, next = again ? step.after : step.before;
            String refused = !now.equals(css(step.rule, step.element)) ? "enderframelib_devtools.panel.edit.gone" : show(step.rule, step.element, now, next);
            if (refused == null) to.push(from.pop());
            lost = 0;
            tell();
            return refused;
        });
    }

    // ------------------------------------------------------------------ 頁に出す

    /** 今の本文（もう無ければ null）。 */
    private @Nullable String css(WrittenRule rule, @Nullable ElementHandle element) {
        SheetId at = rule.sheet();
        return switch (at.kind()) {
            case FILE -> session.files().used().stream().filter(each -> each.written().equals(at.written())).map(each -> each.file().text()).findFirst().orElse(null);
            case STYLE -> piece(at.index());
            case ATTRIBUTE -> at.index() >= 0 ? piece(at.index()) : resolve(element) == null ? null : Objects.requireNonNullElse(resolve(element).getAttribute("style"), "");
            case PAGE -> styles().size() > at.index() ? styles().get(at.index()).getTextContent() : null;
        };
    }

    private @Nullable String piece(int at) {
        List<PageText.Css> all = PageText.css(session.files().used().getFirst().file().text());
        return at < all.size() ? all.get(at).css() : null;
    }

    private @Nullable Element resolve(@Nullable ElementHandle at) { return at == null ? null : session.view().elements().resolve(at).orElse(null); }

    private List<Element> styles() {
        List<Element> all = new ArrayList<>();
        for (Node node : session.dom().querySelectorAll("style")) if (node instanceof Element el) all.add(el);
        return all;
    }

    /** 本文を {@code from} から {@code to} に替え、頁に出す。出せなければ、何もせずに訳を答える。 */
    private @Nullable String show(WrittenRule rule, @Nullable ElementHandle element, String from, String to) {
        SheetId at = rule.sheet();
        PageFiles.Used html = session.files().used().getFirst();
        switch (at.kind()) {
            case FILE -> {
                if (!DocumentCss.links(session.dom()).contains(at.written())) return "enderframelib_devtools.panel.edit.imported";
                for (PageFiles.Used each : session.files().used()) if (each.written().equals(at.written())) session.files().rewrite(each, to);
                for (Element style : styles()) if (style.hasAttribute(ServerPage.SERVER_CSS)) write(style, style.getTextContent().replace(from, to));
                DocumentCss.readAgain(session.dom(), Set.of(at.written()));
            }
            case STYLE -> {
                Element style = styles().stream().filter(each -> CssSheet.alike(from, each.getTextContent())).findFirst().orElse(null);
                if (style == null) return "enderframelib_devtools.panel.edit.filled";
                write(style, to);
                rewrite(html, at.index(), to);
            }
            case ATTRIBUTE -> {
                Element el = resolve(element);
                if (el != null) el.setAttribute("style", to);
                if (at.index() >= 0) rewrite(html, at.index(), to);
            }
            case PAGE -> write(styles().get(at.index()), to);
        }
        return null;
    }

    private void rewrite(PageFiles.Used html, int piece, String css) {
        String text = html.file().text();
        session.files().rewrite(html, PageText.replaced(text, PageText.css(text).get(piece), css));
    }

    /** 中の文字だけを替える（要素も文字の節も、サーバーの頁との対応を保つ）。 */
    private static void write(Element style, String css) {
        if (css.equals(style.getTextContent())) return;
        if (style.getFirstChild() instanceof Text text && text.getNextSibling() == null) text.setData(css);
        else style.setTextContent(css);
    }

    // ------------------------------------------------------------------ 様子

    /** 頁かファイルが読み直されていたら、もう出ていない書き替えを、やり直せる方へ移す。替わっていなければ、何も読まない。 */
    public void settle() {
        session.post(() -> {
            if (done.isEmpty() && undone.isEmpty() || session.documentVersion() == document && session.files().version() == files) return;
            while (!done.isEmpty() && !done.peek().after.equals(css(done.peek().rule, done.peek().element))) {
                undone.push(done.pop());
                lost++;
            }
            tell();
        });
    }

    private void tell() {
        document = session.documentVersion();
        files = session.files().version();
        Step next = undone.peek();
        state = new EditState(!done.isEmpty(), next != null && next.before.equals(css(next.rule, next.element)), session.files().rewritten().stream().map(StyleEdits::name).toList(), lost);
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
