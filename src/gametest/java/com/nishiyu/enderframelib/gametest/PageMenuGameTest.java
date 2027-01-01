package com.nishiyu.enderframelib.gametest;

import com.mojang.authlib.GameProfile;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.OpenMenuS2CPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** アイテムの枠のあるページ（EF11-3）: 枠の決まりをサーバーが守り、どう押されてもアイテムが増えも減りもせず、開いてよい間だけ開く。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class PageMenuGameTest {
    private static final Ui.Html PAGE = Ui.html("<mc-slot-grid cols='6' rows='1'></mc-slot-grid><mc-inventory start='6'></mc-inventory>");
    /** 持ち物の枠の、ページの枠（6 つ）の次からの番号。 */
    private static final int MAIN = 6, HOTBAR = MAIN + 27, END = HOTBAR + 9;

    /** 0 石炭だけ、1 板だけ（Shift＋クリックでは入らない）、2 取るだけ、3 見るだけ、4 1 つまで、5 何でも。 */
    private static PageMenu machine(Container items) {
        return PageMenu.create()
                .slot(items, 0, slot -> slot.accepts(Ingredient.of(Items.COAL)))
                .slot(items, 1, slot -> slot.accepts(Ingredient.of(Items.OAK_PLANKS)).noShiftClick())
                .slot(items, 2, slot -> slot.takeOnly())
                .slot(items, 3, slot -> slot.viewOnly())
                .slot(items, 4, slot -> slot.max(1))
                .slot(items, 5);
    }

    @GameTest(template = "empty_floor", batch = "page_menu_rules", timeoutTicks = 100)
    public static void theServerKeepsTheRulesOfTheSlots(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SimpleContainer items = new SimpleContainer(6);
        items.setItem(2, new ItemStack(Items.IRON_INGOT, 10));
        items.setItem(3, new ItemStack(Items.DIAMOND, 7));
        List<String> taken = new ArrayList<>();
        PageMenu menu = PageMenu.create().slot(items, 0, s -> s.accepts(Ingredient.of(Items.COAL))).slot(items, 1, s -> s.acceptsIf(stack -> stack.is(Items.OAK_PLANKS)))
                .slot(items, 2, s -> s.takeOnly().onTake((by, stack) -> taken.add(by == player ? named(stack) : "?")))
                .slot(items, 3, s -> s.viewOnly()).slot(items, 4, s -> s.max(1)).slot(items, 5, s -> s.acceptsIf(stack -> { throw new IllegalStateException("a rule of a mod"); }));
        helper.assertTrue(EnderFrameAPI.get().open(player, PAGE, menu) != null && player.containerMenu instanceof PageContainerMenu, "the menu was not opened");

        carry(player, new ItemStack(Items.OAK_PLANKS, 5));
        for (int slot : new int[] {0, 2, 3, 5}) click(player, slot, 0, ClickType.PICKUP);
        same(helper, "minecraft:oak_planks*5", named(carried(player)), "refused items stay in the hand");
        same(helper, "[, , minecraft:iron_ingot*10, minecraft:diamond*7, , ]", listed(items), "refused items changed a slot");
        click(player, 4, 0, ClickType.PICKUP);
        same(helper, "minecraft:oak_planks*4", named(carried(player)), "a slot for 1 item");
        click(player, 1, 0, ClickType.PICKUP);
        same(helper, "[, minecraft:oak_planks*4, minecraft:iron_ingot*10, minecraft:diamond*7, minecraft:oak_planks*1, ]", listed(items), "accepted items");

        click(player, 3, 0, ClickType.PICKUP);
        click(player, 3, 0, ClickType.QUICK_MOVE);
        click(player, 3, 1, ClickType.THROW);
        click(player, 3, 0, ClickType.SWAP);
        same(helper, "", named(carried(player)), "a slot that is only shown was taken from");
        carry(player, new ItemStack(Items.DIAMOND, 1));
        click(player, 3, 0, ClickType.PICKUP_ALL);
        same(helper, "minecraft:diamond*1", named(carried(player)), "a double click took from a slot that is only shown");
        carry(player, ItemStack.EMPTY);

        click(player, 2, 1, ClickType.PICKUP);
        click(player, MAIN, 0, ClickType.PICKUP);
        click(player, 2, 0, ClickType.QUICK_MOVE);
        same(helper, "[minecraft:iron_ingot*5, minecraft:iron_ingot*5]", taken.toString(), "what onTake was told");
        same(helper, "[, minecraft:oak_planks*4, , minecraft:diamond*7, minecraft:oak_planks*1, ]", listed(items), "the result was not taken");
        finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "page_menu_shift", timeoutTicks = 100)
    public static void aShiftClickGoesOnlyWhereTheItemIsAccepted(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SimpleContainer items = new SimpleContainer(6);
        items.setItem(0, new ItemStack(Items.COAL, 60));
        items.setItem(2, new ItemStack(Items.IRON_INGOT, 3));
        items.setItem(5, new ItemStack(Items.STONE, 64));
        EnderFrameAPI.get().open(player, PAGE, machine(items));
        var held = player.getInventory();

        held.setItem(9, new ItemStack(Items.COAL, 10)); // 枠 0 に 4、残りは 1 つまでの枠に 1、その残りは手元のまま
        click(player, MAIN, 0, ClickType.QUICK_MOVE);
        same(helper, "minecraft:coal*64 minecraft:coal*1 minecraft:coal*5", named(items.getItem(0)) + " " + named(items.getItem(4)) + " " + named(held.getItem(9)), "coal");
        held.setItem(10, new ItemStack(Items.IRON_INGOT, 5)); // 取るだけの枠に同じアイテムがあっても足さない。何でも入る枠は満ちているので、動かない
        click(player, MAIN + 1, 0, ClickType.QUICK_MOVE);
        same(helper, "minecraft:iron_ingot*3 minecraft:iron_ingot*5 ", named(items.getItem(2)) + " " + named(held.getItem(10)) + " " + named(held.getItem(0)), "iron");
        held.setItem(11, new ItemStack(Items.OAK_PLANKS, 5)); // Shift＋クリックでは入れない枠
        click(player, MAIN + 2, 0, ClickType.QUICK_MOVE);
        same(helper, "", named(items.getItem(1)), "planks went into a slot without Shift-click");
        click(player, 5, 0, ClickType.QUICK_MOVE); // ページからは、持ち物の後ろから
        same(helper, " minecraft:stone*64", named(items.getItem(5)) + " " + named(held.getItem(8)), "from the page");

        // そのアイテムを入れる枠がページに無ければ、持ち物とホットバーの間で移る
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slot(items, 0, s -> s.accepts(Ingredient.of(Items.COAL))).slot(items, 2, s -> s.takeOnly()));
        click(player, 2 + 1, 0, ClickType.QUICK_MOVE);
        same(helper, "minecraft:iron_ingot*3  minecraft:iron_ingot*5", named(items.getItem(2)) + " " + named(held.getItem(10)) + " " + named(held.getItem(0)), "to the hotbar");
        click(player, 2 + 27, 0, ClickType.QUICK_MOVE);
        same(helper, " minecraft:iron_ingot*5", named(held.getItem(0)) + " " + named(held.getItem(10)), "from the hotbar");
        finish(helper, player);
    }

    /** 2 人が同じ容れ物を好き勝手に押し、1 人は接続が切れ、1 人は閉じる。アイテムの数は、床に落ちた分も合わせて変わらない。 */
    @GameTest(template = "empty_floor", batch = "page_menu_many_clicks", timeoutTicks = 400)
    public static void noClickMakesOrLosesAnItem(GameTestHelper helper) {
        for (int seed = 0; seed < 6; seed++) {
            Random random = new Random(seed);
            SimpleContainer items = new SimpleContainer(6);
            items.setItem(2, new ItemStack(Items.IRON_INGOT, 40));
            items.setItem(3, new ItemStack(Items.DIAMOND, 7));
            List<ServerPlayer> players = List.of(player(helper), player(helper));
            List<SimpleContainer> own = List.of(new SimpleContainer(2), new SimpleContainer(2));
            for (int p = 0; p < 2; p++) {
                Item[] kinds = {Items.COAL, Items.OAK_PLANKS, Items.IRON_INGOT, Items.DIAMOND, Items.DIAMOND_SWORD, Items.ENDER_PEARL};
                for (int i = 0; i < 24; i++) {
                    ItemStack stack = new ItemStack(kinds[random.nextInt(kinds.length)]);
                    stack.setCount(1 + random.nextInt(stack.getMaxStackSize()));
                    players.get(p).getInventory().setItem(random.nextInt(36), stack);
                }
                EnderFrameAPI.get().open(players.get(p), PAGE, machine(items).slots(own.get(p)).giveBack(own.get(p)));
            }
            Map<String, Integer> before = counted(helper, players, items, own);
            int drops = 0;
            for (int i = 0; i < 6000; i++) {
                ServerPlayer player = players.get(random.nextInt(2));
                int slot = random.nextInt(40) == 0 ? new int[] {-999, -1, -2, 500, Short.MAX_VALUE, Short.MIN_VALUE}[random.nextInt(6)] : random.nextInt(END + 2);
                ClickType type = ClickType.values()[random.nextInt(ClickType.values().length)];
                if ((type == ClickType.THROW || slot == -999) && random.nextInt(8) != 0) continue; // 床に落とし切らない
                int button = random.nextInt(30) == 0 ? random.nextInt(256) - 128 : type == ClickType.QUICK_CRAFT ? random.nextInt(12) : type == ClickType.SWAP ? random.nextInt(9) : random.nextInt(2);
                click(player, slot, button, type);
                Map<String, Integer> now = counted(helper, players, items, own);
                if (!now.equals(before)) helper.fail("seed " + seed + ", click " + i + " (" + type + " " + button + " on " + slot + "): " + before + " → " + now);
                kept(helper, items);
            }
            disconnect(players.get(0));
            players.get(1).closeContainer();
            helper.assertTrue(own.get(0).isEmpty() && own.get(1).isEmpty(), "items were left in a container that is given back");
            same(helper, before.toString(), counted(helper, players, items, own).toString(), "after the menus closed");
            disconnect(players.get(1));
            floor(helper).forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    /** 決まりの全ての組が守られている。 */
    private static void kept(GameTestHelper helper, Container items) {
        ItemStack coal = items.getItem(0), planks = items.getItem(1), result = items.getItem(2), shown = items.getItem(3), one = items.getItem(4);
        boolean kept = (coal.isEmpty() || coal.is(Items.COAL)) && (planks.isEmpty() || planks.is(Items.OAK_PLANKS))
                && (result.isEmpty() || result.is(Items.IRON_INGOT) && result.getCount() <= 40) && named(shown).equals("minecraft:diamond*7") && one.getCount() <= 1;
        if (!kept) helper.fail("a rule was broken: " + listed(items));
    }

    /** クライアントが先に出す答えは、サーバーの答えと同じ（違うと、アイテムが一度消えたり戻ったりして見える）。 */
    @GameTest(template = "empty_floor", batch = "page_menu_client", timeoutTicks = 200)
    public static void theClientKnowsTheSameAnswer(GameTestHelper helper) {
        ServerPlayer player = player(helper), seen = player(helper);
        SimpleContainer items = new SimpleContainer(6);
        items.setItem(2, new ItemStack(Items.IRON_INGOT, 40));
        items.setItem(3, new ItemStack(Items.DIAMOND, 7));
        EnderFrameAPI.get().open(player, PAGE, machine(items).size(200, 180));
        PageContainerMenu client = clientMenu(player, seen);
        helper.assertTrue(client.width() == 200 && client.height() == 180 && client.sessionId().equals(((PageContainerMenu) player.containerMenu).sessionId()), "the page of the client");
        helper.assertTrue(client.slots.size() == player.containerMenu.slots.size(), "slots: " + client.slots.size());

        Random random = new Random(7);
        Item[] kinds = {Items.COAL, Items.OAK_PLANKS, Items.IRON_INGOT, Items.DIAMOND, Items.DIAMOND_SWORD};
        for (int i = 0; i < 4000; i++) {
            if (i % 200 == 0) {
                for (int at = 0; at < 36; at++) {
                    ItemStack stack = random.nextBoolean() ? ItemStack.EMPTY : new ItemStack(kinds[random.nextInt(kinds.length)]);
                    if (!stack.isEmpty()) stack.setCount(1 + random.nextInt(stack.getMaxStackSize()));
                    player.getInventory().setItem(at, stack);
                }
                for (int at = 0; at < client.slots.size(); at++) client.getSlot(at).set(player.containerMenu.getSlot(at).getItem().copy());
                client.setCarried(player.containerMenu.getCarried().copy());
            }
            int slot = random.nextInt(END);
            ClickType type = ClickType.values()[random.nextInt(ClickType.values().length)];
            int button = type == ClickType.QUICK_CRAFT ? random.nextInt(8) : type == ClickType.SWAP ? random.nextInt(9) : random.nextInt(2);
            client.clicked(slot, button, type, seen);
            click(player, slot, button, type);
            String server = contents(player.containerMenu.slots) + named(carried(player)), shown = contents(client.slots) + named(client.getCarried());
            if (!server.equals(shown)) helper.fail("click " + i + " (" + type + " " + button + " on " + slot + ")\nserver " + server + "\nclient " + shown);
        }
        disconnect(seen);
        finish(helper, player);
        floor(helper).forEach(ItemEntity::discard);
    }

    @GameTest(template = "empty_floor", batch = "page_menu_valid", timeoutTicks = 100)
    public static void theMenuIsOnlyOpenWhileItMayBe(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        ServerPlayer player = player(helper);
        // 容れ物のブロックが壊れた: 次の tick を待たずに、取り出せない
        Container chest = chest(helper, pos);
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(chest));
        click(player, 0, 0, ClickType.PICKUP);
        same(helper, "minecraft:stone*5", named(carried(player)), "a block in reach");
        click(player, 0, 0, ClickType.PICKUP);
        chest.setItem(1, new ItemStack(Items.DIAMOND, 3));
        helper.getLevel().removeBlock(pos, false);
        chest.setItem(1, new ItemStack(Items.DIAMOND, 3)); // 壊れた容れ物に、まだアイテムがあるとしても
        click(player, 1, 0, ClickType.PICKUP);
        same(helper, "", named(carried(player)), "items came out of a block that is gone");
        ticked(helper, player, false, "a block that is gone");

        // 遠くへ行った（at で指した、アイテムの枠の無いブロック）
        chest(helper, pos);
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(new SimpleContainer(1)).at(helper.getLevel().getBlockEntity(pos)));
        ticked(helper, player, true, "a block in reach");
        Vec3 near = player.position();
        player.setPos(near.add(30, 0, 0));
        ticked(helper, player, false, "a block 30 blocks away");
        player.setPos(near);

        // 決めた条件
        boolean[] on = {true};
        AtomicInteger closed = new AtomicInteger();
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().validWhile(by -> on[0]).onClose(by -> closed.incrementAndGet()));
        ticked(helper, player, true, "a condition that holds");
        on[0] = false;
        ticked(helper, player, false, "a condition that does not hold");
        helper.assertTrue(closed.get() == 1, "onClose ran " + closed.get() + " times");

        // 状態を閉じた・その人を断った
        UIState state = EnderFrameAPI.get().open(player, PAGE, PageMenu.create());
        ticked(helper, player, true, "an open page");
        state.close();
        ticked(helper, player, false, "a closed page");
        state = EnderFrameAPI.get().open(player, PAGE, PageMenu.create()).setAccessValidator(by -> false);
        ticked(helper, player, false, "a page that refuses the player");
        finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "page_menu_values", timeoutTicks = 100)
    public static void theValuesFollowTheMachineAndEndWithTheMenu(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        int[] progress = {3};
        AtomicInteger asked = new AtomicInteger(), pressed = new AtomicInteger();
        UIState first = EnderFrameAPI.get().open(player, PAGE, PageMenu.create()
                .value("broken", () -> { asked.incrementAndGet(); throw new IllegalStateException("a value of a mod"); })
                .value("progress", () -> progress[0]));
        same(helper, 3, first.get("progress"), "the value when the page opens");
        progress[0] = 9;
        player.containerMenu.broadcastChanges();
        same(helper, 9, first.get("progress"), "the value after a tick");
        helper.assertTrue(asked.get() > 1, "a value that failed once is not asked again");

        // 別のページを開くと、前のページと値は残らない
        UIState second = EnderFrameAPI.get().open(player, PAGE, PageMenu.create()).onAction("go", (by, payload) -> pressed.incrementAndGet());
        helper.assertTrue(first.isClosed() && !second.isClosed() && second.get("progress") == null, "the page before is still there");
        String id = second.instanceId();
        ScreenReachGameTest.act(player, id, "go");
        helper.assertTrue(pressed.get() == 1, "a button of the page does not work");
        // クライアントがページを閉じたと言わなくても、メニューが閉じれば操作できない
        player.closeContainer();
        ScreenReachGameTest.act(player, id, "go");
        helper.assertTrue(pressed.get() == 1 && second.isClosed() && UIStateManager.find(id) == null, "the page still works without its menu");

        // 名前の付いたページは、ほかの人のために残る
        UIState shared = EnderFrameAPI.get().open(player, PAGE.session("gametest:menu"), PageMenu.create());
        player.closeContainer();
        helper.assertTrue(!shared.isClosed(), "a shared page was closed for everyone");
        shared.close();
        finish(helper, player);
    }

    /** 自分のパケットで開いても（EF10-5）、番号・知らせる順・ほかの MOD への知らせは、Minecraft のコンテナと同じ。 */
    @GameTest(template = "empty_floor", batch = "page_menu_like_minecraft")
    public static void aPageOpensAsAContainerOfMinecraftDoes(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        List<AbstractContainerMenu> told = new ArrayList<>();
        Consumer<PlayerContainerEvent.Open> listener = event -> { if (event.getEntity() == player) told.add(event.getContainer()); };
        NeoForge.EVENT_BUS.addListener(PlayerContainerEvent.Open.class, listener);
        try {
            SimpleContainer items = new SimpleContainer(27);
            items.setItem(0, new ItemStack(Items.DIAMOND, 3));
            SimpleMenuProvider chest = new SimpleMenuProvider((id, inventory, by) -> ChestMenu.threeRows(id, inventory, items), Component.literal("chest"));
            player.openMenu(chest);
            int first = player.containerMenu.containerId;
            EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(items));
            AbstractContainerMenu page = player.containerMenu;
            helper.assertTrue(page instanceof PageContainerMenu && page.containerId == first + 1, "the number of the page: " + page.containerId + " after " + first);
            List<String> order = new ArrayList<>();
            for (Object sent : sent(player)) {
                if (sent instanceof ClientboundContainerClosePacket closed && closed.getContainerId() == first) order.add("close the chest");
                if (sent instanceof OpenMenuS2CPacket opened && opened.containerId() == page.containerId) order.add("open");
                if (sent instanceof ClientboundContainerSetContentPacket content && content.getContainerId() == page.containerId) order.add(named(content.getItems().get(0)));
            }
            same(helper, "[close the chest, open, minecraft:diamond*3]", order.toString(), "what the client was told");
            player.openMenu(chest);
            helper.assertTrue(player.containerMenu.containerId == first + 2 && told.size() == 3 && told.get(1) == page, "what other mods were told: " + told);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        finish(helper, player);
    }

    /** Esc の知らせが届く前に次のページを開いても、次のページは閉じない。 */
    @GameTest(template = "empty_floor", batch = "page_menu_late_close")
    public static void aLateCloseDoesNotCloseTheNextPage(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        SimpleContainer items = new SimpleContainer(3);
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(items));
        int first = player.containerMenu.containerId;
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(items));
        var second = player.containerMenu;
        for (int late : new int[] {first, 0}) { // 0 は、持ち物の画面を閉じた知らせ
            player.connection.handleContainerClose(new ServerboundContainerClosePacket(late));
            helper.assertTrue(player.containerMenu == second && second.containerId != first, "the page was closed by the close of " + late);
        }
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(second.containerId));
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "the page did not close");
        finish(helper, player);
    }

    /** 閉じたときに前のページへ戻す作りが動く。別のページに替わったときは、替えたページが残る。 */
    @GameTest(template = "empty_floor", batch = "page_menu_back")
    public static void aPageCanOpenAnotherWhenItCloses(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        int[] back = {0};
        SimpleContainer list = new SimpleContainer(1), detail = new SimpleContainer(2), other = new SimpleContainer(4);
        Runnable openDetail = () -> EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(detail).withoutInventory().onClose(by -> {
            back[0]++;
            EnderFrameAPI.get().open(by, PAGE, PageMenu.create().slots(list).withoutInventory());
        }));
        openDetail.run();
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        helper.assertTrue(back[0] == 1 && player.containerMenu instanceof PageContainerMenu && player.containerMenu.slots.size() == 1,
                "after the detail page: " + player.containerMenu.slots.size() + " slots, went back " + back[0] + " times");

        openDetail.run();
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().slots(other).withoutInventory());
        helper.assertTrue(back[0] == 2 && player.containerMenu.slots.size() == 4, "after another page: " + player.containerMenu.slots.size() + " slots, went back " + back[0] + " times");
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));
        helper.assertTrue(player.containerMenu == player.inventoryMenu, "a page is left open");
        finish(helper, player);
    }

    /** EnderFrameLib の無い人には開かず、つながったまま。 */
    @GameTest(template = "empty_floor", batch = "page_menu_without_the_mod", timeoutTicks = 100)
    public static void nothingOpensWithoutTheMod(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        AtomicInteger closed = new AtomicInteger();
        helper.assertTrue(EnderFrameAPI.get().open(player, PAGE, PageMenu.create().onClose(by -> closed.incrementAndGet())) == null, "a menu was opened");
        helper.assertTrue(player.containerMenu == player.inventoryMenu && closed.get() == 0 && !player.hasDisconnected(), "the player was changed");
        finish(helper, player);
    }

    /** 手引きの「Testing a page in a GameTest」のとおりに作った人には開き、ボタンも押せる（EF6-6）。 */
    @GameTest(template = "empty_floor", batch = "page_menu_as_in_the_guide", timeoutTicks = 100)
    public static void thePlayerOfTheGuideGetsThePage(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 2))));
        UIState page = EnderFrameAPI.get().open(player, PAGE, machine(new SimpleContainer(6)));
        helper.assertTrue(page != null && player.containerMenu instanceof PageContainerMenu, "the page was not opened");

        List<String> pressed = new ArrayList<>();
        page.onAction("mode", (by, payload) -> pressed.add(payload.getString("Value")));
        CompoundTag data = new CompoundTag();
        data.putString("Value", "fast");
        page.dispatchAction("mode", player, data);
        helper.assertTrue(pressed.equals(List.of("fast")), "the button did " + pressed);
        finish(helper, player);
    }

    // ------------------------------------------------------------------ ツール

    /** EnderFrameLib のあるクライアントの人（サバイバル）。 */
    static ServerPlayer player(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-mock-player"), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {}; // 素の ServerPlayer だと、NeoForge が本物の接続として設定を送ろうとする
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection); // 入る前に（KubeJS は、通信の用意の無い人を断る）
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 2))));
        return player;
    }

    /** クライアントが送るとおりに押す。 */
    static void click(ServerPlayer player, int slot, int button, ClickType type) {
        player.connection.handleContainerClick(SentClicks.of(player.containerMenu, slot, button, type));
    }

    private static ItemStack carried(ServerPlayer player) { return player.containerMenu.getCarried(); }

    private static void carry(ServerPlayer player, ItemStack stack) { player.containerMenu.setCarried(stack); }

    /** {@code player} に届いた「開く」から、{@code seen} を持ち主にして作った、クライアントの側のメニュー。 */
    private static PageContainerMenu clientMenu(ServerPlayer player, ServerPlayer seen) {
        OpenMenuS2CPacket open = null;
        for (Object sent : sent(player)) if (sent instanceof OpenMenuS2CPacket found) open = found;
        if (open == null) throw new IllegalStateException("the client was not told to open the menu");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess(), ConnectionType.NEOFORGE); // ほかの PC に届くときと同じに、バイト列に通す
        OpenMenuS2CPacket.STREAM_CODEC.encode(buf, open);
        PageContainerMenu made = PageContainerMenu.onClient(OpenMenuS2CPacket.STREAM_CODEC.decode(buf), seen.getInventory());
        if (buf.isReadable()) throw new IllegalStateException(buf.readableBytes() + " bytes were not read");
        return made;
    }

    /** {@code player} に送ったパケット（送った順。MOD のパケットは中身）。 */
    static List<Object> sent(ServerPlayer player) {
        List<Object> out = new ArrayList<>();
        for (Object sent : ((EmbeddedChannel) player.connection.getConnection().channel()).outboundMessages()) {
            out.add(sent instanceof ClientboundCustomPayloadPacket packet ? packet.payload() : sent);
        }
        return out;
    }

    private static Container chest(GameTestHelper helper, BlockPos pos) {
        helper.getLevel().setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        Container chest = (Container) helper.getLevel().getBlockEntity(pos);
        chest.setItem(0, new ItemStack(Items.STONE, 5));
        return chest;
    }

    /** サーバーの 1 tick（{@code ServerPlayer.tick}）が、開いたままにする・閉じる。 */
    private static void ticked(GameTestHelper helper, ServerPlayer player, boolean open, String when) {
        player.tick();
        helper.assertTrue(player.containerMenu instanceof PageContainerMenu == open, when + ": the menu is " + (open ? "closed" : "still open"));
    }

    private static List<ItemEntity> floor(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(new BlockPos(1, 2, 2))).inflate(12));
    }

    private static Map<String, Integer> counted(GameTestHelper helper, List<ServerPlayer> players, Container items, List<SimpleContainer> own) {
        Map<String, Integer> out = new TreeMap<>();
        add(out, items);
        own.forEach(each -> add(out, each));
        for (ServerPlayer player : players) {
            add(out, player.getInventory());
            add(out, carried(player));
        }
        floor(helper).forEach(drop -> add(out, drop.getItem()));
        return out;
    }

    private static void add(Map<String, Integer> out, Container items) { for (int i = 0; i < items.getContainerSize(); i++) add(out, items.getItem(i)); }

    private static void add(Map<String, Integer> out, ItemStack stack) {
        if (!stack.isEmpty()) out.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
    }

    private static String named(ItemStack stack) { return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()) + "*" + stack.getCount(); }

    private static String listed(Container items) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < items.getContainerSize(); i++) out.add(named(items.getItem(i)));
        return out.toString();
    }

    private static String contents(List<Slot> slots) { return slots.stream().map(slot -> named(slot.getItem())).toList().toString(); }

    private static void same(GameTestHelper helper, Object expected, Object actual, String what) {
        helper.assertTrue(expected.equals(actual), what + ": expected " + expected + ", but was " + actual);
    }

    static void disconnect(ServerPlayer player) {
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(Component.literal("gametest done")));
    }

    static void finish(GameTestHelper helper, ServerPlayer player) {
        disconnect(player);
        helper.succeed();
    }
}
