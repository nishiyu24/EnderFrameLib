package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import com.nishiyu.enderframelib.devtest.jei.DevTestJeiPlugin;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler.Target;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.lwjgl.glfw.GLFW;

/**
 * JEI と一緒の実機の確認（{@code -PefJei -Dcompat.check=jei}。EF6-5）: 頁の品物から R でレシピを引き、頁の欄に打つ字を JEI にも品物の枠にも
 * 取られず、JEI の一覧から頁へ品物を落とす。マウスとキーは、Minecraft が OS から受ける口へ渡す。
 */
final class JeiCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String LOOKUP = "#lookup", FIELD = "#ime-field";

    private JeiCheck() {}

    static void run() {
        if (!until(() -> DevTestJeiPlugin.runtime != null, 10_000)) {
            say(false, "JEI が動いていない（-PefJei を付ける）");
            return;
        }
        IJeiRuntime jei = DevTestJeiPlugin.runtime;
        boolean items = looksUpItems();
        command("clear @a", "item replace entity @a container.9 with minecraft:cobblestone 40");
        MC.execute(() -> MC.player.connection.sendCommand("efdev container"));
        if (!until(() -> MC.screen instanceof SampleContainerScreen && at(LOOKUP) != null, 10_000)) {
            say(false, "見本のコンテナが開かない");
            return;
        }
        SampleContainerScreen box = (SampleContainerScreen) MC.screen;
        doing(() -> box.support().setMarginRatio(0.6f)); // 横に JEI の一覧を置く幅を残す
        frames(30);
        around(jei, box);
        lookup(items, box, "コンテナの頁");
        if (items) fluid(jei, box);
        typing(jei, box);
        dropping(jei, box);
        authors(jei, box, items);
        doing(() -> MC.player.closeContainer());
        until(() -> MC.screen == null, 5000);

        MC.execute(() -> MC.player.connection.sendCommand("ef open enderframelib:item_block_test"));
        if (!until(() -> MC.screen instanceof UiScreen && at("[data-item]") != null, 10_000)) {
            say(false, "サーバーの頁が開かない");
            return;
        }
        frames(30);
        Screen page = MC.screen;
        move(at("[data-item]"));
        lookup(true, page, "サーバーが開いた頁");
        doing(() -> key(GLFW.GLFW_KEY_ESCAPE));
        until(() -> MC.screen == null, 5000);
        command("clear @a");
    }

    /** 頁の品物を JEI へ教える口は 19.24 から（それより前の JEI では、範囲とゴーストだけが効く）。 */
    private static boolean looksUpItems() {
        try {
            Class.forName("mezz.jei.api.gui.builder.IClickableIngredientFactory");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ 範囲

    private static void around(IJeiRuntime jei, SampleContainerScreen box) {
        Rect2i page = box.getWebViewportBounds();
        List<Rect2i> kept = on(() -> jei.getScreenHelper().getGuiExclusionAreas(box).toList());
        say(kept.stream().anyMatch(r -> covers(r, page)), "JEI は頁の全体を避ける（%d か所）", kept.size());
        say(on(() -> jei.getIngredientListOverlay().isListDisplayed()), "JEI の一覧が出ている");
        shot("jei-list");
    }

    private static boolean covers(Rect2i r, Rect2i in) {
        return r.getX() <= in.getX() && r.getY() <= in.getY() && r.getX() + r.getWidth() >= in.getX() + in.getWidth() && r.getY() + r.getHeight() >= in.getY() + in.getHeight();
    }

    // ------------------------------------------------------------------ 頁の品物から引く

    private static void lookup(boolean items, Screen screen, String what) {
        if (screen instanceof SampleContainerScreen) move(at(LOOKUP));
        frames(5);
        press(GLFW.GLFW_KEY_R, 0);
        boolean left = until(() -> MC.screen != screen, 2000);
        if (!items) {
            say(!left, "%s: この版の JEI では、R を押しても何も起きない", what);
            return;
        }
        say(left && MC.screen != null, "%sの品物の上で R を押すと、レシピが開く: %s", what, MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        if (!left) return;
        frames(5);
        shot("jei-" + screen.getClass().getSimpleName());
        doing(() -> key(GLFW.GLFW_KEY_ESCAPE));
        say(until(() -> MC.screen == screen, 5000), "%s: Esc で戻る", what);
        frames(10);
    }

    private static void fluid(IJeiRuntime jei, SampleContainerScreen box) {
        read(s -> {
            Element side = s.element("side");
            side.setAttribute("data-fluid", "minecraft:water");
            return "";
        }, "");
        double[] at = at("#picked-0") != null ? at("#picked-0") : at(".picked");
        move(at);
        Object[] got = new Object[1];
        until(() -> (got[0] = on(() -> jei.getScreenHelper().getClickableIngredientUnderMouse(box, at[0], at[1]).findFirst().map(c -> c.getTypedIngredient().getIngredient()).orElse(null))) != null, 2000);
        say(got[0] instanceof FluidStack f && f.is(Fluids.WATER), "頁の液体も JEI に答える（%s）", got[0]);
        read(s -> {
            s.element("side").removeAttribute("data-fluid");
            return "";
        }, "");
        frames(5);
    }

    // ------------------------------------------------------------------ 欄に打つ

    private static void typing(IJeiRuntime jei, SampleContainerScreen box) {
        click(at(FIELD));
        move(at(LOOKUP));
        for (char c : "rua".toCharArray()) type(c);
        boolean stayed = !until(() -> MC.screen != box, 700);
        say(stayed && "rua".equals(typed()), "品物の上で欄に打っても、JEI が字を取らない（「%s」、画面 %s）", typed(), MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        if (!stayed) {
            doing(() -> key(GLFW.GLFW_KEY_ESCAPE));
            until(() -> MC.screen == box, 5000);
        }
        empty();
        click(at(FIELD));
        move(at("[data-slot='9']"));
        for (char c : "q1f".toCharArray()) type(c);
        sleep(300);
        ItemStack slot = on(() -> box.getMenu().getSlot(9).getItem().copy());
        say(slot.is(Items.COBBLESTONE) && slot.getCount() == 40 && "q1f".equals(typed()), "品物の枠の上で欄に打っても、品物は動かない（「%s」、枠 %s）", typed(), slot);
        // 頁の欄を編集したまま、JEI の検索の欄を押す: 字は検索の欄へ入る
        double[] search = on(() -> new double[] {box.width, box.height});
        boolean found = false;
        for (double dy = 6; dy <= 24 && !found; dy += 6) {
            for (double dx = 20; dx <= 120 && !found; dx += 25) {
                click(new double[] {search[0] - dx, search[1] - dy});
                found = MC.screen == box && on(() -> jei.getIngredientListOverlay().hasKeyboardFocus());
            }
        }
        String before = typed();
        for (char c : "red".toCharArray()) type(c);
        String asked = on(() -> jei.getIngredientFilter().getFilterText());
        say(found && "red".equals(asked) && before.equals(typed()), "JEI の検索の欄を押せば、字はそちらへ入る（検索「%s」、頁「%s」）", asked, typed());
        doing(() -> jei.getIngredientFilter().setFilterText(""));
        empty();
    }

    /** 欄を空にして、フォーカスを外す。 */
    private static void empty() {
        read(s -> {
            HTMLInputElement field = (HTMLInputElement) s.dom().querySelector(FIELD);
            field.setValue("");
            field.blur();
            return "";
        }, "");
        frames(5);
    }

    private static String typed() { return read(s -> ((HTMLInputElement) s.dom().querySelector(FIELD)).getValue(), "?"); }

    // ------------------------------------------------------------------ 一覧から頁へ落とす

    private static void dropping(IJeiRuntime jei, SampleContainerScreen box) {
        drag(jei, box, "#filter-1", "jei-drag");
        String got = until(() -> text("#picked-1").startsWith("minecraft:"), 2000) ? text("#picked-1") : "";
        say(!got.isEmpty(), "JEI の一覧から頁の的へ品物を落とせる（%s）", got);
    }

    private static void drag(IJeiRuntime jei, SampleContainerScreen box, String to, String picture) {
        double[] from = null;
        Rect2i page = box.getWebViewportBounds();
        for (double y = 30; y < box.height - 40 && from == null; y += 12) {
            for (double x = page.getX() + page.getWidth() + 12; x < box.width - 8 && from == null; x += 12) {
                double[] p = {x, y};
                move(p);
                if (on(() -> jei.getIngredientListOverlay().getIngredientUnderMouse(VanillaTypes.ITEM_STACK) != null)) from = p;
            }
        }
        if (from == null) {
            say(false, "JEI の一覧に品物が無い");
            return;
        }
        doing(() -> InputCheck.mouse(0, true));
        sleep(400);
        move(at(to));
        frames(5);
        shot(picture);
        doing(() -> InputCheck.mouse(0, false));
        sleep(200);
    }

    // ------------------------------------------------------------------ MOD の作者が自分でも登録したとき

    @SuppressWarnings("removal") // 一番古い版（19.8.5）にもある口
    private static void authors(IJeiRuntime jei, SampleContainerScreen box, boolean items) {
        DevTestJeiPlugin.author = true;
        try {
            double[] target = at("#filter-2"), free = at("#filter-0");
            var ingredient = jei.getIngredientManager().createTypedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.STICK)).orElseThrow();
            List<Target<ItemStack>> all = on(() -> jei.getScreenHelper().getGhostIngredientHandlers((Screen) box).stream().distinct()
                    .flatMap(h -> h.getTargetsTyped(box, ingredient, true).stream()).toList());
            say(count(all, target) == 1 && count(all, free) == 1, "作者の的と重なる所には、作者の的だけが出る（重なる所 %d、ほか %d）", count(all, target), count(all, free));
            drag(jei, box, "#filter-2", "jei-author");
            say(until(() -> DevTestJeiPlugin.dropped != null, 2000) && text("#picked-2").isEmpty(), "落とした品物は、作者の的が受ける（%s、頁「%s」）", DevTestJeiPlugin.dropped, text("#picked-2"));
            if (!items) return;
            double[] lookup = at(LOOKUP);
            var first = on(() -> jei.getScreenHelper().getClickableIngredientUnderMouse(box, lookup[0], lookup[1]).findFirst().map(c -> c.getTypedIngredient().getIngredient()).orElse(null));
            say(first instanceof ItemStack s && s.is(Items.EMERALD), "同じ所の品物も、作者の答えが先（%s）", first);
        } finally {
            DevTestJeiPlugin.author = false;
        }
    }

    private static long count(List<Target<ItemStack>> all, double[] at) { return all.stream().filter(t -> t.getArea().contains((int) at[0], (int) at[1])).count(); }

    // ------------------------------------------------------------------ 道具

    private static <T> T read(Function<SessionContext, T> logic, T none) {
        SessionContext s = on(() -> MC.screen instanceof EnderScreen e ? ClientWebManager.getSession(e.getWebSessionId()) : null);
        if (s == null) return none;
        CompletableFuture<T> out = new CompletableFuture<>();
        s.post(() -> {
            try {
                out.complete(logic.apply(s));
            } catch (RuntimeException e) {
                out.complete(none);
            }
        });
        return out.completeOnTimeout(none, 5, TimeUnit.SECONDS).join();
    }

    private static String text(String selector) { return read(s -> s.dom().querySelector(selector).getTextContent().strip(), ""); }

    /** 要素の真ん中（GUI の座標。無ければ null）。 */
    private static double[] at(String selector) {
        DOMRect r = read(s -> {
            Element el = s.dom().querySelector(selector);
            return el == null || el.getBoundingClientRect().getWidth() <= 0 ? null : el.getBoundingClientRect();
        }, null);
        if (r == null || !(MC.screen instanceof EnderScreen screen)) return null;
        Rect2i on = screen.toScreenRect((int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight());
        return new double[] {on.getX() + on.getWidth() / 2.0, on.getY() + on.getHeight() / 2.0};
    }

    private static void move(double[] gui) {
        doing(() -> InputCheck.call(MouseHandler.class, MC.mouseHandler, "onMove", new Class<?>[] {long.class, double.class, double.class}, MC.getWindow().getWindow(),
                gui[0] * MC.getWindow().getScreenWidth() / MC.getWindow().getGuiScaledWidth(), gui[1] * MC.getWindow().getScreenHeight() / MC.getWindow().getGuiScaledHeight()));
        frames(2);
    }

    private static void click(double[] gui) {
        move(gui);
        doing(() -> InputCheck.mouse(0, true));
        frames(2);
        doing(() -> InputCheck.mouse(0, false));
        frames(3);
    }

    /** 1 つの字を打つ（OS はキーの後に字を送る）。 */
    private static void type(char c) {
        press(Character.toUpperCase(c), c);
        frames(2);
    }

    private static void press(int key, int c) {
        doing(() -> {
            long window = MC.getWindow().getWindow();
            int scan = GLFW.glfwGetKeyScancode(key);
            MC.keyboardHandler.keyPress(window, key, scan, GLFW.GLFW_PRESS, 0);
            if (c != 0) InputCheck.call(KeyboardHandler.class, MC.keyboardHandler, "charTyped", new Class<?>[] {long.class, int.class, int.class}, window, c, 0);
            MC.keyboardHandler.keyPress(window, key, scan, GLFW.GLFW_RELEASE, 0);
        });
    }
}
