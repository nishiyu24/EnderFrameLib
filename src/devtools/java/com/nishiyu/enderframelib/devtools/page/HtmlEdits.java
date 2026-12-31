package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.Element;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import org.jetbrains.annotations.Nullable;

/**
 * ページの HTML の、要素 1 つの所だけの書き替え（EF13-9）。書き替えた本文と前の本文の違いだけを、生きているページに当てるので、ほかの所に打った字・値・
 * 一覧の行は残る。どこで動くかは {@link PageEdits}。
 */
public final class HtmlEdits {
    /**
     * 答え。
     *
     * @param refused  できなかった訳（言語の鍵。できたら null）
     * @param selected 書き替えた後に選ぶ要素（無ければ null）
     */
    public record Done(@Nullable String refused, @Nullable ElementHandle selected) {
        private static Done no(String why) { return new Done(why, null); }
    }

    /** 消しても、読んだときに作り直される要素。 */
    private static final Set<String> ROOTS = Set.of("html", "head", "body");

    private final SessionContext session;
    private final PageEdits edits;
    private final WrittenPage.Reader reader;

    HtmlEdits(SessionContext session, PageEdits edits) {
        this.session = session;
        this.edits = edits;
        reader = new WrittenPage.Reader(session);
    }

    /** 属性 {@code name} の値を {@code value} にする（無ければ足す）。 */
    public CompletableFuture<Done> attribute(ElementHandle at, String name, String value) { return change(at, 0, (in, place) -> HtmlEdit.attribute(in, place, name, value)); }

    /** {@code style="…"} に、打った「{@code 名前: 値}」だけを書く（まだ何も書いていない要素のため。ある宣言を直すのは {@link StyleEdits}）。 */
    public CompletableFuture<Done> style(ElementHandle at, String typed) {
        String css = CssEdit.declarations(typed);
        return css == null ? CompletableFuture.completedFuture(Done.no("enderframelib_devtools.panel.edit.unreadable")) : attribute(at, "style", css);
    }

    /** 打った「{@code 名前="値"}」（いくつでも）を足す。もうある名前は、足さない。 */
    public CompletableFuture<Done> attributes(ElementHandle at, String typed) {
        List<HtmlText.Attribute> all = HtmlEdit.attributes(typed);
        if (all == null) return CompletableFuture.completedFuture(Done.no("enderframelib_devtools.panel.edit.unreadable.attribute"));
        return change(at, 0, (in, place) -> all.stream().allMatch(each -> HtmlEdit.find(place, each.name()) == null) ? HtmlEdit.more(in, place, typed) : null, "enderframelib_devtools.panel.edit.attribute.twice");
    }

    public CompletableFuture<Done> removeAttribute(ElementHandle at, String name) { return change(at, 0, (in, place) -> HtmlEdit.without(in, place, name)); }

    /**
     * 中身を、文字 {@code text} だけにする。
     *
     * @param typing 打っている欄の番号（同じ欄の間は、書き替え 1 回と数える）
     */
    public CompletableFuture<Done> text(ElementHandle at, String text, long typing) {
        return change(at, typing, (in, place) -> WrittenPage.holds(place) ? HtmlEdit.text(in, place, text) : null, "enderframelib_devtools.panel.edit.unreadable");
    }

    /** 要素の全体を、書いた HTML に替える。 */
    public CompletableFuture<Done> outer(ElementHandle at, String html) { return change(at, 0, (in, place) -> HtmlEdit.outer(in, place, html)); }

    /** 中身の終わりに、書いた HTML を足す。 */
    public CompletableFuture<Done> inside(ElementHandle at, String html) {
        return change(at, 0, (in, place) -> WrittenPage.holds(place) ? HtmlEdit.inside(in, place, html) : null, "enderframelib_devtools.panel.edit.holds_nothing");
    }

    /** すぐ後ろに、同じものをもう 1 つ書く。 */
    public CompletableFuture<Done> twice(ElementHandle at) {
        return change(at, 0, (in, place) -> ROOTS.contains(place.open().name()) ? null : HtmlEdit.twice(in, place), "enderframelib_devtools.panel.edit.root");
    }

    /** 要素を消す（選ぶのは、その親）。 */
    public CompletableFuture<Done> remove(ElementHandle at) {
        return change(at, 0, (in, place) -> ROOTS.contains(place.open().name()) ? null : HtmlEdit.without(in, place), "enderframelib_devtools.panel.edit.root");
    }

    private CompletableFuture<Done> change(ElementHandle at, long typing, BiFunction<HtmlText, HtmlText.Place, HtmlEdit.@Nullable Edited> edit) { return change(at, typing, edit, "enderframelib_devtools.panel.edit.gone"); }

    private CompletableFuture<Done> change(ElementHandle at, long typing, BiFunction<HtmlText, HtmlText.Place, HtmlEdit.@Nullable Edited> edit, String otherwise) {
        return session.ask(() -> {
            Element el = session.view().elements().resolve(at).orElse(null);
            if (el == null) return Done.no("enderframelib_devtools.panel.edit.gone");
            WrittenPage page = reader.page(true);
            HtmlText.Place place = page.place(el);
            if (place == null) return Done.no("enderframelib_devtools.panel.edit.made");
            HtmlEdit.Edited edited = edit.apply(page.text, place);
            if (edited == null) return Done.no(otherwise);
            Element parent = el.getParentElement();
            String refused = edits.change(new Page(), page.text.text, edited.html(), typing);
            if (refused != null) return new Done(refused, null);
            Element now = edited.at() < 0 ? parent : reader.page(true).live(edited.at());
            return new Done(null, now == null ? null : session.view().elements().handle(now));
        });
    }

    /** ページの HTML の本文。 */
    private final class Page implements PageEdits.Text {
        @Override public String now() { return WrittenPage.text(session); }

        @Override
        public @Nullable String show(String from, String to) {
            PageFiles.Used file = session.files().page();
            if (!file.file().isEmpty()) session.files().rewrite(file, to); // ここにファイルの無いサーバーのページは、ページの上だけ
            session.sync().rewrite(from, to);
            return null;
        }
    }
}
