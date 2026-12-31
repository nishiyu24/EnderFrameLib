package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.renderer.McContent;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.WeakHashMap;

/**
 * どのツールの答えにも、頼まれなくても付けること: ページが送った動作、エラー（ファイルと行つき）、描けない物。別のツールで聞くまで分からないと、AI は間違えた
 * まま先へ進む（EF13-13）。同じことは、2 度並べない。
 */
final class AiNews {
    /** 1 度に並べるエラーの数（全ては {@code problems}）。 */
    private static final int MOST = 10;
    /** Minecraft だけが描ける中身を持つ要素。 */
    private static final String DRAWN_BY_GAME = "mc-scene, mc-entity, img[src^='item:'], img[src^='player:'], img[src^='effect:'], img[src^='fluid:']";

    private record Checked(int version, PageCheck check) {}

    private final Map<SessionContext, Checked> checks = new WeakHashMap<>();
    /** ページの ID → 前に知らせたエラーと、描けない物。 */
    private final Map<String, List<String>> problems = new HashMap<>(), undrawn = new HashMap<>();

    /** ページを開いた: 前に開いたときのことは、知らないものとする。 */
    void opened(String page) {
        problems.remove(page);
        undrawn.remove(page);
    }

    void forget() {
        checks.clear();
        problems.clear();
        undrawn.clear();
    }

    AiAnswer add(AiAnswer answer, AiPages.Target page) {
        if (page.opened() != null) {
            for (OwnPage.Action a = page.opened().sent.poll(); a != null; a = page.opened().sent.poll()) answer.line("The page sent the action " + a.name() + (a.value().isEmpty() ? "" : " with \"" + AiTools.cut(a.value(), 500) + "\"") + ".");
        }
        List<String> wrong = problems(page), before = problems.put(page.id(), wrong);
        if (wrong.equals(before) && !wrong.isEmpty()) answer.line(count(wrong.size()) + " in " + page.id() + ", the same as before.");
        else if (!wrong.isEmpty()) {
            answer.line(count(wrong.size()) + " in " + page.id() + ":");
            wrong.stream().limit(MOST).forEach(each -> answer.line("  " + each));
            if (wrong.size() > MOST) answer.line("  … " + (wrong.size() - MOST) + " more: \"problems\"");
        } else if (before != null && !before.isEmpty()) answer.line("No problems are left in " + page.id() + ".");
        List<String> empty = undrawn(page);
        if (!empty.equals(undrawn.put(page.id(), empty))) empty.forEach(answer::line);
        return answer;
    }

    private static String count(int problems) { return problems + (problems == 1 ? " problem" : " problems"); }

    /** ページの全てのエラー（1 つが 1 行）。 */
    List<String> problems(AiPages.Target page) { return check(page).with(page.page().happened()).stream().map(ProblemLines::plain).toList(); }

    /** ページのファイルを読んで調べたこと。ファイルを読み直すまでは、同じ答え。 */
    PageCheck check(AiPages.Target page) {
        int version = page.page().version();
        Checked known = checks.get(page.session());
        if (known == null || known.version != version) checks.put(page.session(), known = new Checked(version, OnGame.await(page.page().check())));
        return known.check;
    }

    /** 場所だけ空いて、何も描かれない要素と、その理由。 */
    private static List<String> undrawn(AiPages.Target page) {
        List<PageNode> all = OnGame.await(page.page().find(DRAWN_BY_GAME, "", 500));
        if (all.isEmpty()) return List.of();
        Map<String, Set<String>> why = OnGame.call(() -> {
            Map<String, Set<String>> found = new LinkedHashMap<>();
            for (PageNode each : all) {
                if (each.box() == null || each.attributes().values().stream().anyMatch(v -> v.contains("{{") || v.endsWith("…"))) continue; // 値がまだ入っていないか、長くて切った
                String reason = McContent.undrawn(each.tag(), each.attributes());
                if (reason != null) found.computeIfAbsent(reason, r -> new TreeSet<>()).add(each.selector());
            }
            return found;
        });
        List<String> lines = new ArrayList<>();
        why.forEach((reason, which) -> lines.add("Not drawn, only an empty box: " + AiTools.cut(String.join(", ", which), 300) + " (" + reason + ")."));
        return lines;
    }

    /** ページを開いたときと、大きさを変えたときに分かること: 渡していない値、中身のはみ出し。 */
    static AiAnswer needs(AiAnswer answer, AiPages.Target page) {
        List<String> names = new ArrayList<>();
        OnGame.await(page.page().unset()).forEach((name, fields) -> names.add(fields.isEmpty() ? name : name + " (a list of objects with " + String.join(", ", fields) + ")"));
        if (!names.isEmpty()) answer.line("Values that the page reads and nobody has set: " + AiTools.cut(String.join(", ", names), 2000) + ".");
        OpenPage.Extent content = OnGame.await(page.page().content());
        int width = page.session().width(), height = page.session().height();
        if (content.width() > width || content.height() > height) answer.line("The content is larger than the page: it needs " + content.width() + " x " + content.height() + ". The user would have to scroll.");
        return answer;
    }
}
