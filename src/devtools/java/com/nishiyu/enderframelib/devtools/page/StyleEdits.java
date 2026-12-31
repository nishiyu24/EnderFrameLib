package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.dom.ServerPage;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/** ページの CSS の、宣言 1 つの所だけの書き替え（EF13-1）。どこで動き、何を答えるかは {@link PageEdits}。 */
public final class StyleEdits {
    private final SessionContext session;
    private final PageEdits edits;

    StyleEdits(SessionContext session, PageEdits edits) {
        this.session = session;
        this.edits = edits;
    }

    /**
     * {@code rule} の {@code at} 番目の宣言 {@code name} の値を {@code value} にする。
     *
     * @param element 選んでいる要素（{@code style="…"} は、この要素のもの）
     * @param typing  打っている欄の番号（同じ欄の間は、書き替え 1 回と数える）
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
            Sheet sheet = new Sheet(rule.sheet(), element);
            String now = sheet.now(), from = now == null ? null : edits.before(now, typing);
            CssRule in = from == null ? null : same(from, rule);
            String to = in == null ? null : edit.apply(from, in);
            return to == null ? "enderframelib_devtools.panel.edit.gone" : edits.change(sheet, now, to, typing);
        });
    }

    /** 本文 {@code css} の中の、{@code rule} と同じ番号・同じセレクターの規則。 */
    private static @Nullable CssRule same(String css, WrittenRule rule) {
        List<CssRule> all = rule.sheet().kind() == SheetId.Kind.ATTRIBUTE ? List.of(CssReader.inside(css)) : CssReader.rules(css);
        return rule.index() < all.size() && all.get(rule.index()).selectors().equals(rule.rule().selectors()) ? all.get(rule.index()) : null;
    }

    // ------------------------------------------------------------------ ページに出す

    /** CSS の本文 1 つ。{@code element} は、{@code style="…"} の要素。 */
    private final class Sheet implements PageEdits.Text {
        private final SheetId at;
        private final ElementHandle element;

        Sheet(SheetId at, ElementHandle element) {
            this.at = at;
            this.element = element;
        }

        @Override
        public @Nullable String now() {
            return switch (at.kind()) {
                case FILE -> session.files().used().stream().filter(each -> each.written().equals(at.written())).map(each -> each.file().text()).findFirst().orElse(null);
                case STYLE -> piece(at.index());
                case ATTRIBUTE -> at.index() >= 0 ? piece(at.index()) : resolve() == null ? null : Objects.requireNonNullElse(resolve().getAttribute("style"), "");
                case PAGE -> styles().size() > at.index() ? styles().get(at.index()).getTextContent() : null;
            };
        }

        private @Nullable Element resolve() { return session.view().elements().resolve(element).orElse(null); }

        @Override
        public @Nullable String show(String from, String to) {
            PageFiles.Used html = session.files().page();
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
                    Element el = resolve();
                    if (el != null) el.setAttribute("style", to);
                    if (at.index() >= 0) rewrite(html, at.index(), to);
                }
                case PAGE -> write(styles().get(at.index()), to);
            }
            return null;
        }
    }

    private @Nullable String piece(int at) {
        List<PageText.Css> all = PageText.css(session.files().page().file().text());
        return at < all.size() ? all.get(at).css() : null;
    }

    private List<Element> styles() {
        List<Element> all = new ArrayList<>();
        for (Node node : session.dom().querySelectorAll("style")) if (node instanceof Element el) all.add(el);
        return all;
    }

    private void rewrite(PageFiles.Used html, int piece, String css) {
        String text = html.file().text(), to = PageText.replaced(text, PageText.css(text).get(piece), css);
        session.files().rewrite(html, to);
        session.sync().rewritten(text, to);
    }

    /** 中の文字だけを替える（要素も文字の節も、サーバーのページとの対応を保つ）。 */
    private static void write(Element style, String css) {
        if (css.equals(style.getTextContent())) return;
        if (style.getFirstChild() instanceof Text text && text.getNextSibling() == null) text.setData(css);
        else style.setTextContent(css);
    }
}
