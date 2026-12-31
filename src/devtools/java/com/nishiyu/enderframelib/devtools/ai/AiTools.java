package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.game.GameScreen;
import com.nishiyu.enderframelib.devtools.game.GameState;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.JsonFields;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.PageKey;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import com.nishiyu.enderframelib.devtools.page.PageSources;
import com.nishiyu.enderframelib.devtools.page.Picture;
import com.nishiyu.enderframelib.devtools.page.WindowPicture;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.inspect.BoxEdges;
import io.github.bulixengine.inspect.Declaration;
import io.github.bulixengine.inspect.ElementReport;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * AI のツールの中身（一覧と説明は {@code mcp/tools.json}）。ファイルを書くツールと、任意のコードを動かすツールは作らない。どのツールも、まず今いる所
 * （{@link AiPlace}）を見て、引数を全て読んでから動き、答える前にもう一度、今いる所を見る。
 */
public final class AiTools {
    private static final int MOST_WAIT_MS = 10_000;
    /** 窓の絵の、長い辺の画素の上限。 */
    static final int WINDOW_SIDE = 1600;
    /** ゲームの窓の全体を、{@link AiShots} で呼ぶ名前。 */
    private static final String WINDOW = "";

    private final AiShots shots = new AiShots();
    private final AiPages pages = new AiPages(shots);
    private final AiNews news = new AiNews();
    private final AiSign sign = new AiSign();
    private final AiServerFiles serverFiles = new AiServerFiles();
    private final AiGame game = new AiGame(sign, pages::find, this::onPages);
    private final Supplier<AiPlace> place;
    private final BooleanSupplier playing;

    /** @param playing ページだけでなく、ゲームそのものも操作してよいか（プレイヤーが決める） */
    public AiTools(BooleanSupplier playing) { this(AiPlace::now, playing); }

    AiTools(Supplier<AiPlace> place, BooleanSupplier playing) {
        this.place = place;
        this.playing = playing;
    }

    /** 今したことの印。 */
    public AiSign sign() { return sign; }

