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

/** ページのファイルを 1 度読んで調べたこと（EF13-2）: 捨てられた CSS と、使えないファイルの名前・規則の書いてある行。 */
public final class PageCheck {
    private final List<PageFiles.Used> files;
    private final List<PageProblem> dropped = new ArrayList<>();
    private final RulePlaces rules;

    /** ページの論理のスレッドで。 */
    PageCheck(SessionContext session) {
        files = session.files().used();
        rules = new RulePlaces(CssSheet.of(session));
        DroppedCss css = new DroppedCss(session.dom().getDefaultView().newCSSStyleSheet());
        for (PageFiles.Used each : files) {
            if (session.files().isScript(each.written())) continue;
            String text = each.file().text(), at = each.file().at();
            dropped.addAll(each.written().isEmpty() ? css.inPage(text, at) : css.inSheet(text, at != null ? at : each.written()));
        }
        // サーバーにだけあるファイルのページは、行までは分からない
        if (files.getFirst().file().isEmpty()) {
            for (Node style : session.dom().querySelectorAll("style")) {
                if (!(style instanceof Element el)) continue;
                for (PageProblem p : css.inSheet(el.getTextContent(), null)) dropped.add(new PageProblem(p.kind(), p.subject(), p.detail(), null, 0, 1));
            }
        }
    }

    /** 起きたエラー {@code happened} に行を付け、捨てられた CSS を後ろに足す。 */
    public List<PageProblem> with(List<PageProblem> happened) { return Stream.concat(happened.stream().map(this::located), dropped.stream()).toList(); }

    /** 規則 {@code rule} の書いてある所（{@code ns:ui/shop.css:12}。分からなければ空）。 */
    public String place(MatchedRule rule) { return rules.of(rule); }

    /** 要素に掛かった {@code at} 番目の規則の、書いてある所と中身。1 つに決まらなければ、合う所の全て。分からなければ空。 */
    public List<WrittenRule> written(ElementFacts facts, int at) {
        MatchedRule rule = facts.report().rules().get(at);
        if (rule.source() != MatchedRule.Source.STYLE_ATTRIBUTE) return rules.of(facts.report(), at);
        return List.of(rules.ofAttribute(facts.node().attributes().getOrDefault("style", ""), facts.written()));
    }

    /** エンジンが読まずに捨てた宣言か。 */
    public boolean isDropped(CssDeclaration declaration) {
        return dropped.stream().anyMatch(each -> each.subject().equalsIgnoreCase((declaration.name() + ": " + declaration.value()).replaceAll("\\s+", " "))
                || each.subject().equalsIgnoreCase((declaration.name() + ":" + declaration.value()).replaceAll("\\s+", " ")));
    }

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
