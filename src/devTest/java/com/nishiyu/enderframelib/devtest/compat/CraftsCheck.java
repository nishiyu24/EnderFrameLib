package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.click;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.move;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.read;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.RecipeText;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.resource.ItemChoices;
import io.github.bulixengine.web.DOMRect;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * 本物のレシピのページ（{@code -Dcompat.check=crafts}。EF14-1）: 作業台・かまど・石切台の材料の絵が、そろって替わり、ツールチップと JEI が今の絵に付いていく。
 * 絵の画素・本物のツールチップ・JEI の画面は、ゲームの中でしか見られない。いつ描き直すかは、単体試験（{@code TurningItemsTest}）が見る。
 */
final class CraftsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PAGE = "crafts:page";
    private static final List<String> RECIPES = List.of("crafting_table", "charcoal", "stone_slab_from_stone_stonecutting");
    /** 見るフレームの間（ミリ秒）。 */
    private static final long WATCHED = 6 * ItemChoices.TURN_MS;

    private CraftsCheck() {}

    /** 1 フレームに映った、材料の絵の画素（作業台の 2 つの板・かまどの丸太）。 */
    private record Seen(int plank, int sameFrame, int log) {}

    static void run() {
        PagesCheck.server(p -> {
            UIState page = EnderFrameAPI.get().open(p, Ui.html(html()).session(PAGE));
            for (int i = 0; i < RECIPES.size(); i++) {
                RecipeText recipe = RecipeText.of(p.level(), ResourceLocation.withDefaultNamespace(RECIPES.get(i)));
                page.set("grid" + i, recipe.grid()).set("result" + i, recipe.result());
            }
            page.onAction("show", (viewer, payload) -> EnderFrameAPI.get().showRecipes(viewer, payload.getString("Value")));
        });
        if (!until(() -> at("#r0 button") != null, 10_000)) {
            say(false, "レシピのページが開かない");
            return;
        }
        move(new double[] {1, 1});
        frames(60);
        together();
        shot("crafts-page");
        tooltip();
        viewer();
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> on(() -> MC.screen == null), 3000);
    }

    private static String html() {
        StringBuilder out = new StringBuilder("<body style='box-sizing:border-box;margin:0;padding:16px;height:100vh;background:#203040'>");
        for (int i = 0; i < RECIPES.size(); i++) {
            out.append("<div id=r").append(i).append(" style='display:flex;align-items:center;margin-bottom:16px'><div style='display:grid;grid-template-columns:repeat(").append(i == 0 ? 3 : 1)
                    .append(",48px)' data-for='cell in grid").append(i).append("'><button onclick='server:show:{{cell.item}}' style='width:48px;height:48px;padding:0;border:0;background:#405060'>")
                    .append("<img src='item:{{cell.item}}' width=48 height=48></button></div><img class=result src='item:{{result").append(i).append("}}' width=48 height=48 style='margin-left:32px'></div>");
        }
        return out.append("</body>").toString();
    }

    /** 毎フレームの画素を控え、作業台の 2 つの板が、いつも同じ絵で、1 秒に 1 度、かまどの丸太と同じフレームに替わることを見る。 */
    private static void together() {
        List<Seen> seen = new ArrayList<>();
        int[] plank = pixel("#r0 button:nth-of-type(1)"), other = pixel("#r0 button:nth-of-type(5)"), log = pixel("#r1 button");
        Consumer<ScreenEvent.Render.Post> watch = event -> {
            try (var image = Picture.take()) {
                seen.add(new Seen(sum(image, plank), sum(image, other), sum(image, log)));
            }
        };
        doing(() -> NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, watch));
        CompatCheck.sleep(WATCHED);
        doing(() -> NeoForge.EVENT_BUS.unregister(watch));
        int planks = 0, logs = 0, both = 0, apart = 0;
        for (int i = 1; i < seen.size(); i++) {
            boolean p = seen.get(i).plank != seen.get(i - 1).plank, l = seen.get(i).log != seen.get(i - 1).log;
            if (p) planks++;
            if (l) logs++;
            if (p && l) both++;
        }
        for (Seen each : seen) if (each.plank != each.sameFrame) apart++;
        say(planks >= 5 && planks <= 7 && logs == planks && both == planks && apart == 0,
                "材料の絵がそろって、1 秒に 1 度替わる（%d フレームで、板 %d 回・丸太 %d 回・同じフレーム %d 回、2 つの板が違うフレーム %d）", seen.size(), planks, logs, both, apart);
        say(new HashSet<>(seen.stream().map(Seen::plank).toList()).size() == planks + 1, "替わるたびに、違う板になる");
    }

    /** 要素の左上の窓の画素と、1 辺（窓いっぱいのページなので、CSS の画素からそのまま出る。{@code at} は GUI の単位に丸める）。 */
    private static int[] pixel(String selector) {
        double css = on(() -> ((EnderScreen) MC.screen).getGuiScaleFactor() * MC.getWindow().getGuiScale());
        return read(s -> {
            DOMRect r = s.dom().querySelector(selector).getBoundingClientRect();
            return new int[] {(int) Math.round(r.getX() * css), (int) Math.round(r.getY() * css), (int) Math.round(r.getWidth() * css)};
        }, new int[3]);
    }

    private static int sum(com.mojang.blaze3d.platform.NativeImage image, int[] at) {
        int sum = 17;
        for (int y = 0; y < at[2]; y += 3) for (int x = 0; x < at[2]; x += 3) sum = sum * 31 + Picture.abgr(image, at[0] + x, at[1] + y);
        return sum;
    }

    private static void tooltip() {
        List<String> names = java.util.Collections.synchronizedList(new ArrayList<>());
        Consumer<ItemTooltipEvent> tip = event -> {
            String name = event.getToolTip().getFirst().getString();
            if (names.isEmpty() || !names.getLast().equals(name)) names.add(name);
        };
        doing(() -> NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, tip));
        move(at("#r0 button"));
        boolean followed = until(() -> names.size() >= 3, 5000);
        doing(() -> NeoForge.EVENT_BUS.unregister(tip));
        say(followed && names.stream().allMatch(name -> name.endsWith("Planks")), "ツールチップは、今見えている材料のもの（%s）", names);
    }

    private static void viewer() {
        if (CompatCheck.recipes == null) {
            say(!on(() -> EnderFrameClientAPI.get().showRecipes("minecraft:furnace")) && until(() -> MC.screen instanceof EnderScreen, 1000), "レシピを見る MOD が無ければ、何も開かない");
            return;
        }
        Screen page = MC.screen;
        click(at("#r0 button"));
        opened(page, "押した材料のレシピが開く（サーバーを通って）", true);
        AtomicReference<Boolean> answer = new AtomicReference<>();
        doing(() -> answer.set(EnderFrameClientAPI.get().showRecipes("minecraft:coal|minecraft:furnace")));
        opened(page, "クライアントのコードからも開く", Boolean.TRUE.equals(answer.get()));
        say(!on(() -> EnderFrameClientAPI.get().showRecipes("minecraft:bedrock")) && MC.screen == page, "レシピの無いアイテムでは、何も開かない");
    }

    private static void opened(Screen page, String what, boolean said) {
        boolean opened = until(() -> MC.screen != null && MC.screen != page, 3000);
        say(opened && said, "%s: %s", what, MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        if (!opened) return;
        frames(5);
        shot("crafts-viewer");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> MC.screen == page, 5000), "Esc でページへ戻る");
    }
}
