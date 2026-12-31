package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.NAMED;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.Y;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.as;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.asked;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.both;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.look;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.me;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.press;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.stage;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.frames;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.windows.User32;

/**
 * 中のワールドの HUD と画面の実機の確認（{@link InnerCheck} の段）: 本物の画面と同じ中身で並べて撮る（look）、掛け合わせた操作の後に両側の中身を比べる（desk）、
 * HUD を出したままの時間を測る（deskperf）。{@code mcworld.window=true} なら小さい窓のまま（本物は、窓と同じ大きさのゲームの画面で撮る）。
 */
final class DeskCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Field MOUSE_X = ClientParts.of(MouseHandler.class, "xpos"), MOUSE_Y = ClientParts.of(MouseHandler.class, "ypos");
    private static final BlockPos TABLE = new BlockPos(0, Y, 3);

    private DeskCheck() {}

    static void run(McWorldScreen s) throws IOException {
        if (asked("look")) look(s);
        if (asked("desk")) {
            bag(s);
            chest(s);
            bench(s);
            furnace(s);
            talk(s);
            others(s);
        }
        if (asked("deskperf")) perf(s);
    }

    // ------------------------------------------------------------------ 並べて撮る

    /** 人として・そのワールドで命令を実行する口と、人。 */
    private record Side(String name, Consumer<String> as, String in, Supplier<ServerPlayer> who) { }

    private static final Side REAL = new Side("real", l -> command("execute as @a at @s run " + l), "execute in minecraft:overworld run ", () -> MC.getSingleplayerServer().getPlayerList().getPlayers().get(0)),
            OURS = new Side("ours", InnerCheck::as, NAMED + "run ", InnerCheck::me);

    /** 並べる容れ物（ブロック）。初めの 3 つが合格の対象。 */
    private static final List<String> BLOCKS = List.of("chest[facing=north]{Items:[{Slot:0b,id:\"diamond\",count:3},{Slot:10b,id:\"potion\",count:1,components:{\"potion_contents\":{potion:\"healing\"}}},{Slot:26b,id:\"oak_log\",count:64}]}", "crafting_table",
            "furnace[facing=north,lit=true]{BurnTime:800s,CookTime:100s,CookTimeTotal:200s,Items:[{Slot:0b,id:\"beef\",count:8},{Slot:1b,id:\"coal\",count:4},{Slot:2b,id:\"cooked_beef\",count:2}]}",
            "enchanting_table", "anvil", "beacon", "stonecutter", "brewing_stand", "loom", "cartography_table", "grindstone", "smithing_table", "hopper", "dispenser", "shulker_box", "crafter", "barrel");

    private static final List<String> ITEMS = List.of("hotbar.0 with diamond_sword[damage=700]", "hotbar.1 with golden_pickaxe[enchantments={levels:{\"minecraft:efficiency\":1}}]", "hotbar.2 with potion[potion_contents={potion:\"minecraft:swiftness\"}]",
            "hotbar.3 with leather_boots[dyed_color={rgb:3368703}]", "hotbar.4 with cobblestone 64", "hotbar.5 with creeper_head", "hotbar.6 with red_banner", "hotbar.7 with clock", "hotbar.8 with torch 12", "weapon.offhand with shield",
            "armor.head with iron_helmet", "armor.chest with leather_chestplate[dyed_color={rgb:11546150}]", "inventory.0 with zombie_spawn_egg", "inventory.1 with grass_block 3", "inventory.2 with chest", "inventory.10 with tipped_arrow[potion_contents={potion:\"minecraft:poison\"}] 5",
            "inventory.20 with ender_eye 16", "inventory.26 with bow[damage=100]");

    private static void ready(Side side) {
        side.as.accept("gamemode survival @s");
        command(side.in + "fill -4 " + (Y - 1) + " -4 4 " + (Y + 4) + " 6 minecraft:black_concrete", side.in + "fill -3 " + Y + " -3 3 " + (Y + 3) + " 5 minecraft:air");
        side.as.accept("tp @s 0.5 " + Y + " 0.5 0 0");
        side.as.accept("clear @s");
        side.as.accept("effect clear @s");
        for (String i : ITEMS) side.as.accept("item replace entity @s " + i);
        side.as.accept("effect give @s speed infinite 0 true");
        side.as.accept("experience set @s 0 points");
        side.as.accept("experience set @s 7 levels");
        side.as.accept("experience set @s 9 points");
        server(() -> {
            side.who.get().setHealth(13);
            side.who.get().getFoodData().setFoodLevel(15);
            side.who.get().getInventory().selected = 0;
            return null;
        });
        sleep(1500);
    }

    /** 本物の側。中のワールドを開く前に撮る。 */
    static void real() {
        int w = on(() -> MC.getWindow().getWidth()), h = on(() -> MC.getWindow().getHeight());
        if (McWorldCheck.WINDOWED) doing(() -> MC.getWindow().setWindowed(w * 7 / 10, h * 7 / 10));
        doing(() -> MC.options.hideGui = false);
        command("time set 18000", "difficulty normal", "gamemode spectator @a", "execute in minecraft:overworld run tp @a 0.5 " + Y + " 0.5 0 0"); // 塊が届くまで落ちない
        until(() -> server(() -> MC.getSingleplayerServer().overworld().hasChunk(0, 0) && MC.getSingleplayerServer().overworld().hasChunk(-1, -1)) && on(() -> MC.level.hasChunk(0, 0) && MC.player.getX() < 2), 30_000, "本物の台の塊");
        ready(REAL);
        shots(REAL, at -> doing(() -> {
            ClientParts.set(MOUSE_X, MC.mouseHandler, at[0] * MC.getWindow().getScreenWidth() / MC.getWindow().getGuiScaledWidth());
            ClientParts.set(MOUSE_Y, MC.mouseHandler, at[1] * MC.getWindow().getScreenHeight() / MC.getWindow().getGuiScaledHeight());
        }), () -> MC.screen, () -> MC.setScreen(new InventoryScreen(MC.player)));
        command(REAL.in + "fill -4 " + (Y - 1) + " -4 4 " + (Y + 4) + " 6 minecraft:air", "clear @a", "effect clear @a", "gamemode spectator @a", "difficulty peaceful");
        doing(() -> MC.getWindow().setWindowed(w, h));
        sleep(500);
    }

    private static void look(McWorldScreen s) {
        stage(s);
        InnerCheck.world(18000, false, net.minecraft.world.Difficulty.NORMAL);
        McWorld.LOG.info("[inner] 窓の左上の画素 {} {}", on(() -> Math.round(s.gui().place().left())), on(() -> Math.round(s.gui().place().top())));
        ready(OURS);
        shots(OURS, at -> doing(() -> s.aim(at[0], at[1])), () -> s.client().screen(), () -> s.view().body.press(MC.options.keyInventory.getKey()));
        command(OURS.in + "fill -4 " + (Y - 1) + " -4 4 " + (Y + 4) + " 6 minecraft:air");
    }

    private static void shots(Side side, Consumer<double[]> mouse, Supplier<Screen> screen, Runnable bag) {
        doing(() -> {
            MC.getToasts().clear();
            gui(side).vignetteBrightness = 0.9f; // 周りの暗さへ 1 刻みに 1% ずつ近づく値なので、待った時間で変わる
        });
        frames(3);
        shot("look-hud-" + side.name);
        for (String line : List.of("title @s times 0 2000 0", "title @s subtitle \"小さい題字\"", "title @s title \"題字 Title\"", "title @s actionbar {\"text\":\"アクションバー\",\"color\":\"gold\"}", "tellraw @s {\"text\":\"チャットの\",\"extra\":[{\"text\":\"太字\",\"bold\":true},{\"text\":\"と斜め\",\"italic\":true,\"color\":\"green\"},{\"text\":\"下線\",\"underlined\":true}]}"))
            side.as.accept(line);
        command("bossbar add efcheck:b {\"text\":\"ボス Boss\",\"color\":\"red\"}", "bossbar set efcheck:b color purple", "bossbar set efcheck:b style notched_10", "bossbar set efcheck:b value 65");
        side.as.accept("bossbar set efcheck:b players @s");
        sleep(700);
        shot("look-title-" + side.name);
        command("bossbar remove efcheck:b");
        side.as.accept("title @s clear");
        doing(() -> {
            var gui = gui(side);
            gui.getChat().clearMessages(false);
            gui.setOverlayMessage(net.minecraft.network.chat.Component.empty(), false);
        });
        doing(bag);
        open(side, screen, "inventory", mouse, 0, 11); // 薬の説明
        side.as.accept("item replace entity @s weapon.offhand with totem_of_undying");
        side.as.accept("damage @s 100 minecraft:generic");
        sleep(900);
        shot("look-totem-" + side.name);
        sleep(1200);
        side.as.accept("effect clear @s");
        BlockPos at = TABLE;
        for (String b : BLOCKS) {
            String name = b.replaceAll("[\\[{].*", "");
            command(side.in + "setblock 0 " + Y + " 3 minecraft:air", side.in + "setblock 0 " + Y + " 3 minecraft:" + b);
            sleep(150);
            server(() -> {
                var level = side.who.get().serverLevel();
                return side.who.get().openMenu(level.getBlockState(at).getMenuProvider(level, at), at);
            });
            open(side, screen, name, mouse, -1, 0);
        }
    }

    private static net.minecraft.client.gui.Gui gui(Side side) { return side == REAL ? MC.gui : ((McWorldScreen) MC.screen).client().gui().gui; }

    private static void open(Side side, Supplier<Screen> screen, String name, Consumer<double[]> mouse, int column, int slot) {
        until(() -> on(() -> screen.get() instanceof AbstractContainerScreen<?>), 5_000, name + " の画面");
        mouse.accept(new double[] {2, 2});
        sleep(450);
        doing(() -> MC.getToasts().clear()); // レシピの知らせ
        frames(2);
        shot("look-" + name + "-" + side.name);
        if (column >= 0) {
            mouse.accept(on(() -> middle((AbstractContainerScreen<?>) screen.get(), 36 + 2)));
            sleep(300);
            shot("look-" + name + "-tip-" + side.name);
        }
        server(() -> {
            side.who.get().closeContainer();
            return null;
        });
        if (!until(() -> on(() -> screen.get() == null), 1_000, name + " が閉じる")) doing(() -> { if (side == REAL) MC.setScreen(null); });
        sleep(100);
    }

    // ------------------------------------------------------------------ スクリプトの手

    private static double[] middle(AbstractContainerScreen<?> c, int slot) {
        Slot at = c.getMenu().slots.get(slot);
        return new double[] {c.getGuiLeft() + at.x + 8.5, c.getGuiTop() + at.y + 8.5}; // 切り捨ての境目に置かない
    }

    private static AbstractContainerScreen<?> box(McWorldScreen s) { return (AbstractContainerScreen<?>) s.client().screen(); }

    private static void down(McWorldScreen s, double[] gui, int button) {
        double[] at = s.at(gui[0], gui[1]);
        s.mouseClicked(at[0], at[1], button);
    }

    private static void up(McWorldScreen s, double[] gui, int button) {
        double[] at = s.at(gui[0], gui[1]);
        s.mouseReleased(at[0], at[1], button);
    }

    /** 押して放す。{@code times} が 2 なら 2 度押し。 */
    private static void click(McWorldScreen s, double[] gui, int button, int times) {
        doing(() -> {
            for (int i = 0; i < times; i++) {
                down(s, gui, button);
                up(s, gui, button);
            }
        });
        sleep(300); // 続けて押した別の操作が、2 度押しにならないように
    }

    private static double[] slot(McWorldScreen s, int slot) { return on(() -> middle(box(s), slot)); }

    private static void click(McWorldScreen s, int slot, int button) { click(s, slot(s, slot), button, 1); }

    /** 画面の判定は Shift を実際のキーに聞くので、自分の窓にだけ、押した知らせを送る。 */
    static void shift(boolean on) {
        long window = GLFWNativeWin32.glfwGetWin32Window(MC.getWindow().getWindow());
        User32.SendMessage(window, on ? User32.WM_KEYDOWN : User32.WM_KEYUP, 0x10, on ? 0x002A0001L : 0xC02A0001L);
    }

    private static void quick(McWorldScreen s, int slot) {
        double[] at = slot(s, slot);
        doing(() -> {
            shift(true);
            try {
                down(s, at, 0);
                up(s, at, 0);
            } finally {
                shift(false);
            }
        });
        sleep(300);
    }

    /** 押したまま、枠を順になぞって放す。 */
    private static void spread(McWorldScreen s, int button, int... slots) {
        doing(() -> down(s, middle(box(s), slots[0]), button));
        for (int slot : slots) {
            doing(() -> {
                double[] at = s.at(middle(box(s), slot)[0], middle(box(s), slot)[1]);
                s.mouseDragged(at[0], at[1], button, 1, 1);
            });
            sleep(30);
        }
        doing(() -> up(s, middle(box(s), slots[slots.length - 1]), button));
        sleep(300);
    }

    /** 枠にマウスを載せて、キーを押す。 */
    private static void key(McWorldScreen s, int slot, int key) {
        double[] at = slot(s, slot);
        doing(() -> s.aim(at[0], at[1]));
        frames(3); // 載っている枠は、描くときに決まる
        doing(() -> {
            s.keyPressed(key, 0, 0);
            s.keyReleased(key, 0, 0);
        });
        sleep(300);
    }

    static void button(McWorldScreen s, int n) {
        double[] at = on(() -> {
            Button b = (Button) s.client().screen().children().stream().filter(c -> c instanceof Button).skip(n).findFirst().orElseThrow();
            return new double[] {b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0};
        });
        click(s, at, 0, 1);
    }

    private static void type(McWorldScreen s, String text) { doing(() -> { for (char c : text.toCharArray()) s.charTyped(c, 0); }); }

    private static boolean shows(McWorldScreen s, Class<?> kind) { return until(() -> on(() -> kind.isInstance(s.client().screen())), 5_000, kind.getSimpleName()); }

    private static boolean shut(McWorldScreen s, int key) {
        doing(() -> s.keyPressed(key, 0, 0));
        return until(() -> on(() -> s.client().screen() == null && MC.screen == s) && server(() -> me().containerMenu == me().inventoryMenu), 3_000, "閉じる");
    }

    private static List<String> contents(AbstractContainerMenu m) {
        List<String> all = new ArrayList<>();
        for (Slot x : m.slots) all.add(x.getItem().toString());
        all.add("手 " + m.getCarried());
        return all;
    }

    /** 両側の、開いている容れ物の全ての枠と、つまんでいる物が同じか。 */
    private static boolean same(McWorldScreen s, String after) {
        List<List<String>> two = new ArrayList<>();
        boolean ok = until(() -> {
            two.clear();
            two.add(server(() -> contents(me().containerMenu)));
            two.add(on(() -> contents(s.client().player().containerMenu)));
            return two.get(0).equals(two.get(1));
        }, 3_000, after);
        if (!ok) McWorld.LOG.info("[inner] {}: サーバー {}\nクライアント {}", after, two.get(0), two.get(1));
        return ok;
    }

    private static int has(Item item) { return server(() -> me().getInventory().countItem(item) + (me().containerMenu.getCarried().is(item) ? me().containerMenu.getCarried().getCount() : 0)); }

    private static String at(int slot) { return server(() -> me().containerMenu.slots.get(slot).getItem().toString()); }

    private static void give(String... items) {
        as("clear @s");
        for (String i : items) as("item replace entity @s " + i);
        sleep(300);
    }

    // ------------------------------------------------------------------ 5 つの画面を使う

    /** 持ち物（枠: 0 できた物、1〜4 作る所、5〜8 防具、9〜35 袋、36〜44 手前、45 逆の手）。 */
    private static void bag(McWorldScreen s) {
        stage(s);
        give("hotbar.0 with oak_log 8", "hotbar.1 with iron_helmet", "hotbar.2 with torch 3", "inventory.0 with stick 5", "inventory.5 with stick 7");
        press(s, MC.options.keyInventory);
        result(shows(s, InventoryScreen.class) && on(() -> MC.screen == s && MC.player.containerMenu == MC.player.inventoryMenu), "E で中の持ち物が開く。外の画面はそのまま");
        click(s, 36, 0);
        spread(s, 1, 1, 2, 3, 4);
        boolean wood = same(s, "右でばらまく") && at(1).equals("1 minecraft:oak_log") && at(4).equals("1 minecraft:oak_log") && at(0).equals("3 minecraft:oak_wood");
        quick(s, 0);
        result(wood && same(s, "Shift で作る") && has(Items.OAK_WOOD) == 3 && has(Items.OAK_LOG) == 4, "丸太を 1 つずつばらまき、木を Shift で受け取る", at(0), at(1));
        click(s, 1, 0);
        quick(s, 0);
        result(same(s, "板材") && has(Items.OAK_PLANKS) == 16 && has(Items.OAK_LOG) == 0, "Shift でまとめて板材を作る", has(Items.OAK_PLANKS));
        quick(s, 37);
        result(same(s, "兜") && at(5).equals("1 minecraft:iron_helmet"), "Shift で兜をかぶる", at(5));
        click(s, slot(s, 9), 0, 2);
        result(same(s, "2 度押し") && server(() -> me().containerMenu.getCarried().getCount()) == 12, "2 度押しで棒を集める", server(() -> me().containerMenu.getCarried().toString()));
        shot("desk-bag");
        doing(() -> {
            down(s, new double[] {4, 4}, 0);
            up(s, new double[] {4, 4}, 0);
        });
        result(same(s, "外へ捨てる") && has(Items.STICK) == 0, "つまんだ物を、窓の外を押して捨てる", has(Items.STICK));
        key(s, 38, GLFW.GLFW_KEY_F);
        boolean off = same(s, "逆の手") && at(45).equals("3 minecraft:torch");
        key(s, 45, GLFW.GLFW_KEY_5);
        boolean five = same(s, "数字キー") && at(40).equals("3 minecraft:torch");
        key(s, 40, GLFW.GLFW_KEY_Q);
        result(off && five && same(s, "Q") && at(40).equals("2 minecraft:torch"), "F で逆の手、5 で手前の 5 番目、Q で 1 つ捨てる", at(40), at(45));
        result(shut(s, GLFW.GLFW_KEY_E), "E で閉じる");
        command(NAMED + "run kill @e[type=item]");
    }

    private static boolean use(McWorldScreen s, String block, Class<?> kind) {
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:air", NAMED + "run setblock 0 " + Y + " 3 minecraft:" + block);
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        both(s, TABLE, b -> !b.isAir());
        sleep(300); // 向きは、移した知らせが届いてから替える
        InnerCheck.look(s, TABLE, 0, 0, 0);
        press(s, MC.options.keyUse);
        return shows(s, kind);
    }

    /** チェスト（枠: 0〜26 箱、27〜53 袋、54〜62 手前）。 */
    private static void chest(McWorldScreen s) {
        stage(s);
        give("hotbar.0 with cobblestone 64", "inventory.0 with dirt 10", "inventory.3 with dirt 20", "inventory.7 with dirt 30");
        result(use(s, "chest[facing=north]", ContainerScreen.class), "使うとチェストが開く");
        click(s, 54, 0);
        spread(s, 0, 0, 1, 2, 9, 10);
        result(same(s, "左でばらまく") && at(0).equals("12 minecraft:cobblestone") && at(10).equals("12 minecraft:cobblestone") && server(() -> me().containerMenu.getCarried().getCount()) == 4, "左で均等にばらまく（12 個ずつ、残り 4）", at(0));
        click(s, 26, 0);
        double[] first = slot(s, 27);
        click(s, first, 0, 1);
        doing(() -> { // つまんだまま Shift で 2 度押し: 同じ物を全て送る
            shift(true);
            try {
                for (int i = 0; i < 2; i++) {
                    down(s, middle(box(s), 30), 0);
                    up(s, middle(box(s), 30), 0);
                }
            } finally {
                shift(false);
            }
        });
        sleep(300);
        result(same(s, "Shift と 2 度押し") && server(() -> me().getInventory().countItem(Items.DIRT)) == 0, "つまんだまま Shift と 2 度押しで、同じ物を全て送る", server(() -> me().getInventory().countItem(Items.DIRT)));
        click(s, 20, 0);
        click(s, 26, 1);
        result(same(s, "右"), "入れ替えと、右で 1 つ");
        shot("desk-chest");
        int inside = server(() -> {
            int n = 0;
            for (int i = 0; i < 27; i++) n += me().containerMenu.slots.get(i).getItem().getCount();
            return n + me().containerMenu.getCarried().getCount();
        });
        result(inside == 124, "箱の中とつまんだ物の合計が変わらない（64 + 60）", inside);
        result(shut(s, GLFW.GLFW_KEY_ESCAPE), "Esc は、先にチェストを閉じる");
    }

    /** 作業台（枠: 0 できた物、1〜9 作る所、10〜36 袋、37〜45 手前）と、レシピ帳。 */
    private static void bench(McWorldScreen s) {
        stage(s);
        give("hotbar.0 with oak_planks 24");
        as("recipe give @s minecraft:chest");
        result(use(s, "crafting_table", CraftingScreen.class), "使うと作業台が開く");
        click(s, 37, 0);
        spread(s, 0, 1, 2, 3, 4, 6, 7, 8, 9);
        boolean made = same(s, "8 枠") && at(0).equals("1 minecraft:chest");
        quick(s, 0);
        result(made && same(s, "作る") && has(Items.CHEST) == 3 && has(Items.OAK_PLANKS) == 0, "8 枠へばらまき、Shift でチェストを 3 つ作る", has(Items.CHEST));
        as("clear @s");
        as("item replace entity @s hotbar.0 with oak_planks 8");
        sleep(300);
        double[] book = on(() -> {
            var b = s.client().screen().children().stream().filter(c -> c instanceof ImageButton).map(c -> (ImageButton) c).findFirst().orElseThrow();
            return new double[] {b.getX() + 10, b.getY() + 9};
        });
        click(s, book, 0, 1);
        sleep(500);
        shot("desk-book");
        double[] corner = on(() -> new double[] {(box(s).width - 147) / 2 - 86, (box(s).height - 166) / 2}), recipe = {corner[0] + 23, corner[1] + 43}, only = {corner[0] + 123, corner[1] + 20};
        click(s, only, 0, 1); // 作れる物だけにする
        sleep(300);
        click(s, recipe, 0, 1);
        boolean filled = until(() -> same(s, "レシピ帳") && server(() -> !me().containerMenu.slots.get(0).getItem().isEmpty()), 2_000, "レシピが並ぶ");
        result(filled, "レシピ帳を押すと、材料が並ぶ", at(0));
        shot("desk-book-filled");
        quick(s, 0);
        result(same(s, "レシピ帳で作る") && has(Items.OAK_PLANKS) < 8, "並んだ材料で作る", server(() -> contents(me().containerMenu)));
        click(s, recipe, 0, 1);
        shut(s, GLFW.GLFW_KEY_E);
        result(same(s, "材料が戻る") && server(() -> me().getInventory().items.stream().mapToInt(net.minecraft.world.item.ItemStack::getCount).sum()) > 0, "閉じると、並べた材料が戻る", server(() -> contents(me().inventoryMenu)));
        use(s, "crafting_table", CraftingScreen.class);
        click(s, only, 0, 1);
        as("clear @s");
        sleep(300);
        click(s, recipe, 0, 1);
        sleep(500);
        shot("desk-book-ghost");
        click(s, book, 0, 1);
        shut(s, GLFW.GLFW_KEY_E);
    }

    /** かまど（枠: 0 焼く物、1 燃料、2 できた物、3〜29 袋、30〜38 手前）。 */
    private static void furnace(McWorldScreen s) {
        stage(s);
        give("hotbar.0 with raw_iron 2", "hotbar.1 with coal 1");
        result(use(s, "furnace[facing=north]", FurnaceScreen.class), "使うとかまどが開く");
        quick(s, 30);
        quick(s, 31);
        boolean lit = same(s, "かまどへ入れる") && until(() -> on(() -> ((FurnaceScreen) s.client().screen()).getMenu().isLit()), 2_000, "火");
        sleep(4000);
        float burn = on(() -> ((FurnaceScreen) s.client().screen()).getMenu().getBurnProgress());
        shot("desk-furnace");
        boolean done = until(() -> server(() -> me().containerMenu.slots.get(2).getItem().getCount()) == 2, 20_000, "焼ける");
        quick(s, 2);
        result(lit && burn > 0.2f && burn < 0.8f && done && same(s, "受け取る") && has(Items.IRON_INGOT) == 2, "鉄を 2 つ焼いて受け取る（途中の矢印）", burn, has(Items.IRON_INGOT));
        result(shut(s, GLFW.GLFW_KEY_ESCAPE), "Esc で閉じる");
    }

    // ------------------------------------------------------------------ チャットと、ほかの画面

    private static List<String> said(net.minecraft.client.gui.Gui gui) {
        Field all = ClientParts.of(net.minecraft.client.gui.components.ChatComponent.class, "allMessages");
        List<net.minecraft.client.GuiMessage> lines = ClientParts.get(all, gui.getChat());
        return lines.stream().map(m -> m.content().getString()).toList();
    }

    private static void talk(McWorldScreen s) {
        List<String> before = on(() -> said(MC.gui));
        press(s, MC.options.keyChat);
        boolean open = shows(s, ChatScreen.class);
        type(s, "やあ hello");
        sleep(300);
        shot("desk-chat");
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));
        boolean heard = until(() -> on(() -> said(s.client().gui().gui)).stream().anyMatch(l -> l.endsWith("やあ hello")), 3_000, "チャット");
        press(s, MC.options.keyChat);
        shows(s, ChatScreen.class);
        long time = server(() -> MC.getSingleplayerServer().overworld().getDayTime());
        type(s, "/time set 1");
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));
        boolean refused = until(() -> on(() -> said(s.client().gui().gui)).stream().anyMatch(l -> l.contains("命令は使えません")), 3_000, "断り");
        result(open && heard && refused && server(() -> MC.getSingleplayerServer().overworld().getDayTime()) >= time, "チャットは中のワールドに届き、命令は断る", on(() -> said(s.client().gui().gui)));
        result(on(() -> said(MC.gui)).equals(before) && on(() -> MC.screen == s && s.client().screen() == null), "外のチャットには出ない");
    }

    /** 専用サーバー越しに、チェストとチャットを使う。サーバーの中身は見られないので、開き直して届いた物で確かめる。 */
    static void wire(McWorldScreen s) {
        String me = NAMED + "as @e[name=" + on(() -> s.client().player().getScoreboardName()) + "] at @s run ";
        for (String line : List.of("tp @s ~ ~ ~ 0 0", "clear @s", "item replace entity @s hotbar.0 with cobblestone 64", "fill ~-1 ~ ~-1 ~1 ~2 ~3 air", "setblock ~ ~ ~2 chest[facing=north]")) doing(() -> MC.getConnection().sendCommand(me + line));
        sleep(1500);
        BlockPos at = on(() -> s.client().player().blockPosition().south(2));
        InnerCheck.look(s, at, 0, 0, 0);
        press(s, MC.options.keyUse);
        boolean open = shows(s, ContainerScreen.class);
        click(s, 54, 0);
        spread(s, 0, 0, 1, 2, 3);
        shot("desk-wire");
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        boolean closed = until(() -> on(() -> s.client().screen() == null && MC.screen == s), 3_000, "閉じる");
        sleep(1000);
        press(s, MC.options.keyUse);
        open &= shows(s, ContainerScreen.class);
        sleep(1000);
        List<String> now = on(() -> contents(box(s).getMenu()));
        result(open && closed && now.subList(0, 4).stream().allMatch("16 minecraft:cobblestone"::equals) && now.subList(4, now.size() - 1).stream().allMatch("0 minecraft:air"::equals), "専用サーバー: チェストへばらまき、開き直しても残る", now.subList(0, 5));
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        until(() -> on(() -> s.client().screen() == null), 3_000, "閉じる");
        for (String line : List.of("やあ hello", "/stop")) {
            press(s, MC.options.keyChat);
            shows(s, ChatScreen.class);
            type(s, line);
            doing(() -> s.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0));
        }
        boolean refused = until(() -> on(() -> said(s.client().gui().gui)).stream().anyMatch(l -> l.contains("命令は使えません")), 3_000, "断り");
        sleep(1000);
        result(refused && on(() -> said(s.client().gui().gui)).stream().anyMatch(l -> l.endsWith("やあ hello")) && on(() -> MC.level != null && MC.screen == s), "専用サーバー: チャットは中に届き、/stop は断られる", on(() -> said(s.client().gui().gui)));
    }

    private static void others(McWorldScreen s) {
        stage(s);
        as("clear @s");
        as("gamemode creative @s");
        sleep(300);
        press(s, MC.options.keyInventory);
        boolean creative = shows(s, CreativeModeInventoryScreen.class);
        sleep(700);
        shot("desk-creative");
        click(s, 0, 0);
        click(s, 45, 0);
        boolean got = until(() -> server(() -> !me().getInventory().getItem(0).isEmpty()), 2_000, "取り出す");
        result(creative && got && on(() -> s.client().player().getInventory().getItem(0).toString()).equals(server(() -> me().getInventory().getItem(0).toString())), "クリエイティブの持ち物から取り出す", server(() -> me().getInventory().getItem(0).toString()));
        shut(s, GLFW.GLFW_KEY_ESCAPE);
        give("hotbar.0 with oak_sign");
        as("gamemode survival @s");
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        sleep(500);
        press(s, MC.options.keyHotbarSlots[0]);
        InnerCheck.look(s, TABLE.below(), 0, 0.5, 0);
        press(s, MC.options.keyUse);
        boolean sign = until(() -> on(() -> s.client().screen() instanceof AbstractSignEditScreen), 3_000, "看板");
        type(s, "看板 sign");
        sleep(500);
        shot("desk-sign");
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        result(sign && until(() -> server(() -> InnerWorld.level().getBlockEntity(TABLE) instanceof SignBlockEntity b && b.getFrontText().getMessage(0, false).getString().equals("看板 sign")), 3_000, "看板の文字"), "看板に書く");
        doing(() -> s.client().gui().list(true));
        sleep(500);
        shot("desk-list");
        doing(() -> s.client().gui().list(false));
        as("item replace entity @s weapon.mainhand with totem_of_undying");
        sleep(300);
        as("damage @s 100 minecraft:generic");
        boolean totem = until(() -> on(() -> ClientParts.<Object>get(ClientParts.TOTEM, MC.gameRenderer) == null) && server(() -> me().isAlive() && me().getMainHandItem().isEmpty()), 3_000, "トーテム");
        sleep(500);
        shot("desk-totem");
        result(totem, "不死のトーテムの動きは、外の画面に出ない");
        as("effect clear @s");
        as("clear @s");
        McWorld.LOG.info("[inner] HUD と画面の量: {}", on(() -> s.gui().counts()));
        McWorld.LOG.info("[inner] 見せられずに捨てた物 {}", on(() -> InnerClient.dropped().toString()));
    }

    // ------------------------------------------------------------------ 重さ

    private static final List<String> PHASES = List.of("立つ（HUD なし）", "立つ", "歩く・走る・見回す（HUD なし）", "歩く・走る・見回す", "飛ぶ", "持ち物を開いたまま", "持ち物を開け閉めする", "チェストの中身が毎刻み替わる");

    /** HUD を出したまま、立つ・歩く・飛ぶ・容れ物を開いたままの時間。機械のほかの負荷と分けるために、HUD を隠した時間も同じ回で測る。 */
    private static void perf(McWorldScreen s) throws IOException {
        var t = PHASES.stream().map(McWorldCheck.Times::new).toList();
        InnerCheck.world(6000, false, net.minecraft.world.Difficulty.NORMAL);
        falls(false); // 自然の地形を走るので、崖から落ちて死ぬと、後の画面が開かない
        String first = first(s);
        for (String i : ITEMS) as("item replace entity @s " + i);
        var from = server(() -> net.minecraft.world.phys.Vec3.atBottomCenterOf(InnerWorld.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, InnerWorld.level().getSharedSpawnPos())));
        for (int round = 0; round <= 2; round++) { // 最初の 1 回は暖機
            boolean count = round > 0;
            java.util.function.IntFunction<McWorldCheck.Times> to = i -> count ? t.get(i) : null;
            home(s, from);
            for (int hud = 0; hud < 2; hud++) {
                boolean on = hud == 1;
                doing(() -> s.hud(on));
                McWorldCheck.phase(to.apply(hud), 2000, s, Body.Keys.NONE, 0);
            }
            for (int hud = 0; hud < 2; hud++) {
                boolean on = hud == 1;
                home(s, from);
                doing(() -> s.hud(on));
                McWorldCheck.phase(to.apply(2 + hud), 4000, s, new Body.Keys(true, false, false, false, true, false, true), 0.25f);
            }
            as("gamemode creative @s");
            as("tp @s ~ ~25 ~ 0 15");
            sleep(300);
            doing(() -> {
                s.client().player().getAbilities().flying = true;
                s.client().player().onUpdateAbilities();
            });
            McWorldCheck.phase(to.apply(4), 4000, s, new Body.Keys(true, false, false, false, false, false, true), 0.35f);
            home(s, from);
            press(s, MC.options.keyInventory);
            shows(s, InventoryScreen.class);
            doing(() -> s.aim(10, 10));
            McWorldCheck.phase(to.apply(5), 3000, s, Body.Keys.NONE, 0);
            shut(s, GLFW.GLFW_KEY_ESCAPE);
            McWorldCheck.measuring = to.apply(6);
            for (int i = 0; i < 6; i++) {
                press(s, MC.options.keyInventory);
                shows(s, InventoryScreen.class);
                sleep(200);
                shut(s, GLFW.GLFW_KEY_ESCAPE);
                sleep(100);
            }
            McWorldCheck.measuring = null;
            sleep(500); // 閉じる知らせが届いてから
            server(() -> me().openMenu(new net.minecraft.world.SimpleMenuProvider((id, bag, who) -> net.minecraft.world.inventory.ChestMenu.sixRows(id, bag), net.minecraft.network.chat.Component.literal("大きな箱"))));
            shows(s, ContainerScreen.class);
            McWorldCheck.measuring = to.apply(7);
            for (int i = 0; i < 60; i++) {
                int n = i;
                server(() -> {
                    for (int k = 0; k < 54; k++) me().containerMenu.slots.get(k).set(new net.minecraft.world.item.ItemStack(k % 2 == 0 ? Items.COBBLESTONE : Items.DIAMOND, (n + k) % 63 + 1));
                    return null;
                });
                sleep(45);
            }
            McWorldCheck.measuring = null;
            shut(s, GLFW.GLFW_KEY_ESCAPE);
        }
        StringBuilder text = new StringBuilder("中のワールドの HUD と画面・" + on(() -> MC.getWindow().getWidth() + "x" + MC.getWindow().getHeight()) + (McWorldCheck.WINDOWED ? "・小さい窓" : "・画面いっぱい") + "・見える塊 " + on(() -> s.view().radius) + "（ms。描画のスレッド）\n");
        for (McWorldCheck.Times each : t) text.append(each.rows());
        text.append(first).append(on(() -> s.gui().counts())).append(String.format(Locale.ROOT, "、機械の負荷 %.0f%%\n", ((com.sun.management.OperatingSystemMXBean) java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getCpuLoad() * 100));
        Files.writeString(Path.of("mcworld", "perf-desk.txt"), text);
        McWorld.LOG.info("[inner] 時間 {}", text);
        doing(() -> s.script(Body.Keys.NONE));
        falls(true);
    }

    /** 中のワールドで、落ちたときに傷つくか。 */
    private static void falls(boolean hurt) {
        server(() -> {
            InnerWorld.level().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_FALL_DAMAGE).set(hurt, null);
            return null;
        });
    }

    /** 初めて出すアイテム 36 種（数も全て違う）の持ち物を開いた瞬間。1 フレームの一番長い時間を、36 種ずつ 3 回。 */
    private static String first(McWorldScreen s) {
        var kinds = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(i -> i.getDefaultMaxStackSize() == 64 && i != Items.AIR).toList();
        StringBuilder text = new StringBuilder("初めて出す 36 種の持ち物を開いた瞬間の、一番長い 1 フレーム（UI と 3D、ms）:");
        for (int round = 0; round < 3; round++) {
            int from = 100 + round * 36;
            server(() -> {
                me().getInventory().clearContent();
                for (int i = 0; i < 36; i++) me().getInventory().setItem(i, new net.minecraft.world.item.ItemStack(kinds.get(from + i), i + 2));
                return null;
            });
            sleep(1500);
            McWorldCheck.Times t = new McWorldCheck.Times("");
            McWorldCheck.measuring = t;
            press(s, MC.options.keyInventory);
            shows(s, InventoryScreen.class);
            sleep(700);
            McWorldCheck.measuring = null;
            text.append(String.format(Locale.ROOT, " %.1f", t.most()));
            shut(s, GLFW.GLFW_KEY_ESCAPE);
        }
        as("clear @s");
        return text.append('\n').toString();
    }

    private static void home(McWorldScreen s, net.minecraft.world.phys.Vec3 at) {
        as("gamemode creative @s");
        as(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f 0 10", at.x, at.y, at.z));
        InnerCheck.settle(s, 45_000, "初めの場所の形");
        as("gamemode survival @s");
        sleep(300);
    }
}
