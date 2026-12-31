package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 画面の一部に置いたページ（EF8-7。{@code part}）: 普通の画面と Minecraft の持ち物の画面にページを置き、押す・引く・打つ・Tab・Esc・閉じるを見る。 */
final class PartCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT, RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    private static final String PAGE = """
            <style>
              body { margin: 0; background: #20242c; color: #e8e8e8; font: 9px sans-serif; border: 1px solid #4a90d9; box-sizing: border-box; height: 100vh; padding: 4px }
              input, button, select { font: 9px sans-serif; }
              input[type=text] { width: 60px } input[type=range] { width: 100px; margin: 2px 0 }
            </style>
            <div><button id="add" onclick="add">+1</button> <span id="n">{{n}}</span> <img src="item:minecraft:diamond" width="12" height="12"></div>
            <div><input id="f" type="text"></div>
            <div><input id="r" type="range" min="0" max="100" value="0"></div>
            <div><select id="s"><option>one<option>two<option>three<option>four<option>five<option>six<option>seven<option>eight</select></div>
            """;

    private static final class Part extends EnderPageWidget {
        int adds;

        Part(Screen screen, String id, int x, int y) { super(screen, id, x, y, 130, 90); }

        @Override protected String buildInitialHtml() { return PAGE; }

        @Override
        protected void registerWebActions() {
            state().set("n", adds);
            onAction("add", () -> state().set("n", ++adds));
        }
    }

    /** Minecraft の欄とボタンの間に、ページを 2 枚置いた画面。 */
    private static final class Host extends Screen {
        Part a, b;

        Host() { super(Component.literal("part")); }

        @Override
        protected void init() {
            addRenderableWidget(new EditBox(font, 20, 10, 120, 16, Component.literal("vanilla")));
            a = addRenderableWidget(new Part(this, "part_a", 20, 40));
            b = addRenderableWidget(new Part(this, "part_b", 170, 40));
            addRenderableWidget(Button.builder(Component.literal("Vanilla button"), x -> {}).bounds(20, 140, 120, 20).build());
        }
    }

    private PartCheck() {}

    static void run() {
        command("gamemode survival @a", "clear @a", "item replace entity @a container.9 with minecraft:cobblestone 40");
        plain();
        inventory();
    }

    private static void plain() {
        Host screen = on(Host::new);
        CompatCheck.longestGap.set(0);
        doing(() -> MC.setScreen(screen));
        boolean shown = until(() -> ready(screen.a) && ready(screen.b), 10_000);
        frames(20);
        say(shown, "普通の画面にページが 2 枚出る（最も長いフレーム %.0f ms）", CompatCheck.longestGap.get() / 1e6);
        shot("part-plain");
        buttons(screen.a);
        say(screen.b.adds == 0, "隣のページには届かない");
        drag(screen.a);
        typed(screen.a);
        tabs(screen);
        list(screen.a);
        recipe(screen.a);

        String typed = value(screen.a, "f");
        doing(() -> MC.getWindow().setWindowed(1100, 700));
        sleep(600);
        say("eq1".equals(typed) && typed.equals(value(screen.a, "f")), "窓の大きさを変えても、打った文字が残る（「%s」）", value(screen.a, "f"));
        buttons(screen.a);
        doing(() -> MC.getWindow().setWindowed(1280, 720));
        sleep(600);

        doing(() -> MC.setScreen(new TitleScreen()));
        sleep(6500);
        say(open("part_a"), "別の画面の裏にある間（6.5 秒）、ページは残る");
        doing(() -> MC.setScreen(screen));
        frames(10);
        say(typed.equals(value(screen.a, "f")), "戻ると、打った文字がそのまま（「%s」）", value(screen.a, "f"));
        doing(() -> MC.setScreen(null));
        say(until(() -> !open("part_a") && !open("part_b"), 8000), "画面を閉じると、少し後にページが閉じる");
    }

    private static void inventory() {
        Part[] added = new Part[1];
        Consumer<ScreenEvent.Init.Post> init = event -> {
            if (!(event.getScreen() instanceof InventoryScreen s)) return;
            int x = ModList.get().isLoaded("jei") ? s.getGuiLeft() + 180 : 4; // JEI の一覧は右に出る。部品を避けるかを写真で見る
            event.addListener(added[0] = new Part(s, "part_inventory", x, 60));
        };
        doing(() -> NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, init));
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        say(until(() -> added[0] != null && ready(added[0]), 10_000), "Minecraft の持ち物の画面にページを足せる");
        frames(10);
        shot("part-inventory");
        Part part = added[0];
        buttons(part);
        drag(part);
        typed(part);
        rightOutside(part);
        recipe(part);
        OnPage.click(OnPage.at(part, "#f"));
        press(InputConstants.KEY_ESCAPE, (char) 0);
        frames(5);
        say(MC.screen != null && !on(() -> part.support().editing()), "ページの欄に打っている間の Esc は、編集だけを抜ける");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        frames(5);
        say(MC.screen == null, "もう 1 度の Esc で、画面が閉じる");
        doing(() -> MC.setScreen(null));
        doing(() -> NeoForge.EVENT_BUS.unregister(init));
        say(until(() -> !open("part_inventory"), 8000), "持ち物を閉じると、ページも閉じる");
    }

    // ------------------------------------------------------------------ 確かめること

    private static void buttons(Part part) {
        int before = part.adds;
        OnPage.click(OnPage.at(part, "#add"));
        say(until(() -> part.adds == before + 1 && OnPage.text(part, "#n").equals("" + part.adds), 3000), "ページのボタンが効く（%s）", OnPage.text(part, "#n"));
    }

    private static void drag(Part part) {
        DOMRect r = OnPage.read(part, s -> s.element("r").getBoundingClientRect(), null);
        double x = part.getX() + r.getX() + 4, y = part.getY() + r.getY() + r.getHeight() / 2;
        OnPage.move(new double[] {x, y});
        doing(() -> OsInput.mouse(LEFT, true));
        frames(3);
        for (int i = 1; i <= 6; i++) OnPage.move(new double[] {x + i * 40, y + i * 15}); // 部品の外まで
        String outside = value(part, "r");
        doing(() -> OsInput.mouse(LEFT, false));
        frames(3);
        OnPage.move(new double[] {x + 40, y});
        frames(5);
        say("100".equals(outside), "つまみのドラッグが、部品の外まで続く（%s）", outside);
        say(outside.equals(value(part, "r")), "部品の外で離すと、ドラッグが終わる（%s）", value(part, "r"));
    }

    private static void typed(Part part) {
        Screen screen = MC.screen;
        OnPage.click(OnPage.at(part, "#f"));
        OnPage.type("eq1");
        frames(5);
        say("eq1".equals(value(part, "f")) && MC.screen == screen, "ページの欄に e・q・1 を打てて、画面は閉じない（「%s」）", value(part, "f"));
    }

    private static void rightOutside(Part part) {
        OnPage.move(OnPage.at(part, "#add"));
        doing(() -> OsInput.mouse(RIGHT, true));
        frames(3);
        OnPage.move(new double[] {300, 20});
        doing(() -> OsInput.mouse(RIGHT, false));
        frames(3);
        say(on(() -> ClientWebManager.getSession(part.getWebSessionId()).view().input().pointerCapture().isEmpty() && !part.isMouseOver(300, 20)),
                "右ボタンを部品の外で離しても、つかんだままにならない");
        buttons(part);
    }

    /** ページのアイテムの上で、JEI の「レシピ」のキー（JEI が入っているときだけ）。 */
    private static void recipe(Part part) {
        if (!ModList.get().isLoaded("jei")) return;
        Screen screen = MC.screen;
        doing(screen::clearFocus);
        OnPage.move(OnPage.at(part, "img"));
        frames(5);
        press(InputConstants.KEY_R, (char) 0);
        frames(10);
        String opened = MC.screen.getClass().getSimpleName();
        press(InputConstants.KEY_ESCAPE, (char) 0);
        frames(10);
        say(opened.equals("RecipesGui") && MC.screen == screen && ready(part), "ページのアイテムの上で R を押すと、レシピが開き、Esc で戻る（%s）", opened);
        if (MC.screen != screen) doing(() -> MC.setScreen(screen));
    }

    private static void tabs(Host screen) {
        doing(screen::clearFocus);
        List<String> path = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            press(InputConstants.KEY_TAB, (char) 0);
            frames(4);
            path.add(focus(screen));
        }
        say(path.equals(List.of("EditBox", "part_a#add", "part_a#f", "part_a#r", "part_a#s", "part_b#add", "part_b#f", "part_b#r", "part_b#s", "Button", "EditBox")),
                "Tab で、Minecraft の部品と 2 枚のページを順に回れる: %s", String.join(" → ", path));
    }

    private static void list(Part part) {
        OnPage.click(OnPage.at(part, "#s"));
        frames(10);
        shot("part-select");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        frames(5);
        say(MC.screen != null, "選択肢の一覧を出したままの Esc では、画面は閉じない");
        if (MC.screen == null) doing(() -> MC.setScreen(new TitleScreen()));
    }

    // ------------------------------------------------------------------ ツール

    private static boolean open(String id) { return on(() -> ClientWebManager.getSession(id) != null); }

    private static boolean ready(Part part) { return OnPage.at(part, "#add") != null; }

    private static String value(Part part, String id) { return OnPage.read(part, s -> ((HTMLInputElement) s.element(id)).getValue(), "?"); }

    private static String focus(Screen screen) {
        var at = on(() -> Optional.ofNullable(screen.getFocused())).orElse(null);
        if (at instanceof Part part) return part.getWebSessionId() + "#" + OnPage.read(part, s -> s.dom().getActiveElement().getId(), "?");
        return at instanceof EditBox ? "EditBox" : at instanceof Button ? "Button" : "" + at;
    }
}
