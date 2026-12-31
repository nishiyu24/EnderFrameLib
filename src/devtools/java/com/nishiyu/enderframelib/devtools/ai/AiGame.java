package com.nishiyu.enderframelib.devtools.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.nishiyu.enderframelib.devtools.game.GameHands;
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
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** ゲームそのものの道具（{@code game} と {@code play}。EF13-14）。手順は、全て読んでから、順に動かす。 */
final class AiGame {
    private static final int MOST_STEPS = 50, MOST_WAIT_MS = 30_000;
    /** 1 つの手順に、このうちの 1 つを書く。 */
    static final List<String> ACTIONS = List.of("press", "at", "slot", "type", "key", "scroll", "control", "look", "command", "until", "screen", "wait", "world", "set", "reload");

    /** 手順 1 つ。{@code does} は、したことに添える文（無ければ空）を返す。 */
    private record Step(String says, Function<GameHands, String> does) {}

    private final GameState state = new GameState();
    private final GameSettings settings = new GameSettings();
    private final AiSign sign;
    private final Function<String, AiPages.Target> pages;
    private final Predicate<String> onPages;

    /** @param onPages 出ている頁に、その文があるか */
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
                yield new Step("press \"" + text + "\"", hands -> {
                    double[] at = hands.press(text, nth, right);
                    sign.did("press \"" + text + "\"", at[0], at[1]);
                    return "";
                });
            }
            case "at" -> {
                double[] at = numbers(f, "at", Set.of(2)), to = f.has("drag") ? numbers(f, "drag", Set.of(2)) : at;
                boolean right = right(f);
                yield new Step((to == at ? "click at " : "drag to " + (int) to[0] + "," + (int) to[1] + " from ") + (int) at[0] + "," + (int) at[1], hands -> {
                    double unit = OnGame.call(() -> GameHands.unit(AiTools.WINDOW_SIDE));
                    sign.did("click", at[0] * unit, at[1] * unit);
                    hands.click(at[0] * unit, at[1] * unit, to[0] * unit, to[1] * unit, right);
                    return "";
                });
            }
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

    /** {@code [x, y, z]} の点、{@code [yaw, pitch]} の向き、{@code "選択子"} と頁の要素。 */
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
