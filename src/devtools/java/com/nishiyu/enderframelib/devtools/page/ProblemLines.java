package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.resource.PageProblem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** ページのエラーを、読む人の言葉の 1 行にする。 */
public final class ProblemLines {
    /** 1 つのページで並べる数。直していけば、残りも出る。 */
    private static final int MOST = 20;

    private ProblemLines() {}

    /** {@code ns:ui/shop.html:12  書いたことの説明  ×3}。 */
    public static MutableComponent line(PageProblem problem) {
        MutableComponent line = Component.empty();
        String at = place(problem);
        if (!at.isEmpty()) line.append(Component.literal(at + "  ").withStyle(ChatFormatting.AQUA));
        line.append(what(problem));
        return problem.count() > 1 ? line.append(Component.literal("  ×" + problem.count()).withStyle(ChatFormatting.GRAY)) : line;
    }

    /** 記録とツールのための、言葉によらない 1 行（{@code ns:ui/shop.html:12 file gone.css}）。 */
    public static String plain(PageProblem problem) {
        return String.join(" ", List.of(place(problem), problem.kind().name().toLowerCase(Locale.ROOT), problem.subject(), problem.detail())).replaceAll(" +", " ").strip();
    }

    /** {@code pages}（ページの ID → エラー）の全て。エラーのあるページが無ければ、無いと言う 1 行。 */
    public static List<Component> all(Map<String, List<PageProblem>> pages) {
        List<Component> lines = new ArrayList<>();
        pages.forEach((id, problems) -> {
            if (!problems.isEmpty()) lines.addAll(page(id, problems));
        });
        return lines.isEmpty() ? List.of(text("none")) : lines;
    }

    /** 見出しの行と、エラーの行（{@link #MOST} まで）。 */
    private static List<Component> page(String id, List<PageProblem> problems) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("page", id, problems.size()).withStyle(ChatFormatting.YELLOW));
        problems.stream().limit(MOST).forEach(p -> lines.add(line(p)));
        if (problems.size() > MOST) lines.add(text("more", problems.size() - MOST).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    /** 直す所（{@code ns:ui/shop.html:12}。分からなければ空）。 */
    public static String place(PageProblem problem) {
        if (problem.file() == null) return problem.line() > 0 ? "HTML:" + problem.line() : "";
        return problem.line() > 0 ? problem.file() + ":" + problem.line() : problem.file();
    }

    /** 何が間違っているか。 */
    public static MutableComponent what(PageProblem problem) {
        String subject = problem.subject(), detail = problem.detail();
        return switch (problem.kind()) {
            case PAGE -> detail.isEmpty() ? text("missing", subject) : text("unsent", subject, detail);
            case FILE -> text("file", subject);
            case IMAGE -> text("image", subject);
            case SCRIPT -> text("script", detail);
            case CODE -> subject.isEmpty() ? text("code.unnamed", detail) : text("code", subject, detail);
            case ACTION -> text("action", subject);
            case VALUE -> text("value", subject, detail);
            case CSS -> switch (detail) {
                case "SELECTOR", "NESTED" -> text("css.selector", subject);
                case "AT_RULE" -> text("css.at_rule", subject);
                case "BROKEN" -> text("css.broken", subject);
                default -> text("css.declaration", subject);
            };
        };
    }

    private static MutableComponent text(String key, Object... values) { return Component.translatable("enderframelib_devtools.problem." + key, values); }
}
