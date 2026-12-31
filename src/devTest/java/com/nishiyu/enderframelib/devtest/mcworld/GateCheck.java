package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.NAMED;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.Y;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.as;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.me;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.press;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import org.lwjgl.glfw.GLFW;

/**
 * 受け渡しチェストの実機の確認。窓（{@code inner} の {@code gate}）とモニター（{@code monitor} の {@code gate}）で同じスクリプトを通す。専用サーバーは {@code remote} の中、
 * 強制終了は {@code mcworld.only=gatecrash} の後に、{@code mcworld.only=gatekept,mcworld.keep=true} で開き直して見る。細かい決まりは {@link GateGameTest}。
 */
final class GateCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 中のワールドで置く場所。 */
    private static final BlockPos IN = new BlockPos(0, Y, 3);

    private GateCheck() {}

    private static ServerPlayer out() { return MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst(); }

    private static List<ItemStack> store() { return Gate.Store.of(MC.getSingleplayerServer()).items(out().getUUID()); }

    private static int stored(Item item) { return server(() -> store().stream().filter(i -> i.is(item)).mapToInt(ItemStack::getCount).sum()); }

    private static int carried(boolean inner, Item item) { return server(() -> (inner ? me() : out()).getInventory().countItem(item)); }

    private static String at(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }

    /** 外の人の手で、{@code on} の上の面を右クリックする。 */
    private static void use(BlockPos on) { doing(() -> MC.gameMode.useItemOn(MC.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false))); }

    /** 中の画面の枠を、外の窓の座標に直して押す（{@code spot} は、中の画面の座標 → 外の画面の座標）。 */
    private static void quick(Playing s, int slot, UnaryOperator<double[]> spot) {
        doing(() -> {
            AbstractContainerScreen<?> c = (AbstractContainerScreen<?>) s.client().screen();
            var x = c.getMenu().getSlot(slot);
            double[] p = spot.apply(new double[] {c.getGuiLeft() + x.x + 8.5, c.getGuiTop() + x.y + 8.5});
            DeskCheck.shift(true);
            try {
                MC.screen.mouseClicked(p[0], p[1], 0);
                MC.screen.mouseReleased(p[0], p[1], 0);
            } finally {
                DeskCheck.shift(false);
            }
        });
        sleep(300);
    }

    private static boolean opens(Playing s, Item first) {
        press(s, MC.options.keyUse);
        return until(() -> on(() -> s.client().screen() instanceof ContainerScreen c && c.getMenu().slots.size() == 63 && c.getMenu().getSlot(0).getItem().is(first)), 5_000, "開く");
    }

    private static boolean shuts(Playing s) {
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        return until(() -> on(() -> s.client().screen() == null && MC.screen != null), 3_000, "閉じる");
    }

    /** 外のチェストを {@code at} に、サーバーの口で置く。中身は空から始める。外の人（観戦）は、そこの塊が動くように近くへ移す。 */
    static void outside(BlockPos at) {
        command("tp @a " + at(at.above(3)));
        until(() -> server(() -> MC.getSingleplayerServer().overworld().isPositionEntityTicking(at)), 30_000, "外の塊");
        server(() -> {
            var level = MC.getSingleplayerServer().overworld();
            store().clear();
            for (BlockPos p : List.of(at.above(), at, at.below())) level.removeBlock(p, false); // 途中で止まった前の回のホッパー
            level.setBlockAndUpdate(at, Gate.block.defaultBlockState());
            Gate.block.setPlacedBy(level, at, level.getBlockState(at), out(), ItemStack.EMPTY);
            return null;
        });
    }

    /** 外の人の本物の手で {@code at} に置き、本物の画面でアイテムを入れて閉じる（中のワールドに入る前）。 */
    static void byHand(BlockPos at) {
        server(() -> { store().clear(); return null; });
        command("setblock " + at(at) + " air", "item replace entity @a hotbar.0 with mcworld:gate 1", "item replace entity @a hotbar.1 with diamond 5");
        doing(() -> MC.player.getInventory().selected = 0);
        sleep(500);
        use(at.below());
        result(until(() -> server(() -> MC.getSingleplayerServer().overworld().getBlockEntity(at) instanceof Gate g && out().getUUID().equals(g.owner())), 3_000, "外に置く"), "外で手で置くと、自分の物になる");
        sleep(500);
        shot("gate-outside");
        use(at);
        boolean open = until(() -> on(() -> MC.screen instanceof ContainerScreen), 3_000, "外で開く");
        doing(() -> MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, 55, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, MC.player));
        result(open && until(() -> stored(Items.DIAMOND) == 5 && carried(false, Items.DIAMOND) == 0, 3_000, "外の手で入れる"), "外の手で開いて、入れる", stored(Items.DIAMOND));
        doing(() -> MC.player.closeContainer());
        sleep(300);
    }

    /**
     * 中の人は、台（{@link InnerCheck#stage}）の上に立っている。
     *
     * @param filled ダイヤ 5 個がもう入っているか（いなければ、外のホッパーで入れる）
     */
    static void run(Playing s, String where, BlockPos at, boolean filled, UnaryOperator<double[]> spot) {
        as("clear @s");
        as("item replace entity @s hotbar.0 with mcworld:gate 1");
        as("item replace entity @s hotbar.1 with cobblestone 64");
        command(NAMED + "run setblock " + at(IN) + " minecraft:air");
        sleep(300);
        doing(() -> s.client().player().getInventory().selected = 0);
        InnerCheck.look(s, IN.below(), 0, 0.5, 0);
        press(s, MC.options.keyUse);
        result(until(() -> server(() -> InnerWorld.level().getBlockEntity(IN) instanceof Gate g && out().getUUID().equals(g.owner())), 3_000, "中に置く"), where + ": 中で手で置くと、外の自分の物になる");
        InnerCheck.look(s, IN, 0, 0, 0);
        sleep(700);
        shot("gate-" + where + "-placed");

        if (!filled) command("setblock " + at(at.above()) + " hopper[facing=down]{Items:[{Slot:0b,id:\"diamond\",count:5}]}");
        result(until(() -> stored(Items.DIAMOND) == 5, 20_000, "外から入れる") && opens(s, Items.DIAMOND), where + ": 外で入れた物が、中のチェストに見える", stored(Items.DIAMOND));
        sleep(500);
        shot("gate-" + where + "-open");
        quick(s, 0, spot);
        quick(s, 55, spot);
        result(until(() -> carried(true, Items.DIAMOND) == 5 && stored(Items.DIAMOND) == 0 && stored(Items.COBBLESTONE) == 64, 3_000, "出し入れ"), where + ": Shift クリックで取り出し、入れる", carried(true, Items.DIAMOND), stored(Items.COBBLESTONE));
        result(shuts(s), where + ": Esc の 1 回目は、チェストだけを閉じる");

        var floor = server(() -> MC.getSingleplayerServer().overworld().getBlockState(at.below()));
        command("setblock " + at(at.above()) + " air", "setblock " + at(at.below()) + " hopper");
        boolean got = until(() -> taken(at) >= 3, 8_000, "外が受け取る");
        result(got && server(() -> store().stream().mapToInt(ItemStack::getCount).sum() + hopper(at)) == 64, where + ": 中で入れた物を、外のホッパーが受け取る", stored(Items.COBBLESTONE), taken(at));
        server(() -> {
            var level = MC.getSingleplayerServer().overworld();
            ((Container) level.getBlockEntity(at.below())).clearContent();
            level.setBlockAndUpdate(at.below(), floor);
            level.removeBlock(at, false);
            store().clear();
            return null;
        });
        command(NAMED + "run setblock " + at(IN) + " minecraft:air");
    }

    /** 下のホッパーにある丸石の数（サーバーのスレッドで呼ぶ）。 */
    private static int hopper(BlockPos at) { return MC.getSingleplayerServer().overworld().getBlockEntity(at.below()) instanceof Container c ? c.countItem(Items.COBBLESTONE) : 0; }

    private static int taken(BlockPos at) { return server(() -> hopper(at)); }

    // ------------------------------------------------------------------ 許可

    /** クリエイティブを使った後は取り出しだけになり、遊んだまま設定のファイルを書き換えると、入れられるようになる。 */
    static void permission(Playing s, BlockPos at, UnaryOperator<double[]> spot) throws IOException {
        outside(at);
        command(NAMED + "run setblock " + at(IN) + " mcworld:gate");
        as("gamemode creative @s");
        as("gamemode survival @s");
        as("clear @s");
        as("item replace entity @s hotbar.1 with cobblestone 64");
        server(() -> { store().set(0, new ItemStack(Items.DIAMOND, 5)); return null; });
        sleep(500);
        InnerCheck.look(s, IN, 0, 0, 0);
        boolean open = opens(s, Items.DIAMOND);
        sleep(500);
        shot("gate-closed");
        quick(s, 55, spot);
        quick(s, 0, spot);
        String title = on(() -> s.client().screen().getTitle().getString());
        result(open && title.contains("取り出しだけ") && stored(Items.COBBLESTONE) == 0 && carried(true, Items.DIAMOND) == 5, "クリエイティブを使った後は、取り出しだけになる", title, stored(Items.COBBLESTONE), carried(true, Items.DIAMOND));
        Path file = FMLPaths.CONFIGDIR.get().resolve("mcworld-server.toml");
        String was = Files.readString(file);
        try {
            Files.writeString(file, was.replace("allowCreativeTransfer = false", "allowCreativeTransfer = true"));
            boolean read = until(() -> server(Gate.CREATIVE::get), 10_000, "設定の読み直し");
            quick(s, 55, spot);
            result(read && until(() -> stored(Items.COBBLESTONE) == 64, 3_000, "入る"), "設定のファイルで許可すると、遊んだままで入れられる", read, stored(Items.COBBLESTONE));
        } finally {
            Files.writeString(file, was);
        }
        shuts(s);
        until(() -> !server(Gate.CREATIVE::get), 10_000, "設定を戻す");
        server(() -> {
            store().clear();
            MC.getSingleplayerServer().overworld().removeBlock(at, false);
            return null;
        });
        command(NAMED + "run setblock " + at(IN) + " minecraft:air");
    }

    // ------------------------------------------------------------------ 強制終了

    /** 外で 12 個を入れ、中で 6 個を取って、中のワールドから出てすぐに、ゲームを強制終了する。 */
    static void crash(Playing s, BlockPos at) {
        as("clear @s");
        command("clear @a", NAMED + "run setblock " + at(IN) + " mcworld:gate");
        outside(at);
        command("give @a diamond 12");
        server(() -> MC.getSingleplayerServer().saveEverything(true, true, true));
        server(() -> {
            store().set(0, out().getInventory().removeItem(out().getInventory().findSlotMatchingItem(new ItemStack(Items.DIAMOND)), 12));
            Gate.Store.of(MC.getSingleplayerServer()).setDirty();
            return null;
        });
        sleep(500);
        InnerCheck.look(s, IN, 0, 0, 0);
        boolean open = opens(s, Items.DIAMOND);
        doing(() -> s.client().player().connection.send(new net.minecraft.network.protocol.game.ServerboundContainerClickPacket(s.client().player().containerMenu.containerId, 0, 0, 1,
                net.minecraft.world.inventory.ClickType.PICKUP, ItemStack.EMPTY, it.unimi.dsi.fastutil.ints.Int2ObjectMaps.emptyMap())));
        result(open && until(() -> server(() -> me().containerMenu.getCarried().getCount()) == 6, 3_000, "半分をつまむ"), "強制終了の前: 12 個のうち 6 個をつまんだ", stored(Items.DIAMOND));
        doing(() -> MC.setScreen(null)); // つまんだまま抜ける
        until(() -> server(() -> me() == null), 5_000, "抜ける");
        sleep(300);
        McWorld.LOG.info("[inner] ここで強制終了");
        Runtime.getRuntime().halt(7);
    }

    /** {@link #crash} の後に開き直したワールドで、増えても減ってもいないか。 */
    static void kept() {
        int bag = carried(false, Items.DIAMOND), chest = stored(Items.DIAMOND), inside = carried(true, Items.DIAMOND);
        result(bag == 0 && chest == 6 && inside == 6, "強制終了の後: 外 0・チェスト 6・中 6", bag, chest, inside);
    }

    // ------------------------------------------------------------------ 専用サーバー

    /** 専用サーバー越しに、両方のワールドで手で置き、外で入れた物を中で取り、中で入れた物を外で見る。サーバーの中身は見られないので、届いた物で確かめる。 */
    static void wire(McWorldScreen s) {
        BlockPos at = on(() -> MC.player.blockPosition().east(2)), in = on(() -> s.client().player().blockPosition().south(2));
        String me = NAMED + "as @e[name=" + on(() -> s.client().player().getScoreboardName()) + "] at @s run ";
        for (String line : List.of("setblock " + at(at) + " air", "setblock " + at(at.above()) + " air", "setblock " + at(at.below()) + " stone", "gamemode survival @s", "item replace entity @s hotbar.0 with mcworld:gate 1",
                me + "tp @s ~ ~ ~ 0 0", me + "clear @s", me + "item replace entity @s hotbar.0 with mcworld:gate 1", me + "item replace entity @s hotbar.1 with cobblestone 64",
                me + "fill ~-1 ~ ~-1 ~1 ~2 ~3 air", me + "setblock ~ ~-1 ~2 stone")) doing(() -> MC.getConnection().sendCommand(line));
        doing(() -> {
            MC.player.getInventory().selected = 0;
            s.client().player().getInventory().selected = 0;
        });
        sleep(1500);
        use(at.below());
        boolean outside = until(() -> on(() -> MC.level.getBlockState(at).is(Gate.block)), 3_000, "外に置く");
        InnerCheck.look(s, in.below(), 0, 0.5, 0);
        press(s, MC.options.keyUse);
        boolean inside = until(() -> on(() -> s.client().world().getBlockState(in).is(Gate.block)), 3_000, "中に置く");
        doing(() -> MC.getConnection().sendCommand("setblock " + at(at.above()) + " hopper[facing=down]{Items:[{Slot:0b,id:\"diamond\",count:5}]}"));
        sleep(3000);
        InnerCheck.look(s, in, 0, 0, 0);
        result(outside && inside && opens(s, Items.DIAMOND) && on(() -> s.client().player().containerMenu.getSlot(0).getItem().getCount()) == 5, "専用サーバー: 外のホッパーで入れた物が、中のチェストに見える");
        quick(s, 0, g -> s.at(g[0], g[1]));
        quick(s, 55, g -> s.at(g[0], g[1]));
        sleep(700);
        result(on(() -> s.client().player().getInventory().countItem(Items.DIAMOND) == 5 && s.client().player().containerMenu.getSlot(0).getItem().getCount() == 64), "専用サーバー: 取り出して、丸石を入れる");
        shot("gate-wire");
        shuts(s);
    }

    /** 中のワールドを出た後、外の本物の画面で、中で入れた丸石を見て取り出す。 */
    static void wireOutside() {
        BlockPos at = on(() -> MC.player.blockPosition().east(2));
        use(at);
        boolean seen = until(() -> on(() -> MC.screen instanceof ContainerScreen c && c.getMenu().getSlot(0).getItem().is(Items.COBBLESTONE)), 5_000, "外で開く");
        doing(() -> MC.gameMode.handleInventoryMouseClick(MC.player.containerMenu.containerId, 0, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, MC.player));
        sleep(700);
        result(seen && on(() -> MC.player.getInventory().countItem(Items.COBBLESTONE)) >= 64, "専用サーバー: 中で入れた丸石を、外の画面で取り出す", on(() -> MC.player.getInventory().countItem(Items.COBBLESTONE)));
        doing(() -> MC.player.closeContainer());
        for (String line : List.of("setblock " + at(at.above()) + " air", "setblock " + at(at) + " air", "clear @s")) doing(() -> MC.getConnection().sendCommand(line));
        sleep(500);
    }
}
