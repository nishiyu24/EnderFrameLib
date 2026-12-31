package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.nishiyu.enderframelib.devtools.game.GameHands;
import com.nishiyu.enderframelib.devtools.game.GameScreen;
import com.nishiyu.enderframelib.devtools.game.GameSettings;
import com.nishiyu.enderframelib.devtools.game.GameState;
import com.nishiyu.enderframelib.devtools.page.JsonFields;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.PageKey;
import com.nishiyu.enderframelib.devtools.page.PageNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** ゲームそのもののツール（{@code game} と {@code play}。EF13-14）。手順は、全て読んでから、順に動かす。 */
final class AiGame {
    private static final int MOST_STEPS = 50, MOST_WAIT_MS = 30_000, MOST_TIMES = 100;
    /** 1 つの手順に、このうちの 1 つを書く。 */
    static final List<String> ACTIONS = List.of("press", "at", "slot", "type", "key", "scroll", "control", "look", "command", "until", "screen", "wait", "world", "set", "reload");

    /** ページが、開いている画面でないときの、ほかの押し方（セレクターと、ページの ID）。 */
    private static final String OTHERWISE = "For a page on blocks in the world, use {\"look\": \"%1$s\", \"page\": \"%2$s\"} and then {\"control\": \"attack\"}. For a HUD, or a page in a part of a screen, use the tool \"click\".";

    /** 手順 1 つ。{@code does} は、したことに添える文（無ければ空）を返す。 */
    private record Step(String says, Function<GameHands, String> does) {}

    /**
     * 押す所: 窓の絵の点か、開いている画面のページの要素。
     *
     * @param selector 点なら null
     * @param find     GUI の座標（要素は、聞くたびに探し直し、見えていなければ送って見せる）
     */
    private record Place(@Nullable String selector, String says, Supplier<double[]> find) {}

    private final GameState state = new GameState();
    private final GameSettings settings = new GameSettings();
    private final AiSign sign;
    private final Function<String, AiPages.Target> pages;
    private final Predicate<String> onPages;

    /** @param onPages 出ているページに、その文があるか */
    AiGame(AiSign sign, Function<String, AiPages.Target> pages, Predicate<String> onPages) {
        this.sign = sign;
        this.pages = pages;
        this.onPages = onPages;
    }

    void forget() { if (Minecraft.getInstance() != null) OnGame.run(() -> settings.restore(true)); }

    /** ゲームが終わる。変えた設定の値だけを戻す。Minecraft のスレッドで呼ぶ。 */
    void exiting() { settings.restore(false); }

    /** 今の様子と、新しいチャットの行。 */
    AiAnswer tell(AiAnswer answer) {
        if (OnGame.call(Minecraft::getInstance) == null) return answer.line("No game.");
        OnGame.call(() -> state.lines(GameHands.unit(AiTools.WINDOW_SIDE))).forEach(answer::line);
        List<String> chat = OnGame.call(state::chat);
        if (!chat.isEmpty()) answer.line("New lines in the chat:");
        chat.forEach(line -> answer.line("  " + AiTools.cut(line, 1000)));
        return answer;
    }

