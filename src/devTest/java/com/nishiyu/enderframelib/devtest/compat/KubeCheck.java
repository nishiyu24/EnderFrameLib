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
import com.nishiyu.enderframelib.client.renderer.HudList;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * KubeJS の見本の台本（{@code src/devTest/kubejs}）が作る頁の、実機の確認（{@code -PefKubejs -PefJvm=compat.check=kubejs}。EF12-2）: 店の画面で買い、
 * HUD を 2 つ出して片方だけ消し、コンテナを閉じて前の画面へ戻り、世界の画面とホログラムを見る。
 */
final class KubeCheck {
    private static final Minecraft MC = Minecraft.getInstance();

    private KubeCheck() {}

    static void run() {
        command("clear @a", "gamemode survival @a", "item replace entity @a hotbar.0 with minecraft:coal 20");
        say(on(HudList::shown).size() == 1, "入ったときに台本が出した HUD が、出たまま（%s）", on(HudList::shown));
        shot("kube-hello");
        command("ef hud clear @a");
        frames(10);
        shop();
        huds();
        box();
        world();
        command("clear @a", "tp @a 0.5 -60 0.5 0 0");
    }

    private static void shop() {
        kube("shop");
        if (!say2(until(() -> MC.screen instanceof UiScreen && "10".equals(text("#coins")), 10_000), "台本のコマンドで店が開き、値が出る（%s）", text("#coins"))) return;
        frames(30);
        List<String> rows = names();
        say(rows.equals(List.of("Apple", "Bread")), "一覧の行が出る（%s）", rows);
        shot("kube-shop");
        click(at("[onclick='server:buy:minecraft:bread']"));
        say(until(() -> "5".equals(text("#coins")), 5000), "行のボタンで買える（%s、%s）", text("#coins"), text("#said"));
        shot("kube-bought");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
    }

    private static List<String> names() {
        return OnPage.read(s -> {
            List<String> out = new ArrayList<>();
            for (var row : s.dom().querySelectorAll(".row span")) out.add(row.getTextContent());
            return out;
        }, List.of());
    }

    private static void huds() {
        kube("hud");
        say(until(() -> on(HudList::shown).size() == 2, 5000), "HUD が 2 つ出る（%d）", on(HudList::shown).size());
        frames(40);
        shot("kube-hud");
        kube("nohud");
        say(until(() -> on(HudList::shown).size() == 1, 5000), "名前を指した HUD だけ消える（%d）", on(HudList::shown).size());
        command("ef hud clear @a");
        frames(10);
    }

    private static void box() {
        kube("box");
        if (!say2(until(() -> MC.screen instanceof PageMenuScreen && at("[data-slot='30']") != null, 10_000), "コンテナが開く（%s）", MC.screen)) return;
        frames(30);
        click(at("[data-slot='30']")); // 石炭（ホットバーの 0）
        until(() -> on(() -> MC.player.containerMenu.getCarried().getCount()) == 20, 2000);
        click(at("[data-slot='0']"));
        say(until(() -> "16".equals(text("#coal")), 3000) && on(() -> MC.player.containerMenu.getCarried().getCount()) == 4, "台本の決めた数だけ入り、値が追う（%s）", text("#coal"));
        click(at("[data-slot='30']"));
        click(at("#make"));
        say(until(() -> on(() -> MC.player.containerMenu.getSlot(2).getItem().getCount()) == 3, 3000), "頁のボタンで、台本が品物を作る");
        shot("kube-box");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen instanceof UiScreen && "10".equals(text("#coins")), 5000), "閉じると、onClose の開いた店が残る（%s）", MC.screen);
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null, 3000) && until(() -> on(() -> MC.player.getInventory().countItem(net.minecraft.world.item.Items.COAL)) == 20, 2000), "箱の品物が手元へ戻る");
    }

    private static void world() {
        command("tp @a 0.5 -60 0.5 180 14"); // 「次へ」のボタンを見下ろす
        sleep(500);
        kube("world");
        say(until(() -> "1".equals(shown("kubetest:round")), 10_000), "世界の画面に、台本の値が出る（%s）", shown("kubetest:round"));
        frames(60);
        sleep(1000);
        doing(() -> CompatCheck.showHud(false));
        frames(3);
        shot("kube-world");
        doing(() -> CompatCheck.showHud(true));
        doing(() -> KeyMapping.click(MC.options.keyUse.getKey()));
        say(until(() -> "2".equals(shown("kubetest:round")), 5000), "世界の画面のボタンを右クリックすると、台本の受け手が値を進める（%s）", shown("kubetest:round"));
        kube("noworld");
        sleep(1000);
        say(on(() -> MC.level.getBlockState(new net.minecraft.core.BlockPos(-1, -60, -4)).isAir()), "台本で、画面のブロックを片付ける");
        frames(10);
        shot("kube-world-gone");
    }

    /** 世界に映している頁 {@code id} の、回の数字。 */
    private static String shown(String id) {
        SessionContext page = on(() -> ClientWebManager.getSession(id));
        return page == null ? "" : page.answer(() -> Optional.ofNullable(page.element("round")).map(e -> e.getTextContent()).orElse(""), () -> "");
    }

    private static void kube(String name) { MC.execute(() -> MC.player.connection.sendCommand("kubetest " + name)); }

    private static boolean say2(boolean good, String what, Object... args) {
        say(good, what, args);
        return good;
    }
}
