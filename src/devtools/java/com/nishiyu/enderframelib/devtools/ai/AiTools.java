package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.JsonFields;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.PageKey;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import com.nishiyu.enderframelib.devtools.page.Picture;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.devtools.page.WindowPicture;
import com.nishiyu.enderframelib.resource.PageProblem;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.inspect.BoxEdges;
import io.github.bulixengine.inspect.Declaration;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * AI の道具の中身（一覧と説明は {@code mcp/tools.json}）。ファイルを書く道具と、任意のコードを動かす道具は作らない。どの道具も、まず今いる所
 * （{@link AiPlace}）を見て、引数を全て読んでから動き、答える前にもう一度、今いる所を見る。
 */
public final class AiTools {
    private static final int MOST_WAIT_MS = 10_000, MOST_SIDE = 2048, WINDOW_SIDE = 1600;

    private final AiPages pages = new AiPages();
    /** 前に撮った絵（頁・切り取った所ごと。比べる分）。 */
    private final Map<String, Picture> before = new HashMap<>();
    private final Supplier<AiPlace> place;

    public AiTools() { this(AiPlace::now); }

    AiTools(Supplier<AiPlace> place) { this.place = place; }

    /** 道具 {@code tool} を動かす（裏のスレッドで、一度に 1 つ）。失敗も、答えとして返す。 */
    public synchronized JsonObject call(String tool, JsonObject arguments) {
        try {
            stayAway();
            AiAnswer answer = run(tool, new JsonFields(tool, arguments));
            stayAway(); // 動いている間に、サーバーに入ったかもしれない
            return answer.json();
        } catch (PageHands.Missed | JsonParseException e) {
            return AiAnswer.wrong(e.getMessage()).json();
        } catch (RuntimeException e) {
            DevTools.LOGGER.error("the AI tool {} failed", tool, e);
            return AiAnswer.wrong("The tool failed inside the game: " + e + ". The log of the game has the details.").json();
        }
    }

    /** AI が開いた頁を全て閉じ、覚えた絵を捨てる。 */
    public synchronized void forget() {
        pages.closeAll();
        before.clear();
    }

    private void stayAway() {
        String refusal = OnGame.call(place).refusal;
        if (refusal != null) throw new PageHands.Missed(refusal);
    }

    private AiAnswer run(String tool, JsonFields f) {
        return switch (tool) {
            case "pages" -> {
                f.done();
                yield list();
            }
            case "open" -> open(f);
            case "close" -> {
                String page = page(f);
                f.done();
                String id = pages.mine(page).id();
                pages.close(id);
                yield AiAnswer.of("Closed " + id + ".");
            }
            case "change" -> change(f);
            case "picture" -> picture(f);
            case "tree" -> tree(f);
            case "find" -> find(f);
            case "inspect" -> inspect(f);
            case "values" -> {
                String page = page(f);
                f.done();
                Map<String, String> values = OnGame.await(choose(page).page().values());
                AiAnswer answer = AiAnswer.of(values.isEmpty() ? "The page has no values." : values.size() + " values:");
                values.forEach((key, value) -> answer.line(key + " = " + cut(value, 500)));
                yield answer;
            }
            case "problems" -> {
                String page = f.has("page") ? f.text("page") : null;
                f.done();
                yield problems(page);
            }
            case "click" -> {
                String selector = f.text("selector"), button = f.has("button") ? f.text("button") : "left";
                if (!button.equals("left") && !button.equals("right")) throw new JsonParseException("\"button\" is \"left\" or \"right\"");
                yield use(f, "Clicked " + selector + ".", hands -> hands.click(selector, button.equals("right") ? MouseButton.RIGHT : MouseButton.LEFT));
            }
            case "hover" -> {
                String selector = f.text("selector");
                yield use(f, "The mouse is on " + selector + ".", hands -> {
                    if (hands.clock() instanceof PageClock.Live) throw new PageHands.Missed("This page is in the game, where the mouse of the user decides what is hovered. \"open\" your own copy, without \"show\".");
                    hands.hover(selector);
                });
            }
            case "type" -> {
                String text = f.text("text"), into = f.has("into") ? f.text("into") : null;
                if (text.length() > 10_000) throw new JsonParseException("\"text\" is longer than 10000 characters");
                yield use(f, "Typed " + text.length() + " characters.", hands -> {
                    if (into != null) hands.click(into);
                    hands.type(text);
                });
            }
            case "key" -> {
                PageKey key;
                try {
                    key = PageKey.of(f.text("key"));
                } catch (IllegalArgumentException e) {
                    throw new JsonParseException(e.getMessage());
                }
                yield use(f, "Pressed " + f.text("key") + ".", hands -> hands.key(key));
            }
            case "scroll" -> {
                String selector = f.text("selector");
                double by = f.number("by");
                yield use(f, "Scrolled " + selector + ".", hands -> hands.scroll(selector, by));
            }
            case "wait" -> {
                int ms = f.has("ms") ? f.whole("ms", 0, MOST_WAIT_MS) : 0;
                String selector = f.has("selector") ? f.text("selector") : null;
                yield use(f, selector == null ? "Waited " + ms + " ms." : selector + " is there.", hands -> {
                    hands.clock().pass(ms);
                    if (selector != null) hands.waitFor(selector, MOST_WAIT_MS);
                });
            }
            default -> throw new PageHands.Missed("The game does not have the tool " + tool + ". It may run another version of DevTools.");
        };
    }

