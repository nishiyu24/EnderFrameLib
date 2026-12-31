package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.WinScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * ディメンションの移動・死んだ後の復活・エンドからの帰還の実機の確認（{@code -Dcompat.check=travel}。EF2-5）: HUD の値が届き続け、ホログラムは
 * 置いたディメンションにだけ映る。どのディメンションでも、同じ場所に立って同じ向きを見る。
 */
final class TravelCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String SWATCHES = "enderframelib:devtest_swatches";
    private static final int[] RED = {192, 0, 0};
    /** ホログラムの中心（サンプルのページは、中心の少し下が赤）。 */
    private static final double HIGH = 102.5, NEAR = 8, HOME_X = 3.5, NETHER_X = -2.5, OWN_X = 0.5, OWN_Y = 104.5;
    private static final List<String> HUDS = List.of("travel_hud", "travel_board");
    private static int value;

    private TravelCheck() {}

    static void run() {
        for (String dimension : List.of("overworld", "the_nether", "the_end")) {
            in(dimension, "forceload add -16 -16 15 15");
            until(() -> server().submit(() -> server().getLevel(level(dimension)).isLoaded(new BlockPos(0, 100, 0))).join(), 20_000);
            in(dimension, "fill -10 99 -4 10 110 12 air", "fill -10 99 -4 10 99 4 stone");
        }
        stand("overworld");
        command("ef dev place 1 100 8 north 3 2 " + SWATCHES + " 96 64 travel_board");
        in("overworld", "ef hologram spawn travel_home " + HOME_X + " " + HIGH + " " + NEAR + " " + SWATCHES + " 1.5 1 north");
        in("the_nether", "ef hologram spawn travel_nether " + NETHER_X + " " + HIGH + " " + NEAR + " " + SWATCHES + " 1.5 1 north");
        doing(() -> Surfaces.hologram("travel_own", Hologram.at("travel_board", new Vec3(OWN_X, OWN_Y, NEAR), 1.5f, 1f).withYaw(180)));
        server().submit(() -> {
            ServerPlayer p = player();
            EnderFrameAPI api = EnderFrameAPI.get();
            api.hud(p, Ui.html("<p id='n'>{{n}}</p><p id='c' data-channel='travel:stats' data-bind='n'></p>").session("travel_hud"));
            api.hud(p, Ui.datapack(SWATCHES).session("travel_board")); // ワールドの画面と同じページを HUD にも出す
        }).join();

        look("初めのオーバーワールド", true, false);
        stand("the_nether");
        look("移動した先のネザー", false, true);
        die();
        stand("overworld");
        look("ネザーで死んで復活したオーバーワールド", true, false);
        stand("the_nether");
        look("もう一度のネザー", false, true);
        stand("the_end");
        look("エンド", false, false);
        server().submit(() -> player().showEndCredits()).join();
        say(until(() -> on(() -> MC.screen instanceof WinScreen), 10_000), "エンドを出ると、終わりの画面が出る");
        doing(() -> MC.screen.onClose());
        back();
        stand("overworld");
        look("エンドから帰ったオーバーワールド", true, false);

        command("ef hologram remove travel_home", "ef hologram remove travel_nether", "ef hud clear @a");
        doing(() -> Surfaces.removeHologram("travel_own"));
        in("overworld", "fill -10 99 -4 10 110 12 air");
        for (String dimension : List.of("overworld", "the_nether", "the_end")) in(dimension, "forceload remove all");
        command("tp @a 0.5 -60 0.5 0 0");
    }

    private static void die() {
        command("gamemode survival @a", "kill @a");
        say(until(() -> on(() -> MC.screen instanceof DeathScreen), 10_000), "ネザーで死ぬと、死んだ画面が出る");
        doing(() -> {
            MC.player.respawn();
            MC.setScreen(null);
        });
        back();
        command("gamemode creative @a");
    }

    private static void back() {
        say(until(() -> on(() -> MC.level.dimension() == Level.OVERWORLD && MC.screen == null && MC.player.isAlive()), 20_000), "オーバーワールドに復活する");
    }

    private static void stand(String dimension) {
        in(dimension, "tp @a 0.5 100 0.5 0 0");
        until(() -> on(() -> MC.level.dimension() == level(dimension) && MC.screen == null), 20_000);
        frames(30);
        in(dimension, "tp @a 0.5 100 0.5 0 0"); // 画面を読み込む間に落ちたり向きがずれたりした分を戻す
    }

    private static void look(String when, boolean home, boolean nether) {
        int n = ++value;
        server().submit(() -> {
            UIState hud = EnderFrameAPI.get().findState("travel_hud");
            hud.set("n", n);
            EnderFrameAPI.get().publish("travel:stats", Map.of("n", n));
            for (String id : HUDS) {
                UIState s = EnderFrameAPI.get().findState(id);
                say(s != null && s.viewers().stream().anyMatch(v -> v == player()), "%s: HUD %s を見ているのは、今のプレイヤー", when, id);
            }
        }).join();
        String want = String.valueOf(n);
        say(until(() -> want.equals(text("n")) && want.equals(text("c")), 5000), "%s: HUD に新しい値 %s が届く（状態 %s・チャンネル %s）", when, want, text("n"), text("c"));
        say(on(() -> ClientWebManager.getSession("travel_board") != null), "%s: ワールドの画面と同じページの HUD も残る", when);
        doing(() -> MC.gui.getChat().clearMessages(false));
        doing(() -> showHud(false));
        frames(30);
        sleep(1000);
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                spot(img, when, "オーバーワールドのホログラム", HOME_X, HIGH, home);
                spot(img, when, "ネザーのホログラム", NETHER_X, HIGH, nether);
                spot(img, when, "クライアントの MOD がオーバーワールドに出したホログラム", OWN_X, OWN_Y, home);
            }
        });
        shot("travel-" + n);
        doing(() -> showHud(true));
    }

    private static void spot(NativeImage img, String when, String what, double x, double y, boolean shown) {
        int[] got = pixel(img, x, y - 0.25, NEAR);
        say(near(got, RED, 6) == shown, "%s: %sが%s（%d,%d,%d）", when, what, shown ? "映る" : "映らない", got[0], got[1], got[2]);
    }

    private static String text(String id) {
        return on(() -> {
            SessionContext s = ClientWebManager.getSession("travel_hud");
            return s == null ? "無し" : s.answer(() -> s.element(id) == null ? "" : s.element(id).getTextContent(), () -> "");
        });
    }

    private static void in(String dimension, String... lines) {
        for (String line : lines) command("execute in minecraft:" + dimension + " run " + line);
    }

    private static ResourceKey<Level> level(String dimension) {
        return switch (dimension) {
            case "the_nether" -> Level.NETHER;
            case "the_end" -> Level.END;
            default -> Level.OVERWORLD;
        };
    }

    private static MinecraftServer server() { return MC.getSingleplayerServer(); }

    private static ServerPlayer player() { return server().getPlayerList().getPlayers().getFirst(); }
}