    /** 手順 {@code steps} を順に動かす。1 つできなければ、そこで止まる。{@code before} は、手順の前ごとに、いてよい所かを見る。 */
    AiAnswer play(JsonArray steps, Runnable before) {
        if (steps.isEmpty() || steps.size() > MOST_STEPS) throw new JsonParseException("\"steps\" is a list of 1 to " + MOST_STEPS + " steps");
        List<Step> all = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) all.add(read(steps.get(i), "step " + (i + 1)));
        if (OnGame.call(Minecraft::getInstance) == null) throw new PageHands.Missed("There is no game");
        GameHands hands = new GameHands(settings, onPages);
        AiAnswer answer = new AiAnswer();
        for (int i = 0; i < all.size(); i++) {
            Step step = all.get(i);
            try {
                before.run();
                sign.did(step.says);
                String more = step.does.apply(hands);
                answer.line((i + 1) + ". " + step.says + (more.isEmpty() ? "" : ". " + more));
            } catch (PageHands.Missed e) {
                before.run(); // いてよい所でなくなったのなら、様子も渡さない
                answer.failed().line((i + 1) + ". " + step.says + "  FAILED: " + e.getMessage());
                if (i + 1 < all.size()) answer.line("The steps after it were not done.");
                break;
            }
        }
        return answer;
    }

    private Step read(JsonElement written, String where) {
        if (!(written instanceof JsonObject object)) throw new JsonParseException(where + " is { … }");
        JsonFields f = new JsonFields(where, object);
        List<String> found = ACTIONS.stream().filter(f::has).toList();
        if (found.size() != 1) throw new JsonParseException(where + " needs exactly one of: " + String.join(", ", ACTIONS));
        Step step = step(found.getFirst(), f);
        f.done();
        return step;
    }

    private Step step(String action, JsonFields f) {
        return switch (action) {
            case "press" -> {
                String text = f.text("press");
                int nth = f.has("nth") ? f.whole("nth", 1, 1000) : 0;
                boolean right = right(f);
                yield repeated("press \"" + text + "\"", times(f), hands -> {
                    double[] at = hands.press(text, nth, right);
                    sign.did("press \"" + text + "\"", at[0], at[1]);
                });
            }
            case "at" -> at(f);
            case "slot" -> {
                int slot = f.whole("slot", 0, 1000), to = f.has("to") ? f.whole("to", 0, 1000) : -1;
                boolean right = right(f), shift = f.yes("shift");
                if (to >= 0 && shift) throw new JsonParseException(f.where() + ": \"to\" and \"shift\" do not go together");
                yield does((shift ? "Shift+click" : "click") + " slot " + slot + (to < 0 ? "" : ", then slot " + to), hands -> {
                    hands.slot(slot, right, shift);
                    if (to >= 0) hands.slot(to, false, false);
                });
            }
            case "type" -> {
                String text = f.text("type");
                if (text.length() > 1000) throw new JsonParseException(f.where() + ": \"type\" is longer than 1000 characters");
                yield does("type " + text.length() + " characters", hands -> hands.type(text));
            }
            case "key" -> {
                PageKey key = key(f.text("key"));
                yield does("key " + f.text("key"), hands -> hands.key(key));
            }
            case "scroll" -> {
                double by = f.number("scroll");
                yield does("scroll " + by, hands -> hands.wheel(by));
            }
            case "control" -> {
                JsonElement written = f.take("control");
                List<JsonElement> each = written instanceof JsonArray list ? list.asList() : List.of(written);
                if (each.isEmpty() || each.size() > 8 || !each.stream().allMatch(n -> n instanceof JsonPrimitive p && p.isString())) throw new JsonParseException(f.where() + ": \"control\" is a name, or a list of 1 to 8 names");
                List<String> names = each.stream().map(JsonElement::getAsString).toList();
                int ms = f.has("ms") ? f.whole("ms", 0, MOST_WAIT_MS) : 100;
                yield does("control " + String.join("+", names) + " for " + ms + " ms", hands -> hands.control(names, ms));
            }
            case "look" -> look(f);
            case "command" -> {
                String line = f.text("command");
                yield does("command " + line, hands -> hands.command(line));
            }
            case "until" -> {
                String text = f.text("until");
                int ms = wait(f);
                yield does("wait until \"" + text + "\" is there", hands -> hands.waitFor(text, ms));
            }
            case "screen" -> {
                String name = f.text("screen");
                int ms = wait(f);
                yield does(name.isEmpty() ? "wait until no screen is open" : "wait for the screen \"" + name + "\"", hands -> hands.waitForScreen(name, ms));
            }
            case "wait" -> {
                int ms = f.whole("wait", 0, MOST_WAIT_MS);
                yield does("wait " + ms + " ms", hands -> hands.pause(ms));
            }
            case "world" -> switch (f.text("world")) {
                case "new" -> does("make a flat world for tests and enter it", GameHands::newWorld);
                case "leave" -> does("leave the world", GameHands::leave);
                default -> throw new JsonParseException(f.where() + ": \"world\" is \"new\" or \"leave\"");
            };
            case "set" -> set(f);
            case "reload" -> {
                if (!f.yes("reload")) throw new JsonParseException(f.where() + ": \"reload\" is true");
                yield does("read the resources again", GameHands::reload);
            }
            default -> throw new IllegalArgumentException(action);
        };
    }

    // ------------------------------------------------------------------ 押す

    private Step at(JsonFields f) {
        boolean dragged = f.has("drag");
        String page = (named(f, "at") || dragged && named(f, "drag")) && f.has("page") ? f.text("page") : null;
        Place from = place(f, "at", page), to = dragged ? place(f, "drag", page) : from;
        boolean right = right(f);
        int times = times(f);
        if (dragged && times > 1) throw new JsonParseException(f.where() + ": \"drag\" and \"times\" do not go together");
        return repeated((dragged ? "drag to " + to.says + " from " : "click at ") + from.says, times, hands -> {
            double[] at = from.find.get(), end;
            if (from.selector != null) { // 指したら動く要素もある
                hands.point(at[0], at[1]);
                at = from.find.get();
            }
            if (dragged && from.selector != null && to.selector != null) { // 行き先を見せるために送ると、つかむ所も動く
                double[][] both = onScreen(page, on -> on.spots(from.selector, to.selector), from.selector);
                at = both[0];
                end = both[1];
            } else end = dragged ? to.find.get() : at;
            sign.did(from.selector == null ? "click" : "click " + from.selector, at[0], at[1]);
            hands.click(at[0], at[1], end[0], end[1], right);
        });
    }

    private static boolean named(JsonFields f, String name) { return f.take(name) instanceof JsonPrimitive p && p.isString(); }

    private Place place(JsonFields f, String name, @Nullable String page) {
        if (named(f, name)) {
            String selector = f.text(name);
            return new Place(selector, selector + (page == null ? "" : " of " + page), () -> onScreen(page, on -> new PageHands.Spot[] {on.spot(selector)}, selector)[0]);
        }
        double[] at = numbers(f, name, Set.of(2));
        return new Place(null, (int) at[0] + "," + (int) at[1], () -> {
            double unit = OnGame.call(() -> GameHands.unit(AiTools.WINDOW_SIDE));
            return new double[] {at[0] * unit, at[1] * unit};
        });
    }

    /** 開いている画面のページの要素の、今の場所（GUI の座標）。{@code wanted} はページの ID（null なら、開いている画面のページ）。{@code selector} は、断る文に書く要素。 */
    private double[][] onScreen(@Nullable String wanted, Function<PageHands, PageHands.Spot[]> find, String selector) {
        String open = OnGame.call(GameScreen::openPage);
        if (wanted == null && open == null) throw new PageHands.Missed("No page is the open screen, so " + selector + " cannot be clicked. " + OTHERWISE.formatted(selector, "<id>"));
        AiPages.Target page = pages.apply(wanted == null ? open : wanted);
        if (!page.id().equals(open)) throw new PageHands.Missed("The page " + page.id() + " is not the open screen. " + OTHERWISE.formatted(selector, page.id()));
        PageHands.Spot[] spots = find.apply(page.hands());
        double[][] places = new double[spots.length][];
        for (int i = 0; i < spots.length; i++) {
            PageHands.Spot at = spots[i];
            places[i] = OnGame.call(() -> GameScreen.place(page.id(), at.x(), at.y()));
            if (places[i] == null) throw new PageHands.Missed("The page " + page.id() + " was just closed");
        }
        return places;
    }

    private static int times(JsonFields f) { return f.has("times") ? f.whole("times", 1, MOST_TIMES) : 1; }

    /** 同じことを {@code times} 回。途中でできなくなったら、何回できたかを言う。 */
    private static Step repeated(String says, int times, Consumer<GameHands> work) {
        return does(times == 1 ? says : says + ", " + times + " times", hands -> {
            for (int done = 0; done < times; done++) {
                try {
                    hands.pause(0); // 時間の上限を見る
                    work.accept(hands);
                } catch (PageHands.Missed e) {
                    throw done == 0 ? e : new PageHands.Missed("After " + done + (done == 1 ? " time: " : " times: ") + e.getMessage());
                }
            }
        });
    }

    // ------------------------------------------------------------------ ほかの手順

    /** {@code [x, y, z]} の点、{@code [yaw, pitch]} の向き、{@code "セレクター"} とページの要素。 */
    private Step look(JsonFields f) {
        if (f.take("look") instanceof JsonPrimitive) {
            String selector = f.text("look"), page = f.text("page");
            return does("look at " + selector + " of " + page, hands -> {
                AiPages.Target target = pages.apply(page);
                PageNode.Box box = AiTools.box(target, selector);
                hands.look(target.id(), box.x() + box.width() / 2, box.y() + box.height() / 2);
            });
        }
        double[] at = numbers(f, "look", Set.of(2, 3));
        String shown = Arrays.stream(at).mapToObj(AiTools::n).collect(Collectors.joining(" "));
        return at.length == 2 ? does("turn to yaw and pitch " + shown, hands -> hands.turn((float) at[0], (float) Math.clamp(at[1], -90, 90)))
                : does("look at " + shown, hands -> hands.look(new Vec3(at[0], at[1], at[2])));
    }

    private static Step set(JsonFields f) {
        if (!(f.take("set") instanceof JsonObject object)) throw new JsonParseException(f.where() + ": \"set\" is { … }");
        JsonFields values = new JsonFields(f.where() + ", set", object);
        int scale = values.has("guiScale") ? values.whole("guiScale", 0, 20) : -1;
        double[] size = values.has("window") ? numbers(values, "window", Set.of(2)) : new double[2];
        String language = values.has("language") ? values.text("language") : "";
        values.done();
        if (values.has("window") && !(size[0] >= 320 && size[0] <= 4096 && size[1] >= 240 && size[1] <= 4096)) throw new JsonParseException(values.where() + ": \"window\" is from [320, 240] to [4096, 4096]");
        return new Step("set " + object, hands -> hands.set(scale, (int) size[0], (int) size[1], language));
    }

    private static Step does(String says, Consumer<GameHands> work) {
        return new Step(says, hands -> {
            work.accept(hands);
            return "";
        });
    }

    private static int wait(JsonFields f) { return f.has("ms") ? f.whole("ms", 0, MOST_WAIT_MS) : 10_000; }

    private static boolean right(JsonFields f) {
        String button = f.has("button") ? f.text("button") : "left";
        if (!button.equals("left") && !button.equals("right")) throw new JsonParseException(f.where() + ": \"button\" is \"left\" or \"right\"");
        return button.equals("right");
    }

    static PageKey key(String written) {
        try {
            return PageKey.of(written);
        } catch (IllegalArgumentException e) {
            throw new JsonParseException(e.getMessage());
        }
    }

    private static double[] numbers(JsonFields f, String name, Set<Integer> counts) {
        JsonArray list = f.list(name);
        if (!counts.contains(list.size()) || list.asList().stream().anyMatch(n -> !(n instanceof JsonPrimitive p && p.isNumber()))) throw new JsonParseException(f.where() + ": \"" + name + "\" is a list of " + counts.stream().sorted().map(String::valueOf).collect(Collectors.joining(" or ")) + " numbers");
        return list.asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
    }
}