    /** ツール {@code tool} を動かす（裏のスレッドで、一度に 1 つ）。失敗も、答えとして返す。 */
    public synchronized JsonObject call(String tool, JsonObject arguments) {
        try {
            stayAway();
            sign.did(arguments.has("selector") ? tool + " " + arguments.get("selector") : arguments.has("name") ? tool + " " + arguments.get("name") : tool);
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

    /** AI が開いたページを全て閉じ、覚えた絵を捨てる。 */
    public synchronized void forget() {
        pages.closeAll();
        game.forget();
        shots.forget();
        news.forget();
    }

    /** ゲームが終わる（Minecraft のスレッドで呼ぶ。ツールの途中でも、待たない）。 */
    void exiting() { game.exiting(); }

    private void stayAway() {
        String refusal = OnGame.call(place).refusal;
        if (refusal != null) throw new PageHands.Missed(refusal);
    }

    private AiAnswer run(String tool, JsonFields f) {
        return switch (tool) {
            case "game" -> {
                f.done();
                allowed();
                yield game.tell(AiAnswer.of(OnGame.call(AiTools::where)));
            }
            case "play" -> {
                JsonArray steps = f.list("steps");
                boolean look = f.yes("picture");
                f.done();
                allowed();
                AiAnswer answer = game.play(steps, this::stayAway);
                game.tell(answer);
                yield look ? window(answer, false) : shown(answer);
            }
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
                AiPages.Target from = choose(page);
                Map<String, String> values = OnGame.await(from.page().values());
                AiAnswer answer = AiAnswer.of(values.isEmpty() ? "The page has no values." : values.size() + " values:");
                values.forEach((key, value) -> answer.line(key + " = " + cut(value, 500)));
                yield news.add(answer, from);
            }
            case "problems" -> {
                String page = f.has("page") ? f.text("page") : null;
                f.done();
                yield problems(page);
            }
            case "times" -> {
                String wanted = page(f);
                boolean reload = !f.has("reload") || f.yes("reload");
                int ms = f.has("ms") ? f.whole("ms", 0, MOST_WAIT_MS) : 1000;
                f.done();
                AiPages.Target page = choose(wanted);
                yield news.add(AiTimes.measure(page, reload, ms), page);
            }
            case "click" -> {
                String selector = f.text("selector"), button = f.has("button") ? f.text("button") : "left";
                if (!button.equals("left") && !button.equals("right")) throw new JsonParseException("\"button\" is \"left\" or \"right\"");
                yield use(f, "Clicked " + selector + ".", hands -> clicked(tool, hands, selector, button.equals("right") ? MouseButton.RIGHT : MouseButton.LEFT));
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
                    if (into != null) clicked(tool, hands, into, MouseButton.LEFT);
                    hands.type(text);
                });
            }
            case "key" -> {
                PageKey key = AiGame.key(f.text("key"));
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

    // ------------------------------------------------------------------ ページ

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
        return "Minecraft " + SharedConstants.getCurrentVersion().getName() + ", " + GameState.window() + ", " + (mc.level == null ? "not in a world" : "in a world");
    }

    private AiAnswer open(JsonFields f) {
        String name = f.text("name");
        int width = f.has("width") ? f.whole("width", 1, 4096) : 400, height = f.has("height") ? f.whole("height", 1, 4096) : 300;
        Map<String, Object> values = f.has("values") ? f.values("values") : Map.of();
        boolean show = f.yes("show"), look = !f.has("picture") || f.yes("picture");
        f.done();
        if (!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new PageHands.Missed("\"name\" is <mod>:<name>, such as mymod:shop");
        AiPages.Target page = pages.open(name, width, height, values, Map.of("@lang", language(), "@fps", "60"), show);
        news.opened(page.id());
        AiAnswer answer = AiAnswer.of("Opened " + page.id() + ", " + page.session().width() + " x " + page.session().height() + ".");
        PageSources.of(page.page()).forEach((file, at) -> answer.line("File " + file + (at == null ? "" : ": " + at)));
        news.add(AiNews.needs(answer, page), page);
        return look ? look(answer, page, null, 0, false) : answer;
    }

    private static String language() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? "en_us" : mc.getLanguageManager().getSelected();
    }

    private AiAnswer change(JsonFields f) {
        String wanted = page(f);
        Map<String, Object> values = f.has("values") ? f.changes("values") : Map.of();
        int width = f.has("width") ? f.whole("width", 1, 4096) : 0, height = f.has("height") ? f.whole("height", 1, 4096) : 0;
        boolean look = f.yes("picture");
        f.done();
        AiPages.Target page = choose(pages.mine(wanted).id());
        OnGame.run(() -> values.forEach(page.opened().page::set));
        if (width + height == 0) return after(AiAnswer.of("Changed " + page.id() + "."), page, look);
        AiPages.Target resized = pages.resize(page, width > 0 ? width : page.session().width(), height > 0 ? height : page.session().height());
        resized.hands().settle();
        return after(AiNews.needs(AiAnswer.of("Changed " + resized.id() + ", now " + resized.session().width() + " x " + resized.session().height() + "."), resized), resized, look);
    }

    // ------------------------------------------------------------------ 使う

    /** ページを選ぶ。使っているファイルが直されていれば、見張りの回を待たずに読み直してから渡す。 */
    private AiPages.Target choose(@Nullable String wanted) {
        AiPages.Target page = pages.find(wanted);
        if (readFilesAgain()) all().forEach(each -> each.hands().settle()); // 変化は 1 度しか答えが返らないので、全てのページに出しておく
        return page;
    }

    private boolean readFilesAgain() {
        boolean sent = serverFiles.readAgain();
        return OnGame.call(() -> {
            Minecraft mc = Minecraft.getInstance();
            return PageRefresh.refresh(mc == null ? null : mc.screen);
        }) || sent;
    }

    /** AI が開いたページと、画面に出ているページ。 */
    private List<AiPages.Target> all() {
        List<AiPages.Target> all = new ArrayList<>();
        for (String mine : List.copyOf(pages.opened().keySet())) all.add(pages.find(mine));
        for (OpenPage page : OpenPage.all()) if (page.summary().shown() && !pages.opened().containsKey(page.session().sessionId())) all.add(pages.find(page.session().sessionId()));
        return all;
    }

    private AiAnswer use(JsonFields f, String done, Consumer<PageHands> work) {
        String wanted = page(f);
        boolean look = f.yes("picture");
        f.done();
        AiPages.Target page = choose(wanted);
        work.accept(page.hands());
        return after(AiAnswer.of(done), page, look);
    }

    /** 押して、押した所を、見ている人に見せる。 */
    private void clicked(String tool, PageHands hands, String selector, MouseButton button) {
        PageHands.Spot at = hands.click(selector, button);
        double[] place = OnGame.call(() -> GameScreen.place(hands.page(), at.x(), at.y()));
        if (place != null) sign.did(tool + " " + selector, place[0], place[1]);
    }

    /** 何かをした後の答え。{@code look} なら、動きが止まってから撮った絵も。 */
    private AiAnswer after(AiAnswer answer, AiPages.Target page, boolean look) {
        if (look) page.hands().settle();
        else page.hands().clock().frame();
        news.add(answer, page);
        return look ? look(answer, page, null, 0, false) : answer;
    }

    private AiAnswer problems(@Nullable String id) {
        List<AiPages.Target> asked = id == null ? all() : List.of(choose(id));
        if (id == null && readFilesAgain()) asked.forEach(page -> page.hands().settle());
        AiAnswer answer = new AiAnswer();
        int count = 0;
        for (AiPages.Target page : asked) {
            List<String> wrong = news.problems(page);
            if (wrong.isEmpty()) continue;
            count += wrong.size();
            answer.line(page.id() + ":");
            wrong.forEach(p -> answer.line("  " + p));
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
        if (window) return window(new AiAnswer(), compare);
        AiPages.Target page = choose(wanted);
        page.hands().settle();
        return news.add(look(new AiAnswer(), page, selector, scale, compare), page);
    }

    private AiAnswer window(AiAnswer answer, boolean compare) {
        if (readFilesAgain()) all().forEach(page -> page.hands().settle());
        Picture now = OnGame.await(OnGame.call(WindowPicture::take)).within(WINDOW_SIDE);
        answer.line("The game window, " + now.width() + " x " + now.height() + " pixels.").picture(now.on(0xFF808080));
        AiShots.Shot last = shots.last(WINDOW);
        shots.taken(WINDOW, now, 1);
        if (compare) changes(answer, last, now, null, true);
        return shown(answer);
    }

    /**
     * 今のページの絵と、前の姿（{@link AiShots}）から変わった所。
     *
     * @param selector この要素の所だけ（null なら全体）
     * @param scale    1 CSS px の画素の数（0 なら、上限に収まる 1 以下）
     * @param marked   変わった所を赤くした絵も
     */
    private AiAnswer look(AiAnswer answer, AiPages.Target page, @Nullable String selector, double scale, boolean marked) {
        int most = Math.max(page.session().width(), page.session().height());
        float used = scale > 0 ? (float) scale : AiShots.fitting(page.session());
        if (most * used > AiShots.MOST_SIDE) throw new PageHands.Missed("The picture would be larger than " + AiShots.MOST_SIDE + " pixels. Use a scale of " + Math.floor(100.0 * AiShots.MOST_SIDE / most) / 100 + " or less.");
        Picture whole = page.hands().picture(used);
        PageNode.Box box = selector == null ? null : box(page, selector);
        Picture part = part(whole, box, used);
        if (part == null) throw new PageHands.Missed(selector + " is outside the part of the page that is visible. \"scroll\" to it first.");
        answer.line("Picture of " + page.id() + (selector == null ? "" : ", " + selector) + ": " + part.width() + " x " + part.height() + " pixels, " + n(used) + " per CSS pixel.").picture(part.on(0xFF808080));
        AiShots.Shot last = shots.last(page.id());
        shots.taken(page.id(), whole, used);
        Picture same = last == null || last.density() == used ? whole : page.hands().picture(last.density()); // 前と同じ細かさで比べる
        return changes(answer, last, same, box, marked);
    }

    /** 出ているページの分の、知らせること。 */
    private AiAnswer shown(AiAnswer answer) {
        out().forEach(page -> news.add(answer, page));
        return answer;
    }

    /** 画面かワールドに出ているページ。 */
    private List<AiPages.Target> out() { return all().stream().filter(page -> page.page().summary().shown()).toList(); }

    private boolean onPages(String text) { return out().stream().anyMatch(page -> page.hands().text("body").contains(text)); }

    private void allowed() {
        if (!playing.getAsBoolean()) throw new PageHands.Missed("The user has allowed only the tools for pages. To let you use the game itself, they type /ef dev ai on game in the chat.");
    }

    static PageNode.Box box(AiPages.Target page, String selector) {
        PageNode node = OnGame.await(page.page().tree(page.hands().at(selector), PageNode.Limits.ONE)).orElse(null);
        if (node == null || node.box() == null) throw new PageHands.Missed(selector + " is not shown");
        return node.box();
    }

    private static @Nullable Picture part(Picture whole, @Nullable PageNode.Box box, float density) {
        return box == null ? whole : whole.part((int) Math.floor(box.x() * density), (int) Math.floor(box.y() * density), (int) Math.ceil(box.width() * density), (int) Math.ceil(box.height() * density));
    }

    /** 前の姿 {@code last} から変わった所を、ページの CSS px で言う（{@code box} の中だけ。null なら全体）。 */
    private static AiAnswer changes(AiAnswer answer, AiShots.@Nullable Shot last, Picture now, @Nullable PageNode.Box box, boolean marked) {
        if (last == null) return marked ? answer.line("There is no earlier picture to compare with.") : answer;
        String since = last.edited() ? " since its files were edited" : " since the last picture";
        if (last.picture().width() != now.width() || last.picture().height() != now.height()) return answer.line("The size changed" + since + ", so what else changed is not known.");
        Picture was = part(last.picture(), box, last.density()), is = part(now, box, last.density());
        Picture.Difference d = is.from(was, 2);
        if (d == null) return answer.line("Nothing changed" + (box == null || now.from(last.picture(), 2) == null ? "" : " here, but something outside did,") + since + ".");
        double left = box == null ? 0 : Math.max(0, box.x()), top = box == null ? 0 : Math.max(0, box.y());
        answer.line("Changed" + since + ": " + n(left + d.x() / last.density()) + "," + n(top + d.y() / last.density()) + " " + n(d.width() / last.density()) + "×" + n(d.height() / last.density()) + " in CSS pixels of the page (" + d.pixels() + " pixels).");
        return marked ? answer.picture(d.marked()) : answer;
    }

    private AiAnswer tree(JsonFields f) {
        String wanted = page(f), selector = f.has("selector") ? f.text("selector") : "html";
        int depth = f.has("depth") ? f.whole("depth", 0, 100) : 12, elements = f.has("elements") ? f.whole("elements", 1, 1000) : 200;
        f.done();
        AiPages.Target page = choose(wanted);
        PageNode top = OnGame.await(page.page().tree(page.hands().at(selector), new PageNode.Limits(elements, depth, 200))).orElseThrow(() -> new PageHands.Missed(selector + " is gone"));
        AiAnswer answer = new AiAnswer();
        outline(top, "", answer);
        return news.add(answer, page);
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
        AiPages.Target page = choose(wanted);
        List<PageNode> found = OnGame.await(page.page().find(selector, text, most));
        AiAnswer answer = AiAnswer.of(found.isEmpty() ? "No element matches." : found.size() + (found.size() == most ? " elements (there may be more):" : found.size() == 1 ? " element:" : " elements:"));
        found.forEach(node -> answer.line(line(node)));
        return news.add(answer, page);
    }

    private AiAnswer inspect(JsonFields f) {
        String wanted = page(f), selector = f.has("selector") ? f.text("selector") : null;
        double x = f.has("x") ? f.number("x") : -1, y = f.has("y") ? f.number("y") : -1;
        f.done();
        if (selector == null && (x < 0 || y < 0)) throw new JsonParseException("give a \"selector\", or \"x\" and \"y\"");
        AiPages.Target page = choose(wanted);
        ElementHandle at = selector != null ? page.hands().at(selector) : page.hands().at(x, y);
        ElementFacts facts = OnGame.await(page.page().facts(at)).orElseThrow(() -> new PageHands.Missed("The element is gone"));
        AiAnswer answer = AiAnswer.of(line(facts.node()));
        if (facts.value() != null) answer.line("value: \"" + cut(facts.value(), 500) + "\"");
        ElementReport report = facts.report();
        if (report == null) return news.add(answer.line("It has no box (display: none), so no rules are listed."), page);
        answer.line("margin " + edges(report.margin()) + ", border " + edges(report.border()) + ", padding " + edges(report.padding()) + " (top right bottom left)");
        answer.line("Computed: " + facts.computed().entrySet().stream().map(e -> e.getKey() + ": " + cut(e.getValue(), 200)).collect(Collectors.joining("; ")));
        PageCheck files = news.check(page);
        List<MatchedRule> rules = report.rules();
        answer.line("Rules, the strongest first:");
        for (int i = rules.size() - 1; i >= 0; i--) {
            MatchedRule rule = rules.get(i);
            int number = i;
            String text = rule.declarations().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(d -> {
                Declaration won = report.declarations().get(d.getKey());
                return d.getKey() + ": " + cut(d.getValue(), 200) + (won != null && won.rule() == number ? "" : " (overridden)");
            }).collect(Collectors.joining("; "));
            answer.line("  " + where(rule, files) + " { " + text + " }" + (rule.important() ? " !important" : ""));
        }
        facts.inherited().forEach((name, from) -> answer.line("Inherited " + name + ": " + from.value() + " from " + from.from() + ", " + where(from.rule(), files)));
        return news.add(answer, page);
    }

    /** 規則のセレクターと、書いてある所。 */
    private static String where(MatchedRule rule, PageCheck files) {
        if (rule.origin() == MatchedRule.Origin.USER_AGENT) return "browser default";
        String at = files.place(rule);
        return rule.selector() == null ? at.isEmpty() ? "attributes" : at : rule.selector() + (at.isEmpty() ? "" : "  " + at);
    }

    private static String edges(BoxEdges e) { return n(e.top()) + " " + n(e.right()) + " " + n(e.bottom()) + " " + n(e.left()); }

    static String n(double value) { return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value); }

    static String cut(String text, int most) { return text.length() <= most ? text : text.substring(0, most) + "…"; }
}
