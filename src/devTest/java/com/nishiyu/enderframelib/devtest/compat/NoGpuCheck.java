package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.average;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * ページを描く準備ができない PC（EF1-19。{@code nogpu}）: どこにページを出しても落ちず、描く所に理由が出て、右上に知らせる。準備は、わざと失敗させる（本当に
 * OpenGL の入れ物を作れない PC ではない）。
 */
final class NoGpuCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int[] BOARD = {32, 32, 40}, GREEN = {0, 192, 0};
    private static int minecraft, cancelled;
    private static final Consumer<RenderTooltipEvent.Pre> TIPS = event -> {
        if (event.isCanceled()) cancelled++;
        else minecraft++;
    };

    private NoGpuCheck() {}

    static void run() {
        command("gamemode survival @a", "tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]", "clear @a", "item replace entity @a container.9 with minecraft:diamond_pickaxe");
        Surfaces.tooltip("nogpu", ItemStack::isDamageableItem, TooltipPage.whole("enderframelib:devtest_tooltip").withValues(stack -> Map.of("percent", 50)));
        doing(() -> ClientWebManager.clearSession("enderframelib:tooltip/0")); // 描ける入れ物が残っていれば、作り直させる
        ClientSession trackers = on(() -> EnderFrameClientAPI.get().hud(Ui.html(TrackersCheck.PAGE).session("nogpu_trackers")));
        until(() -> drawn("nogpu_trackers"), 5000); // このページは描けて、後から出す板だけが描けない
        doing(() -> ClientViews.useHostWindow(() -> { throw new IllegalStateException("broken on purpose (nogpu)"); }));
        ClientSession hud = on(() -> EnderFrameClientAPI.get().hud(green("nogpu_hud")));
        try {
            say(until(() -> NoticesCheck.toast("cannot_draw"), 6000), "描けないことを、右上に知らせる");
            command("ef dev place 1 -60 8 north 3 2 enderframelib:devtest_swatches 96 64 nogpu_wall", "summon pig -1.5 -60 5 {NoAI:1b,Silent:1b}");
            until(() -> on(() -> ClientWebManager.getSession("nogpu_wall") != null), 5000);
            sleep(1500);
            shot("nogpu-world");
            say(!seen(GREEN) && !drawn("nogpu_hud"), "HUD のページは描かない");
            doing(() -> {
                try (NativeImage img = Picture.take()) {
                    int[] wall = pixel(img, 0.5, -59.5, 8);
                    say(near(wall, BOARD, 24), "ワールドの画面には、理由の板が出る（%s）", Arrays.toString(wall));
                }
            });
            say(TrackersCheck.boards() == 0 && MC.isRunning(), "追跡表示は、板を出さないだけ（%d 枚）", TrackersCheck.boards());
            screen();
            tooltip();
        } finally {
            doing(() -> ClientViews.useHostWindow(() -> MC.getWindow().getWindow()));
        }
        doing(hud::close);
        hud = on(() -> EnderFrameClientAPI.get().hud(green("nogpu_hud")));
        say(until(() -> drawn("nogpu_hud"), 5000) && until(() -> seen(GREEN), 3000), "直った後に開いたページは、描ける");
        doing(hud::close);
        doing(trackers::close);
        Surfaces.removeTooltip("nogpu");
        doing(() -> ClientWebManager.clearSession("enderframelib:tooltip/0"));
        command("fill -10 -60 8 10 -50 8 air", "kill @e[type=!player]", "clear @a", "gamemode creative @a"); // ほかのスクリプトは、クリエイティブで始まる
    }

    /** 画面は開き、クリックが届く。 */
    private static void screen() {
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.html("<input type=checkbox id=box style='width:40px;height:40px'>").size(300, 200).session("nogpu_page")));
        boolean opened = until(() -> on(() -> MC.screen instanceof EnderScreen) && OnPage.at("#box") != null, 5000);
        if (opened) OnPage.click(OnPage.at("#box"));
        sleep(300);
        shot("nogpu-screen");
        say(opened && OnPage.read(s -> ((HTMLInputElement) s.dom().querySelector("#box")).isChecked(), false), "ページの画面は開き、見えなくてもクリックが届く");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> on(() -> MC.screen == null), 3000), "Esc で閉じる");
    }

    private static void tooltip() {
        doing(() -> NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderTooltipEvent.Pre.class, TIPS));
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        frames(30);
        minecraft = cancelled = 0;
        PlaceCheck.hover(9, 0, 0);
        frames(30);
        shot("nogpu-tooltip");
        say(minecraft > 20 && cancelled == 0, "ツールチップは、待たせずに Minecraft のもの（出た %d フレーム、待った %d）", minecraft, cancelled);
        doing(() -> NeoForge.EVENT_BUS.unregister(TIPS));
        doing(() -> MC.setScreen(null));
    }

    private static Ui.Html green(String id) { return Ui.html("<div style='position:absolute;left:100px;top:200px;width:80px;height:60px;background:rgb(0,192,0)'></div>").session(id); }

    private static boolean drawn(String id) { return on(() -> ClientWebManager.getSession(id) != null && ClientWebManager.getSession(id).stats().repaints() > 0); }

    /** {@link #green} の四角の所の色。 */
    private static boolean seen(int[] color) {
        return on(() -> {
            try (NativeImage img = Picture.take()) {
                return near(average(img, 140, 230), color, 6);
            }
        });
    }
}
