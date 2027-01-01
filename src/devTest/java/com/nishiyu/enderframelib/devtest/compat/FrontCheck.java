package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.renderer.HudList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.MinecraftServer;

/**
 * 画面の手前に出る HUD と通知の実機の確認（{@code -Dcompat.check=front}。EF14-3）: 窓を覆う不透明なページを出し、画素で、画面の手前か後ろかを見る。クリックと
 * キーは、本物の入力の口から送り、下の画面が受けることを見る。
 */
final class FrontCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String ID = "fronttest:cover";
    /** ページの色。ほかの物には無い。 */
    private static final int PINK = 0xFF00FF;

    private FrontCheck() {}

    static void run() {
        // クリエイティブだと、Minecraft が持ち物の画面を別の画面に差し替える
        command("gamemode survival @a", "clear @a", "tp @a 0.5 -60 0.5 0 0", "item replace entity @a[limit=1] hotbar.0 with minecraft:diamond");
        doing(() -> CompatCheck.showHud(true));
        try {
            steps();
        } finally {
            doing(() -> MC.setScreen(null));
            command("ef hud clear @a", "clear @a", "gamemode creative @a");
        }
    }

    private static void steps() {
        cover(HudOptions.DEFAULT);
        say(until(FrontCheck::covered, 5000), "画面が無ければ、HUD のページが見える");
        inventory();
        say(!covered(), "ふつうの HUD のページは、持ち物の画面の後ろ");
        doing(() -> MC.setScreen(null));

        cover(HudOptions.front());
        frames(5);
        say(covered(), "手前に出すページも、画面が無ければ HUD の所に見える");
        inventory();
        say(until(FrontCheck::covered, 3000), "持ち物の画面の手前に出る");
        shot("front-0-inventory");
        click();
        say(until(() -> on(() -> !MC.player.containerMenu.getCarried().isEmpty()), 2000), "手前のページの上からでも、下の枠のアイテムを持てる");
        sleep(500); // 続けて押すと、同じアイテムを集めるダブルクリックになる
        click();
        say(until(() -> on(() -> MC.player.containerMenu.getCarried().isEmpty()), 2000), "もう一度押すと、枠に戻る");

        doing(() -> CompatCheck.key(InputConstants.KEY_F9));
        say(until(() -> !covered(), 2000) && on(() -> MC.screen instanceof InventoryScreen), "キーを押すと、画面の後ろに下がる");
        doing(() -> CompatCheck.key(InputConstants.KEY_F9));
        say(until(FrontCheck::covered, 2000), "もう一度押すと、手前に戻る");

        doing(() -> MC.setScreen(new PauseScreen(true)));
        frames(5);
        say(!covered(), "ゲームのメニューの手前には出ない");
        shot("front-1-menu");
        doing(() -> MC.setScreen(null));

        command("ef hud clear @a");
        until(() -> on(() -> HudList.shown().isEmpty()), 3000);
        inventory();
        cover(HudOptions.notice(2));
        say(until(FrontCheck::covered, 3000), "持ち物の画面を開いたまま、通知が手前に出る");
        long from = System.currentTimeMillis();
        boolean gone = until(() -> !covered(), 5000);
        long ms = System.currentTimeMillis() - from;
        say(gone && ms > 1500 && ms < 2700, "通知は 2 秒で消える（%d ms）", ms);
        say(on(() -> HudList.shown().isEmpty()), "消えた通知は、一覧にも残らない");
    }

    /** サーバーから、窓を覆うページを出す。 */
    private static void cover(HudOptions options) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> EnderFrameAPI.get().hud(server.getPlayerList().getPlayers().getFirst(),
                Ui.html("<style>html,body{margin:0;height:100%;background:#ff00ff}</style>").session(ID), options)).join();
        until(() -> on(() -> HudList.shown().contains(ID)), 3000);
    }

    private static void inventory() {
        until(() -> on(() -> !MC.player.isCreative()), 3000);
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        frames(5);
    }

    /** 窓の真ん中の近くが、ページの色か。 */
    private static boolean covered() {
        WindowShot window = WindowShot.take();
        return window.at(window.width() / 2 + 7, window.height() / 2 - 11) == PINK;
    }

    /** 持ち物の画面の、ホットバーの 1 番の枠を押す（画面は 176×166 で、枠は左下）。 */
    private static void click() {
        OnPage.click(on(() -> new double[] {(MC.screen.width - 176) / 2.0 + 16, (MC.screen.height - 166) / 2.0 + 150}));
    }
}
