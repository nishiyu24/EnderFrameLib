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
import static com.nishiyu.enderframelib.devtest.compat.OnPage.read;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.type;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtest.compat.mc.ScreenDraw;
import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import com.nishiyu.enderframelib.devtest.container.SampleMachine;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * アイテムの枠のある画面の実機の確認（{@code -Dcompat.check=container}。EF7-3）: ページの枠にアイテムが並び、
 * 押下・ドラッグ・キーでアイテムが動くことを、サーバーの側の中身で見る。マウスとキーは、Minecraft が窓から受け取る口へ渡す。
 */
final class ContainerCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int LEFT = InputConstants.MOUSE_BUTTON_LEFT, RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;
    private static final Item STONE = Items.COBBLESTONE;
    private static final String FIELD = "#ime-field";

    private ContainerCheck() {}

    static void run() {
        command("clear @a", "kill @e[type=item]", "item replace entity @a container.9 with minecraft:cobblestone 40", "item replace entity @a hotbar.0 with minecraft:diamond 3");
        MC.execute(() -> MC.player.connection.sendCommand("efdev container"));
        if (!until(() -> MC.screen instanceof SampleContainerScreen && at(slot(9)) != null, 10_000)) {
            say(false, "サンプルのコンテナが開かない（%s）", MC.screen);
            return;
        }
        frames(30);
        SampleContainerScreen box = (SampleContainerScreen) MC.screen;
        lined(box, "開いたとき");
        others();
        sizes(box);
        picked();
        dragged();
        keys(box);
        typed(box);
        outside();
        resized(box);
        closed(box);
        machine();
        command("clear @a", "kill @e[type=item]");
    }

    /** 枠の番号ごとに、ページの要素の真ん中を指すと、その番号の枠に当たる。 */
    private static void lined(SampleContainerScreen box, String when) {
        List<Integer> off = IntStream.of(0, 8, 9, 22, 35, 36, 44).filter(i -> {
            move(at(slot(i)));
            return on(() -> box.pointed() == null ? -1 : box.pointed().index) != i;
        }).boxed().toList();
        say(off.isEmpty(), "%s、ページの枠とアイテムの枠がそろう（ずれた枠 %s）", when, off);
        move(at(slot(9)));
        frames(5);
        shot("container-" + (when.equals("開いたとき") ? "open" : "resized")); // アイテム・枠の色・題の説明
    }

    /** ほかの MOD が、画面の背景のすぐ上と、画面の上に描いた物が、そのままの色と所で見える（JEI の一覧もこの口で描く）。 */
    private static void others() {
        Runnable stop = on(() -> ScreenDraw.listen(g -> g.fill(4, 40, 24, 60, 0xFFE00000), g -> g.fill(4, 70, 24, 90, 0xFF00E000)));
        frames(5);
        int[] seen = on(() -> {
            double scale = MC.getWindow().getGuiScale();
            try (var image = Picture.take()) {
                return new int[] {Picture.abgr(image, (int) (14 * scale), (int) (50 * scale)) & 0xFFFFFF, Picture.abgr(image, (int) (14 * scale), (int) (80 * scale)) & 0xFFFFFF};
            }
        });
        shot("container-others");
        doing(stop);
        say(seen[1] == 0x00E000, "ほかの MOD が画面の上に描いた物が見える（%06x）", seen[1]);
        if (ScreenDraw.BEHIND) say(seen[0] == 0x0000E0, "ほかの MOD が背景の上に描いた物が、暗くならない（%06x）", seen[0]);
    }

    /** ページの倍率を変えても、手に持ったアイテムは枠のアイテムと同じ大きさで、ほかの MOD が枠の位置（{@link Slot#x}）へ描く物は枠の上に出る（EF7-4）。 */
    private static void sizes(SampleContainerScreen box) {
        doing(() -> MC.gui.getChat().clearMessages(false)); // ページの外で薄れていくチャットも
        for (float margin : new float[] {0.5f, 0.95f}) {
            doing(() -> box.support().setMarginRatio(margin));
            frames(40);
            move(new double[] {1, 1});
            frames(3);
            double[] from = at(slot(9)), side = at("#side"), over = {Math.round(side[0]), Math.round(side[1] + side[1] - at("#lookup")[1])};
            click(from);
            until(() -> carried() == 40, 2000);
            move(over);
            frames(5);
            int[] hand = around(over, () -> move(new double[] {1, 1}));
            sleep(400); // 前の押下と続けて、2 回押したと数えない
            int[] item = around(from, () -> {
                click(from);
                until(() -> carried() == 0, 2000);
                move(new double[] {1, 1});
                frames(5);
            });
            say(hand[0] > 8 && Math.abs(hand[0] - item[0]) <= 1 && Math.abs(hand[1] - item[1]) <= 1, "ページの幅 %d で、手に持ったアイテムが、枠のアイテムと同じ大きさ（%d×%d と %d×%d 画素）",
                    box.getXSize(), hand[0], hand[1], item[0], item[1]);
            Runnable stop = on(() -> ScreenDraw.listen(g -> {}, g -> {
                Slot slot = box.getMenu().getSlot(22);
                int x = box.getGuiLeft() + slot.x, y = box.getGuiTop() + slot.y;
                g.fill(x, y, x + 2, y + 2, 0xFFE00000);
            }));
            frames(3);
            double scale = on(() -> MC.getWindow().getGuiScale()), corner = 8 * box.getGuiScaleFactor();
            double[] empty = at(slot(22));
            int seen = on(() -> {
                try (var image = Picture.take()) {
                    return Picture.abgr(image, (int) ((empty[0] - corner + 1) * scale), (int) ((empty[1] - corner + 1) * scale)) & 0xFFFFFF;
                }
            });
            shot("container-margin-" + (int) (margin * 100));
            doing(stop);
            sleep(400);
            say(seen == 0x0000E0, "ほかの MOD が枠の位置へ描いた物が、ページの枠の角に出る（%06x）", seen);
        }
    }

    /** {@code task} の前と後で、{@code gui} の周りの違う画素の、幅と高さ。 */
    private static int[] around(double[] gui, Runnable task) { // ページの外で雲が動くので、わずかな色の差は数えない
        int[][] before = on(() -> part(gui));
        task.run();
        frames(5);
        int[][] after = on(() -> part(gui));
        int left = before.length, right = -1, top = before.length, bottom = -1;
        for (int y = 0; y < before.length; y++) {
            for (int x = 0; x < before.length; x++) {
                if (alike(before[y][x], after[y][x])) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
            }
        }
        return new int[] {right - left + 1, bottom - top + 1};
    }

    private static boolean alike(int a, int b) {
        for (int shift = 0; shift < 24; shift += 8) if (Math.abs((a >> shift & 0xFF) - (b >> shift & 0xFF)) > 12) return false;
        return true;
    }

    private static int[][] part(double[] gui) {
        int size = 80, scale = (int) MC.getWindow().getGuiScale();
        int[][] out = new int[size][size];
        try (var image = Picture.take()) {
            for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) out[y][x] = Picture.abgr(image, (int) (gui[0] * scale) - size / 2 + x, (int) (gui[1] * scale) - size / 2 + y);
        }
        return out;
    }

    private static void picked() {
        click(at(slot(9)));
        say(until(() -> count(9) == 0 && carried() == 40, 2000), "左クリックでアイテムを全部持つ（枠 %d、手 %d）", count(9), carried());
        move(at("#title"));
        frames(3);
        shot("container-carried");
        click(at(slot(0)));
        say(until(() -> count(0) == 40 && carried() == 0, 2000), "箱の枠へ置ける（枠 %d、手 %d）", count(0), carried());
        click(at(slot(0)), RIGHT, false);
        say(until(() -> count(0) == 20 && carried() == 20, 2000), "右クリックは半分を持つ（枠 %d、手 %d）", count(0), carried());
        click(at(slot(1)), RIGHT, false);
        say(until(() -> count(1) == 1 && carried() == 19, 2000), "持って右クリックすると 1 つ置く（枠 %d、手 %d）", count(1), carried());
        click(at(slot(1)));
        say(until(() -> count(1) == 20 && carried() == 0, 2000), "残りを重ねて置ける（枠 %d、手 %d）", count(1), carried());
        if (!OsInput.SHIFT) return;
        click(at(slot(1)), LEFT, true);
        say(until(() -> count(1) == 0 && total() == 40, 2000), "Shift を押してクリックすると、持ち物へ移る（枠 %d、全部で %d）", count(1), total());
        click(at(slot(44)), LEFT, true);
        say(until(() -> count(0) == 40, 2000), "持ち物から Shift を押してクリックすると、箱へ戻る（枠 %d）", count(0));
        click(at(slot(0)), RIGHT, false);
        click(at(slot(1)));
    }

    /** 押したまま枠の上を通ると、通った枠へ等しく分ける。続けて 2 回押すと、同じアイテムを集める。 */
    private static void dragged() {
        sleep(400); // 前の押下と続けて、2 回押したと数えない
        click(at(slot(1)));
        until(() -> carried() == 20, 2000);
        double[] start = at(slot(2));
        move(start);
        doing(() -> OsInput.mouse(LEFT, true));
        move(new double[] {start[0] + 2, start[1]}); // 本物のマウスは、押した枠の中でも動く。枠は、動いた知らせで加わる
        for (int i : new int[] {3, 4}) {
            move(at(slot(i)));
            frames(3);
        }
        doing(() -> OsInput.mouse(LEFT, false));
        say(until(() -> count(2) == 6 && count(3) == 6 && count(4) == 6 && carried() == 2, 2000), "押したまま 3 つの枠を通ると、6 つずつに分ける（%d・%d・%d、手 %d）",
                count(2), count(3), count(4), carried());
        click(at(slot(5)));
        until(() -> carried() == 0, 2000);
        sleep(400);
        double[] on = at(slot(2));
        move(on);
        doing(() -> {
            for (int i = 0; i < 2; i++) {
                OsInput.mouse(LEFT, true);
                OsInput.mouse(LEFT, false);
            }
        });
        say(until(() -> carried() == 40, 2000), "続けて 2 回押すと、同じアイテムを全部集める（手 %d）", carried());
        click(at(slot(0)));
        until(() -> count(0) == 40, 2000);
    }

    /** アイテムの枠を指して、数字のキーで手に持つ所と入れ替え、捨てるキーで 1 つ捨てる。 */
    private static void keys(SampleContainerScreen box) {
        move(at(slot(0)));
        press(InputConstants.KEY_1, (char) 0);
        say(until(() -> count(0, Items.DIAMOND) == 3 && count(36) == 40, 2000), "数字の 1 で、手に持つ所の 1 番と入れ替わる（箱 %s）", name(0));
        press(InputConstants.KEY_1, (char) 0);
        until(() -> count(0) == 40, 2000);
        press(InputConstants.KEY_Q, (char) 0);
        say(until(() -> count(0) == 39, 2000) && MC.screen == box, "捨てるキーで 1 つ捨てる（枠 %d）", count(0));
    }

    /** ページの欄へ打つ間は、アイテムの枠を指していても、キーはアイテムに効かず、画面も閉じない。 */
    private static void typed(SampleContainerScreen box) {
        click(at(FIELD));
        move(at(slot(0)));
        type(InputConstants.KEY_Q, 'q');
        type(InputConstants.KEY_1, '1');
        type(InputConstants.KEY_E, 'e');
        sleep(300);
        String value = read(s -> ((HTMLInputElement) s.dom().querySelector(FIELD)).getValue(), "?");
        say("q1e".equals(value) && MC.screen == box && count(0) == 39, "欄に打つ間、キーはアイテムに効かず、画面も閉じない（「%s」、枠 %d、画面 %s）", value, count(0),
                MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        shot("container-typed");
        click(at("#title")); // 欄を離れる
    }

    private static void outside() {
        click(at(slot(0)));
        until(() -> carried() == 39, 2000);
        click(new double[] {4, 4});
        say(until(() -> carried() == 0 && total() == 0, 2000), "画面の外で押すと、持っているアイテムを捨てる（手 %d）", carried());
        command("kill @e[type=item]", "item replace entity @a container.9 with minecraft:cobblestone 40");
        until(() -> count(9) == 40, 2000);
        frames(5);
    }

    private static void resized(SampleContainerScreen box) {
        doing(() -> MC.getWindow().setWindowed(960, 600));
        sleep(700);
        frames(10);
        lined(box, "窓を小さくしたとき");
        doing(() -> MC.getWindow().setWindowed(1280, 720));
        sleep(700);
        frames(10);
    }

    /** 閉じるとページも閉じ、箱の中身は戻る。 */
    private static void closed(SampleContainerScreen box) {
        click(at(slot(9)));
        click(at(slot(0)));
        until(() -> count(0) == 40, 2000);
        String session = box.getWebSessionId();
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null, 3000), "Esc で閉じる（%s）", MC.screen);
        // サーバーも閉じるまで待つ。26 のサーバーは「閉じた」を次の tick まで待たせ、その間のコマンドを先に動かすので、すぐ次を開くと、それが閉じる
        say(until(() -> server(p -> p.containerMenu == p.inventoryMenu && p.getInventory().countItem(STONE) == 40), 2000), "サーバーも閉じて、箱のアイテムが持ち物へ戻る（%d）",
                (int) server(p -> p.getInventory().countItem(STONE)));
        say(until(() -> on(() -> ClientWebManager.getSession(session)) == null, 3000), "ページも閉じる");
    }

    /** サーバーの値とテンプレートで動く画面: 値が届き、ボタンがサーバーへ届く。 */
    private static void machine() {
        MC.execute(() -> MC.player.connection.sendCommand("efdev machine"));
        if (!until(() -> MC.screen instanceof SampleMachine.MachineScreen && at("#press") != null, 10_000)) {
            say(false, "機械のサンプルが開かない（%s）", MC.screen);
            return;
        }
        int first = number("#count");
        say(until(() -> number("#count") > first, 5000), "サーバーの値が、開いている間も届く（%d → %d）", first, number("#count"));
        var threads = ((SampleMachine.MachineScreen) MC.screen).watchedOn;
        say(threads.equals(java.util.Set.of("Render thread")), "値の見張りは Minecraft のスレッドで動く（%s）", threads);
        int before = number("#pressed");
        click(at("#press"));
        say(until(() -> number("#pressed") == before + 1, 3000), "ページのボタンがサーバーへ 1 回届く（%d → %d）", before, number("#pressed"));
        frames(5);
        shot("container-machine");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
    }

    // ------------------------------------------------------------------ ツール

    private static String slot(int index) { return "[data-slot='" + index + "']"; }

    private static int number(String selector) {
        String text = text(selector);
        return text.matches("\\d+") ? Integer.parseInt(text) : 0; // 値が届く前は空
    }

    /** サーバーの側の、枠の丸石の数。 */
    private static int count(int index) { return count(index, STONE); }

    private static int count(int index, Item item) {
        return server(p -> p.containerMenu.slots.size() <= index ? -1 : amount(p.containerMenu.getSlot(index).getItem(), item));
    }

    private static String name(int index) { return server(p -> BuiltInRegistries.ITEM.getKey(p.containerMenu.getSlot(index).getItem().getItem()).toString()); }

    private static int carried() { return server(p -> amount(p.containerMenu.getCarried(), STONE)); }

    /** サーバーの側の、箱と持ち物にある丸石の数。 */
    private static int total() { return server(p -> p.containerMenu.slots.stream().mapToInt(s -> amount(s.getItem(), STONE)).sum()); }

    private static int amount(ItemStack stack, Item item) { return stack.is(item) ? stack.getCount() : 0; }

    private static <T> T server(java.util.function.Function<ServerPlayer, T> read) {
        var server = MC.getSingleplayerServer();
        return server.submit(() -> read.apply(server.getPlayerList().getPlayers().getFirst())).join();
    }
}