    // ------------------------------------------------------------------ 頁

    private static @Nullable String page(JsonFields f) { return f.has("page") ? f.text("page") : null; }

    private AiAnswer list() {
        AiAnswer answer = AiAnswer.of(OnGame.call(AiTools::where));
        Map<String, AiPages.Opened> mine = pages.opened();
        List<OpenPage> all = OpenPage.all();
        if (mine.isEmpty() && all.isEmpty()) return answer.line("No page is open.");
        mine.forEach((id, o) -> answer.line(id + "  " + o.session.width() + " x " + o.session.height() + "  opened by you, " + (o.shown ? "on the screen" : "not shown to the user")));
        for (OpenPage page : all) {
            OpenPage.Summary s = page.summary();
            if (!mine.containsKey(s.id())) answer.line(s.id() + "  " + s.width() + " x " + s.height() + "  " + s.kind().name().toLowerCase(Locale.ROOT) + (s.shown() ? ", on the screen" : ", hidden"));
        }
        return answer;
    }

    private static String where() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return "No game";
        return "Minecraft " + SharedConstants.getCurrentVersion().getName() + ", window " + mc.getWindow().getWidth() + " x " + mc.getWindow().getHeight() + ", " + (mc.level == null ? "not in a world" : "in a world");
    }

    private AiAnswer open(JsonFields f) {
        String name = f.text("name");
        int width = f.has("width") ? f.whole("width", 1, 4096) : 400, height = f.has("height") ? f.whole("height", 1, 4096) : 300;
        Map<String, Object> values = f.has("values") ? f.values("values") : Map.of();
        boolean show = f.yes("show");
        f.done();
        if (!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new PageHands.Missed("\"name\" is <mod>:<name>, such as mymod:shop");
        AiPages.Target page = pages.open(name, width, height, values, Map.of("@lang", language(), "@fps", "60"), show);
        return happened(AiAnswer.of("Opened " + page.id() + ", " + page.session().width() + " x " + page.session().height() + "."), page, true);
    }

    private static String language() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? "en_us" : mc.getLanguageManager().getSelected();
    }

    private AiAnswer change(JsonFields f) {
        String wanted = page(f);
        Map<String, Object> values = f.has("values") ? f.changes("values") : Map.of();
        int width = f.has("width") ? f.whole("width", 1, 4096) : 0, height = f.has("height") ? f.whole("height", 1, 4096) : 0;
        f.done();
        AiPages.Target page = pages.mine(wanted);
        if (width + height > 0 && page.opened().shown) throw new PageHands.Missed("A page on the screen keeps its size. Open it again with the new size.");
        OnGame.run(() -> {
            values.forEach(page.opened().page::set);
            if (width + height > 0) page.session().resize(width > 0 ? width : page.session().width(), height > 0 ? height : page.session().height(), 1);
        });
        page.hands().clock().frame();
        return happened(AiAnswer.of("Changed " + page.id() + "."), page, false);
    }

    // ------------------------------------------------------------------ 使う

    /** 頁を選ぶ。使っているファイルが直されていれば、見張りの回を待たずに読み直してから渡す。 */
    private AiPages.Target choose(@Nullable String wanted) {
        AiPages.Target page = pages.find(wanted);
        if (readFilesAgain()) all().forEach(each -> each.hands().settle()); // 変化は 1 度しか答えが返らないので、全ての頁に出しておく
        return page;
    }

    private static boolean readFilesAgain() {
        return OnGame.call(() -> {
            Minecraft mc = Minecraft.getInstance();
            return PageRefresh.refresh(mc == null ? null : mc.screen);
        });
    }

    /** AI が開いた頁と、画面に出ている頁。 */
    private List<AiPages.Target> all() {
        List<AiPages.Target> all = new ArrayList<>();
        for (String mine : List.copyOf(pages.opened().keySet())) all.add(pages.find(mine));
        for (OpenPage page : OpenPage.all()) if (page.summary().shown() && !pages.opened().containsKey(page.session().sessionId())) all.add(pages.find(page.session().sessionId()));
        return all;
    }

    private AiAnswer use(JsonFields f, String done, Consumer<PageHands> work) {
        String wanted = page(f);
        f.done();
        AiPages.Target page = choose(wanted);
        work.accept(page.hands());
        page.hands().clock().frame();
        return happened(AiAnswer.of(done), page, false);
    }

    /** 頁が送った動作と、起きた間違い。{@code all} なら、CSS のファイルまで読んで調べる。 */
    private static AiAnswer happened(AiAnswer answer, AiPages.Target page, boolean all) {
        if (page.opened() != null) {
            for (OwnPage.Action a = page.opened().sent.poll(); a != null; a = page.opened().sent.poll()) answer.line("The page sent the action " + a.name() + (a.value().isEmpty() ? "" : " with \"" + cut(a.value(), 500) + "\"") + ".");
        }
        List<PageProblem> wrong = all ? OnGame.await(page.page().check()).with(page.page().happened()) : page.page().happened();
        if (!wrong.isEmpty()) answer.line(all ? "Problems:" : wrong.size() + " problems on the page. See \"problems\".");
        if (all) wrong.stream().limit(50).forEach(p -> answer.line("  " + ProblemLines.plain(p)));
        return answer;
    }

    private AiAnswer problems(@Nullable String id) {
        List<AiPages.Target> asked;
        if (id != null) asked = List.of(choose(id));
        else {
            asked = all();
            if (readFilesAgain()) asked.forEach(page -> page.hands().settle());
        }
        AiAnswer answer = new AiAnswer();
        int count = 0;
        for (AiPages.Target page : asked) {
            List<PageProblem> wrong = OnGame.await(page.page().check()).with(page.page().happened());
            if (wrong.isEmpty()) continue;
            count += wrong.size();
            answer.line(page.id() + ":");
            wrong.stream().limit(100).forEach(p -> answer.line("  " + ProblemLines.plain(p)));
        }
        return count == 0 ? AiAnswer.of(asked.isEmpty() ? "No page is open." : "No problems in " + asked.size() + (asked.size() == 1 ? " page." : " pages.")) : answer;
    }

    // ------------------------------------------------------------------ 見る

    private AiAnswer picture(JsonFields f) {
        String wanted = page(f), selector = f.has("selector") ? f.text("selector") : null;
        boolean window = f.yes("window"), compare = f.yes("compare");
        double scale = f.has("scale") ? f.number("scale") : 0;
        f.done();
        if (f.has("scale") && !(scale >= 0.25 && scale <= 8)) throw new JsonParseException("\"scale\" is a number from 0.25 to 8");
        if (window && (wanted != null || selector != null || scale > 0)) throw new JsonParseException("with \"window\", leave out \"page\", \"selector\" and \"scale\"");
        if (window) {
            if (readFilesAgain()) all().forEach(page -> page.hands().settle());
            return compared(AiAnswer.of("The game window."), "", OnGame.await(OnGame.call(WindowPicture::take)).within(WINDOW_SIDE), compare);
        }
        AiPages.Target page = choose(wanted);
        page.hands().settle();
        int most = Math.max(page.session().width(), page.session().height());
        float used = (float) (scale > 0 ? scale : Math.min(1, (double) MOST_SIDE / most));
        if (most * used > MOST_SIDE) throw new PageHands.Missed("The picture would be larger than " + MOST_SIDE + " pixels. Use a scale of " + Math.floor(100.0 * MOST_SIDE / most) / 100 + " or less.");
        Picture whole = page.hands().picture(used);
        PageNode.Box box = selector == null ? null : box(page, selector);
        Picture part = box == null ? whole : whole.part((int) Math.floor(box.x() * used), (int) Math.floor(box.y() * used), (int) Math.ceil(box.width() * used), (int) Math.ceil(box.height() * used));
        if (part == null) throw new PageHands.Missed(selector + " is outside the part of the page that is visible. \"scroll\" or \"hover\" it first.");
        AiAnswer answer = AiAnswer.of(page.id() + (selector == null ? "" : ", " + selector) + ", " + part.width() + " x " + part.height() + " pixels, " + used + " per CSS pixel.");
        return happened(compared(answer, page.id() + " " + selector, part, compare), page, false);
    }

    private static PageNode.Box box(AiPages.Target page, String selector) {
        PageNode node = OnGame.await(page.page().tree(page.hands().at(selector), PageNode.Limits.ONE)).orElse(null);
        if (node == null || node.box() == null) throw new PageHands.Missed(selector + " is not shown");
        return node.box();
    }

    private AiAnswer compared(AiAnswer answer, String key, Picture taken, boolean compare) {
        Picture last = before.put(key, taken);
        if (before.size() > 20) before.keySet().removeIf(k -> !k.equals(key));
        answer.picture(taken.on(0xFF808080));
        if (!compare) return answer;
        if (last == null) return answer.line("There is no earlier picture to compare with.");
        if (last.width() != taken.width() || last.height() != taken.height()) return answer.line("The last picture was " + last.width() + " x " + last.height() + ", so it cannot be compared.");
        Picture.Difference d = taken.from(last, 2);
        if (d == null) return answer.line("Nothing changed since the last picture.");
        return answer.line(d.pixels() + " pixels differ from the last picture, in " + d.width() + " x " + d.height() + " at (" + d.x() + ", " + d.y() + ").").picture(d.marked());
    }

    private AiAnswer tree(JsonFields f) {
        String wanted = page(f), selector = f.has("selector") ? f.text("selector") : "html";
        int depth = f.has("depth") ? f.whole("depth", 0, 100) : 12, elements = f.has("elements") ? f.whole("elements", 1, 1000) : 200;
        f.done();
        AiPages.Target page = choose(wanted);
        PageNode top = OnGame.await(page.page().tree(page.hands().at(selector), new PageNode.Limits(elements, depth, 200))).orElseThrow(() -> new PageHands.Missed(selector + " is gone"));
        AiAnswer answer = new AiAnswer();
        outline(top, "", answer);
        return answer;
    }

    private static void outline(PageNode node, String indent, AiAnswer answer) {
        answer.line(indent + line(node));
        for (PageNode child : node.children()) outline(child, indent + "  ", answer);
        if (node.left() > 0) answer.line(indent + "  … " + node.left() + " more elements");
    }

    /** {@code button#buy.big onclick="buy" "Buy" 10,20 80×30}。 */
    private static String line(PageNode node) {
        StringBuilder line = new StringBuilder(node.selector());
        node.attributes().forEach((name, value) -> { if (!name.equals("id") && !name.equals("class")) line.append(' ').append(name).append(value == null || value.isEmpty() ? "" : "=\"" + value + "\""); });
        if (!node.text().isEmpty()) line.append(" \"").append(node.text()).append('"');
        PageNode.Box b = node.box();
        return line.append(b == null ? "  no box" : "  " + n(b.x()) + "," + n(b.y()) + " " + n(b.width()) + "×" + n(b.height())).toString();
    }

    private AiAnswer find(JsonFields f) {
        String wanted = page(f), selector = f.has("selector") ? f.text("selector") : "*", text = f.has("text") ? f.text("text") : "";
        int most = f.has("most") ? f.whole("most", 1, 200) : 20;
        f.done();
        if (selector.equals("*") && text.isEmpty()) throw new JsonParseException("find: give a \"selector\", a \"text\", or both");
        List<PageNode> found = OnGame.await(choose(wanted).page().find(selector, text, most));
        AiAnswer answer = AiAnswer.of(found.isEmpty() ? "No element matches." : found.size() + (found.size() == most ? " elements (there may be more):" : found.size() == 1 ? " element:" : " elements:"));
        found.forEach(node -> answer.line(line(node)));
        return answer;
    }

    private AiAnswer inspect(JsonFields f) {
        String wanted = page(f), selector = f.text("selector");
        f.done();
        AiPages.Target page = choose(wanted);
        ElementFacts facts = OnGame.await(page.page().facts(page.hands().at(selector))).orElseThrow(() -> new PageHands.Missed(selector + " is gone"));
        AiAnswer answer = AiAnswer.of(line(facts.node()));
        if (facts.value() != null) answer.line("value: \"" + cut(facts.value(), 500) + "\"");
        ElementReport report = facts.report();
        if (report == null) return answer.line("It has no box (display: none), so no rules are listed.");
        answer.line("margin " + edges(report.margin()) + ", border " + edges(report.border()) + ", padding " + edges(report.padding()) + " (top right bottom left)");
        Map<String, String> wins = new LinkedHashMap<>();
        report.declarations().forEach((name, d) -> wins.put(name, won(d, report.rules())));
        answer.line("Declarations that win:");
        wins.forEach((name, value) -> answer.line("  " + name + ": " + value));
        answer.line("Matching rules, weakest first:");
        for (MatchedRule rule : report.rules()) answer.line("  " + rule.selector() + (rule.important() ? " !important" : "") + " { " + String.join(" ", rule.declarations().entrySet().stream().map(e -> e.getKey() + ": " + e.getValue() + ";").toList()) + " }");
        return answer;
    }

    private static String won(Declaration d, List<MatchedRule> rules) { return d.value() + (d.rule() >= 0 && d.rule() < rules.size() ? "   from " + rules.get(d.rule()).selector() : ""); }

    private static String edges(BoxEdges e) { return n(e.top()) + " " + n(e.right()) + " " + n(e.bottom()) + " " + n(e.left()); }

    private static String n(double value) { return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value); }

    private static String cut(String text, int most) { return text.length() <= most ? text : text.substring(0, most) + "…"; }
}
