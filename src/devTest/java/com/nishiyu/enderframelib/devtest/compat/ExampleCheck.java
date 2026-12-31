package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.click;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.PageMenuScreen;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.fml.ModList;

import java.util.Optional;

/**
 * サンプルの MOD（{@code examples/tiny-quarry}。EF11-4）の実機の確認（{@code compat.check=example}。組んだ JAR を起動先の {@code mods/} に置く）:
 * KubeJS があれば、スクリプトの一式も見る。ワールドの鉱石を右クリックして掘り、台座からページを開き、押して掘り、買う。ページの 3D とワールドの鉱石が、買った物に合わせて変わる。
 */
final class ExampleCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String AT = "0 -60 -2";

    private ExampleCheck() {}

    static void run() {
        if (ModList.get().isLoaded("tinyquarry")) mod();
        if (ModList.get().isLoaded("kubejs")) scripts();
    }

    private static void mod() {
        command("gamemode survival @a", "setblock " + AT + " tinyquarry:quarry", "tp @a 0.5 -60 0.5 180 23");
        sleep(500);
        frames(30);
        shot("example-block");
        for (int i = 0; i < 3; i++) use();
        shot("example-dug");
        command("tp @a 0.5 -60 0.5 180 41"); // 台座を見る
        sleep(500);
        use();
        if (!say2(until(() -> MC.screen instanceof UiScreen && at("#dig") != null, 10_000), "台座の右クリックで、ページが開く（%s）", MC.screen)) return;
        say(until(() -> "3".equals(text("#ore")), 3000), "ワールドで掘った数が、ページに出る（%s）", text("#ore"));
        say(at("mc-entity[entity*='villager']") == null && at("mc-entity[entity*='golem']") == null, "作業員もドリルも無い間は、村人とゴーレムが出ない");
        frames(60);
        shot("example-page");
        for (int i = 0; i < 8; i++) click(at("#dig"));
        say(until(() -> "11".equals(text("#ore")), 3000), "ページの鉱石を押しても掘れる（%s）", text("#ore"));
        buy("miner");
        buy("pickaxe");
        say(until(() -> "1".equals(text("#ore")) && "2".equals(text("#perHit")), 3000), "足りない物は買えず、足りる物は買える（%s、1 回 %s）", text("#ore"), text("#perHit"));

        command("data merge block " + AT + " {ore: 50000L}");
        until(() -> text("#ore").endsWith("K"), 3000);
        for (int i = 0; i < 4; i++) for (String upgrade : new String[] {"pickaxe", "miner", "miner", "drill"}) buy(upgrade);
        buy("vein");
        buy("vein");
        say(until(() -> "432".equals(text("#perSecond")) && "54".equals(text("#perHit")), 3000), "続けて買える（1 秒 %s、1 回 %s）", text("#perSecond"), text("#perHit"));
        say(until(() -> at("mc-entity[entity*='villager']") != null && at("mc-entity[entity*='golem']") != null, 3000), "雇うと、村人とゴーレムが出る");
        frames(60);
        shot("example-grown");
        String before = text("#ore");
        say(until(() -> !before.equals(text("#ore")), 3000), "作業員とドリルが、開いている間も掘る（%s → %s）", before, text("#ore"));

        command("data merge block " + AT + " {ore: 9000000000L, pickaxe: 25, miner: 16, drill: 16, vein: 6}");
        say(until(() -> text("#ore").endsWith("B") && "18.95K".equals(text("#perHit")), 3000), "全部を最大にした姿（%s、1 回 %s）", text("#ore"), text("#perHit"));
        frames(60);
        shot("example-max");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
        say(until(() -> on(() -> MC.level.getBlockState(new BlockPos(0, -60, -2)).toString()).contains("vein=6"), 3000), "ワールドの鉱石も替わる");
        command("tp @a 0.5 -60 0.5 180 23");
        sleep(500);
        frames(30);
        shot("example-block-max");
        command("setblock " + AT + " air", "tp @a 0.5 -60 0.5 0 0", "gamemode creative @a");
    }

    /** KubeJS の一式（{@code examples/kubejs}。{@code -PefKubejs}）: 画面と HUD、アイテムを売る容れ物、ワールドの画面。 */
    private static void scripts() {
        command("ef hud clear @a", "clear @a", "gamemode survival @a", "item replace entity @a hotbar.0 with minecraft:diamond 6", "tp @a 0.5 -60 0.5 0 0");
        ask("quarry");
        if (!say2(until(() -> MC.screen instanceof UiScreen && "0".equals(text("#ore")), 10_000), "スクリプトのコマンドで、画面が開く（%s）", MC.screen)) return;
        for (int i = 0; i < 12; i++) click(at("#dig"));
        buy("pickaxe");
        say(until(() -> "2".equals(text("#ore")), 3000), "掘って買える（%s）", text("#ore"));
        frames(60);
        shot("example-kube-screen");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
        frames(20);
        shot("example-kube-hud");
        ask("quarry cart");
        say(until(() -> MC.screen instanceof PageMenuScreen && at("[data-slot='32']") != null, 10_000), "容れ物が開く（%s）", MC.screen);
        frames(20);
        click(at("[data-slot='32']"));
        click(at("[data-slot='1']"));
        say(until(() -> "1200".equals(text("#worth")), 3000), "入れたアイテムの値打ちが出る（%s）", text("#worth"));
        shot("example-kube-cart");
        click(at("#sell"));
        say(until(() -> "0".equals(text("#worth")), 3000) && on(() -> MC.player.containerMenu.getSlot(1).getItem().isEmpty()), "売ると、枠が空になる");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
        ask("quarry board");
        sleep(1500);
        frames(60);
        doing(() -> CompatCheck.showHud(false));
        frames(3);
        shot("example-kube-board");
        doing(() -> CompatCheck.showHud(true));
        SessionContext board = on(() -> Optional.ofNullable(ClientWebManager.getSession("quarry_board"))).orElse(null);
        String row = board == null ? "" : board.answer(() -> Optional.ofNullable(board.dom().querySelector(".row b")).map(e -> e.getTextContent()).orElse(""), () -> "");
        say("1.2K".equals(row), "ワールドの画面に、売った分まで入った順位が出る（%s）", row);
        command("ef hud clear @a", "clear @a", "gamemode creative @a");
    }

    /** プレイヤーとして打つコマンド。 */
    private static void ask(String line) { doing(() -> MC.player.connection.sendCommand(line)); }

    private static void use() {
        doing(() -> KeyMapping.click(MC.options.keyUse.getKey()));
        sleep(300);
    }

    private static void buy(String upgrade) {
        click(at("[onclick='server:buy:" + upgrade + "']"));
        frames(3);
    }

    private static boolean say2(boolean good, String what, Object... args) {
        say(good, what, args);
        return good;
    }
}
