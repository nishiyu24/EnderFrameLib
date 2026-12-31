package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import io.github.bulixengine.inspect.MatchedRule;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** 頁のファイルを 1 度読んで調べたこと（EF13-2）: 捨てられた CSS と、使えないファイルの名前・規則の書いてある行。 */
public final class PageCheck {
    private final List<PageFiles.Used> files;
    private final List<PageProblem> dropped = new ArrayList<>();
    private final RulePlaces rules = new RulePlaces();

    /** 頁の論理のスレッドで。 */
    PageCheck(SessionContext session) {
        files = session.files().used();
        DroppedCss css = new DroppedCss(session.dom().getDefaultView().newCSSStyleSheet());
        for (PageFiles.Used each : files) {
            if (session.files().isScript(each.written())) continue;
            rules.add(each);
            String text = each.file().text(), at = each.file().at();
            dropped.addAll(each.written().isEmpty() ? css.inPage(text, at) : css.inSheet(text, at != null ? at : each.written()));
        }
        // サーバーにだけあるファイルの頁は、行までは分からない
        if (files.getFirst().file().isEmpty()) {
            for (Node style : session.dom().querySelectorAll("style")) {
                if (!(style instanceof Element el)) continue;
                rules.add(CssReader.sheet(el.getTextContent()), null, 1);
                for (PageProblem p : css.inSheet(el.getTextContent(), null)) dropped.add(new PageProblem(p.kind(), p.subject(), p.detail(), null, 0, 1));
            }
        }
    }

    /** 起きた間違い {@code happened} に行を付け、捨てられた CSS を後ろに足す。 */
    public List<PageProblem> with(List<PageProblem> happened) { return Stream.concat(happened.stream().map(this::located), dropped.stream()).toList(); }

    /** 規則 {@code rule} の書いてある所（{@code ns:ui/shop.css:12}。分からなければ空）。 */
    public String place(MatchedRule rule) { return rules.of(rule); }

    /** 使えないファイルの名前が、どこに書いてあるか。 */
    private PageProblem located(PageProblem problem) {
        if (problem.kind() != ProblemKind.FILE && problem.kind() != ProblemKind.IMAGE) return problem;
        for (PageFiles.Used each : files) {
            int line = PageText.lineOf(each.file().text(), problem.subject());
            if (line > 0) return new PageProblem(problem.kind(), problem.subject(), problem.detail(), each.file().at(), line, 1);
        }
        return new PageProblem(problem.kind(), problem.subject(), problem.detail(), null, 0, 1);
    }
}
