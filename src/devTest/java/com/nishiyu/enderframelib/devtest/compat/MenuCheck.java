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
import static com.nishiyu.enderframelib.devtest.compat.OnPage.move;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;

import com.nishiyu.enderframelib.devtools.game.Inside;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.gui.PageMenuScreen;
import com.nishiyu.enderframelib.devtest.compat.mc.Narration;
import com.nishiyu.enderframelib.devtest.container.SampleCrusher;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.NarratorStatus;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * メニューの型を書かずに開いた、アイテムの枠のあるページの実機の確認（{@code -Dcompat.check=menu}。EF11-3）: サンプルの機械（{@link SampleCrusher}）を
 * 開き、アイテムを入れ、動く値を見て、できた物を取る。続けて、その人だけのページ（閉じるとアイテムが戻る）と、窓に入らない大きさのページを見る。
 */
final class MenuCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String BAG = "<title>サンプルの袋</title><style>body{margin:0;padding:7px;background:#c6c6c6;font:9px sans-serif}p{margin:0 0 4px}"
            + ".mc-slot{width:18px;height:18px;box-sizing:border-box;background:#8b8b8b;border:1px solid #373737}</style>"
            + "<p id='who'>%s</p><mc-slot-grid cols='3' rows='1' start='0'></mc-slot-grid><p id='n'>{{n}}</p><mc-inventory start='3'></mc-inventory>";

    private MenuCheck() {}

    static void run() {
        int scale = on(() -> MC.options.guiScale().get());
        command("clear @a", "kill @e[type=item]", "item replace entity @a hotbar.0 with minecraft:cobblestone 3", "item replace entity @a hotbar.1 with minecraft:coal 2");
        machine();
        bag();
        doing(() -> {
            MC.options.guiScale().set(3); // 426×240
            MC.resizeDisplay();
        });
        large();
        doing(() -> {
            MC.options.guiScale().set(scale);
            MC.resizeDisplay();
        });
        command("clear @a", "kill @e[type=item]");
    }

    private static void machine() {
        MC.execute(() -> MC.player.connection.sendCommand("efdev crusher"));
        if (!opened(slot(30))) return;
        lined(39, 1, 176, 166);
        shot("menu-machine");

        click(at(slot(30))); // 丸石（ホットバーの 0）
        until(() -> carried().getCount() == 3, 2000);
        click(at(slot(0)));
        boolean seen = on(() -> MC.player.containerMenu.getSlot(0).hasItem());
        sleep(300);
        say(!seen && item(0).isEmpty() && carried().getCount() == 3, "燃料の枠は丸石を断り、一瞬も入って見えない（枠 %s、手 %s）", item(0), carried());
        click(at(slot(1)));
        say(until(() -> item(1).getCount() == 3 && carried().isEmpty(), 2000), "材料の枠へ入る（%s）", item(1));
        click(at(slot(31)));
        until(() -> carried().getCount() == 2, 2000);
        click(at(slot(0)));
        say(until(() -> !"0".equals(text("#progress")), 4000), "動くと、進み具合がページに出る（%s）", text("#progress"));
        shot("menu-working");
        say(until(() -> "3".equals(text("#crushed")), 10_000) && item(2).getCount() == 3, "3 つ砕く（%s、枠 %s）", text("#crushed"), item(2));
        click(at("#reset"));
        say(until(() -> "0".equals(text("#crushed")), 3000), "ページのボタンがサーバーへ届く（%s）", text("#crushed"));
        sleep(400);
        click(at(slot(2)));
        say(until(() -> carried().getCount() == 3 && item(2).isEmpty(), 2000), "できた物を取れる（%s）", carried());
        click(at(slot(2)));
        sleep(300);
        say(item(2).isEmpty() && carried().getCount() == 3, "できた物の枠へは戻せない（枠 %s、手 %s）", item(2), carried());
        click(at(slot(5)));
        until(() -> carried().isEmpty(), 2000);
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null && on(() -> server().containerMenu == server().inventoryMenu), 3000), "Esc で、サーバーのメニューも閉じる（%s）", MC.screen);
    }

    /** その人だけのページ。開いたまま別のページを開くと、前のページは閉じて、入れたアイテムが戻る。 */
    private static void bag() {
        AtomicInteger closed = new AtomicInteger(), number = new AtomicInteger(5);
        SimpleContainer first = new SimpleContainer(3), second = new SimpleContainer(3);
        onServer(player -> EnderFrameAPI.get().open(player, Ui.html(BAG.formatted("first")), PageMenu.create().slots(first).giveBack(first)
                .value("n", number::get).onClose(by -> closed.incrementAndGet()).size(176, 150)));
        if (!opened(slot(5))) return;
        say(until(() -> "5".equals(text("#n")), 2000), "その人だけのページに、値が出る（%s）", text("#n"));
        number.set(6);
        say(until(() -> "6".equals(text("#n")), 2000), "値が変わると、ページも変わる（%s）", text("#n"));
        GameNarrator narrator = MC.getNarrator();
        doing(() -> {
            Inside.set(Minecraft.class, "narrator", MC, new Narration(heard -> {})); // 声は出さない
            MC.options.narrator().set(NarratorStatus.SYSTEM);
        });
        say(until(() -> on(() -> MC.screen.getNarrationMessage().getString()).equals("サンプルの袋"), 3000), "ページの題を読み上げる（%s）", on(() -> MC.screen.getNarrationMessage().getString()));
        doing(() -> {
            MC.options.narrator().set(NarratorStatus.OFF);
            Inside.set(Minecraft.class, "narrator", MC, narrator);
        });
        click(at(slot(5))); // 機械で取った砂利
        until(() -> carried().getCount() == 3, 2000);
        click(at(slot(0)));
        until(() -> first.getItem(0).getCount() == 3, 2000);
        onServer(player -> EnderFrameAPI.get().open(player, Ui.html(BAG.formatted("second")).allowZoom(), PageMenu.create().slots(second).giveBack(second).size(176, 150)));
        say(until(() -> "second".equals(text("#who")), 5000) && closed.get() == 1 && first.isEmpty() && total("gravel") == 3,
                "開いたまま別のページを開くと、前のページが閉じてアイテムが戻る（%s、閉じた回数 %d、砂利 %d）", text("#who"), closed.get(), total("gravel"));
        lined(39, 1, 176, 150);
        shot("menu-bag");
        zoomed();
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null, 3000), "Esc で閉じる");
    }

    /** プレイヤーがページを縮めても（EF14-4）、枠のアイテムがそろい、見えている所で持てる。 */
    private static void zoomed() {
        PageMenuScreen screen = (PageMenuScreen) MC.screen;
        for (int i = 0; i < 2; i++) ZoomCheck.wheel(screen.getWebSessionId(), -1);
        until(() -> on(screen::getXSize) < 150, 2000);
        frames(30);
        lined(39, 0.8, 176, 150);
        int gravel = on(() -> IntStream.range(3, 39).filter(i -> screen.getMenu().getSlot(i).getItem().getCount() == 3).findFirst().orElse(3));
        click(at(slot(gravel)));
        boolean taken = until(() -> carried().getCount() == 3, 2000);
        shot("menu-zoomed");
        sleep(400);
        click(at(slot(gravel)));
        say(taken && until(() -> carried().isEmpty(), 2000), "縮めたページでも、枠のアイテムを持って戻せる（枠 %d）", gravel);
        doing(() -> OsInput.key(InputConstants.KEY_0, InputConstants.PRESS, 2));
        doing(() -> OsInput.key(InputConstants.KEY_0, InputConstants.RELEASE, 2));
        say(until(() -> on(screen::getXSize) == 176, 2000), "Ctrl+0 で元の大きさ");
    }

    /** 窓に入らないページは縮めて、枠のアイテムもそろう。 */
    private static void large() {
        SimpleContainer items = new SimpleContainer(3);
        onServer(player -> EnderFrameAPI.get().open(player, Ui.html(BAG.formatted("large")), PageMenu.create().slots(items).size(300, 320)));
        if (!opened(slot(5))) return;
        double fits = on(() -> MC.screen.height) / 320.0;
        lined(39, fits, 300, 320);
        shot("menu-large");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
    }

    private static boolean opened(String slot) {
        boolean open = until(() -> MC.screen instanceof PageMenuScreen && at(slot) != null, 10_000);
        if (!open) say(false, "ページが開かない（%s）", MC.screen);
        frames(30);
        return open;
    }

    /** ページの大きさが {@code scale} 倍で、枠の番号ごとに、ページの要素の真ん中が、その番号の枠の真ん中。 */
    private static void lined(int slots, double scale, int width, int height) {
        PageMenuScreen screen = (PageMenuScreen) MC.screen;
        List<Integer> off = IntStream.range(0, slots).filter(i -> {
            double[] on = at(slot(i));
            Slot slot = screen.getMenu().getSlot(i);
            return Math.abs(screen.getGuiLeft() + slot.x + 8 * scale - on[0]) > 1 || Math.abs(screen.getGuiTop() + slot.y + 8 * scale - on[1]) > 1;
        }).boxed().toList();
        say(off.isEmpty() && Math.abs(screen.getXSize() - width * scale) <= 1 && Math.abs(screen.getYSize() - height * scale) <= 1,
                "ページの大きさが %d×%d の %.2f 倍で、アイテムの枠がページの枠にそろう（%d×%d、ずれた枠 %s）", width, height, scale, screen.getXSize(), screen.getYSize(), off);
        move(new double[] {1, 1});
    }

    private static String slot(int index) { return "[data-slot=\"" + index + "\"]"; }

    private static ServerPlayer server() { return MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); }

    private static void onServer(Consumer<ServerPlayer> task) { MC.getSingleplayerServer().submit(() -> task.accept(server())).join(); }

    private static ItemStack item(int index) { return MC.getSingleplayerServer().submit(() -> server().containerMenu.getSlot(index).getItem().copy()).join(); }

    private static ItemStack carried() { return MC.getSingleplayerServer().submit(() -> server().containerMenu.getCarried().copy()).join(); }

    private static int total(String item) {
        return MC.getSingleplayerServer().submit(() -> server().getInventory().countItem(BuiltInRegistries.ITEM.stream()
                .filter(each -> BuiltInRegistries.ITEM.getKey(each).getPath().equals(item)).findFirst().orElseThrow())).join();
    }
}
