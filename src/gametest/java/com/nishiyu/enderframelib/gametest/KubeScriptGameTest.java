package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.resource.ItemChoices;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.HudOptionsS2CPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.resource.ControlValues;
import com.nishiyu.enderframelib.resource.EntityPoses;
import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * KubeJS のスクリプト（{@code src/devTest/kubejs}）から作ったページ（EF12-2）。名前空間を分けてあり、{@code -PefKubejs} の起動では、ここだけが流れる
 * （ほかの試験の偽の人は、KubeJS が接続を断る。{@code scripts/check.sh} は、KubeJS の無い起動とある起動の両方を回す）。
 */
@GameTestHolder("kubetest")
@PrefixGameTestTemplate(false)
public final class KubeScriptGameTest {
    /** KubeJS の記録は、ここへも同じ行が出る（{@code logs/kubejs/server.log} は、裏のスレッドが数秒ごとに書く）。 */
    private static final Path LOG = Path.of("logs/latest.log");

    private KubeScriptGameTest() {}

    /** レシピを引いて、ページへ渡す（EF14-1）。開く先の JEI は、プレイヤーの側にある。 */
    @GameTest(template = "empty_floor", batch = "kubejs_recipe")
    public static void aScriptShowsARecipe(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        UIStateImpl page = shown(helper, player, "recipe");
        List<?> grid = (List<?>) page.get("grid");
        same(helper, 9, grid.size(), "the places of a crafting table");
        same(helper, List.of("minecraft:stick"), ItemChoices.of((String) ((Map<?, ?>) grid.get(3)).get("item")), "the place under the coal");
        same(helper, "minecraft:torch*4 minecraft:crafting_table 0 true", page.get("result") + " " + page.get("station") + " " + page.get("time") + " " + page.get("missing"), "the recipe");
        int before = lines().size();
        for (String item : new String[] {"minecraft:stick", "", "x".repeat(4000)}) act(player, page, "show", item);
        same(helper, before, lines().size(), "mistakes of showRecipes");
        page.close();
        PageMenuGameTest.finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "kubejs_shop")
    public static void aScriptMakesAShop(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        UIState log = log();
        UIStateImpl shop = shown(helper, player, "shop");
        helper.assertTrue("kubetest:shop".equals(shop.name()), "the name of the page: " + shop.name());
        same(helper, 10, shop.get("coins"), "a whole number of a script");
        helper.assertTrue(shop.isZoomable(), "zoom: true");
        Map<?, ?> bread = (Map<?, ?>) ((List<?>) shop.get("goods")).get(1);
        same(helper, "minecraft:bread minecraft:bread*2 Bread 5", bread.get("id") + " " + bread.get("icon") + " " + bread.get("name") + " " + bread.get("price"), "a row of a list");

        act(player, shop, "buy", "minecraft:bread");
        same(helper, 5, shop.get("coins"), "after buying");
        helper.assertTrue(held(player, Items.BREAD) == 2, "the script gave " + held(player, Items.BREAD) + " bread");
        // クライアントの値は、スクリプトが使う前に確かめる
        for (String wrong : new String[] {"minecraft:diamond", "", "x".repeat(5000)}) act(player, shop, "buy", wrong);
        act(player, shop, "steal", "minecraft:bread");
        same(helper, 5, shop.get("coins"), "after wrong values");
        act(player, shop, "buy", "minecraft:bread");
        act(player, shop, "buy", "minecraft:apple");
        same(helper, "0 コインが足りない", shop.get("coins") + " " + shop.get("said"), "without coins");
        UIStateManager.tickAll();
        same(helper, "1 0 3", log.get("opened") + " " + log.get("coins") + " " + log.get("actions"), "opened, coins, actions"); // 断った操作は、後の受け手へも渡らない
        shop.hideFrom(player);
        shop.close();
        UIStateManager.tickAll();
        same(helper, player.getGameProfile().getName() + " 0", log.get("closed"), "the event of the closing");
        log.close();
        PageMenuGameTest.finish(helper, player);
    }

    /** 窓・メニュー・ツールチップ・色の選択（EF15-1）。動きは見る人の側にあり、サーバーは、どの要素に付けるかだけを送る。 */
    @GameTest(template = "empty_floor", batch = "kubejs_controls")
    public static void aScriptAddsControls(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        UIStateImpl page = shown(helper, player, "controls");
        same(helper, List.of(PageControl.colorPicker("#tint"), PageControl.menu(".row", ".row-menu"), PageControl.tooltip("#tint", "#tint-tip"), PageControl.window("#bag", ".title")), controls(page), "the controls of the page");
        act(player, page, "drop", "2");
        same(helper, "dropped 2", page.get("said"), "an entry of the menu");
        act(player, page, "tint", "#b02e26");
        same(helper, "tint #b02e26", page.get("said"), "a picked colour");
        act(player, page, "lock", "");
        helper.assertTrue(controls(page).stream().noneMatch(control -> control.kind() == PageControl.Kind.MENU), "the menu is still there: " + controls(page));
        page.close();
        PageMenuGameTest.finish(helper, player);
    }

    private static List<PageControl> controls(UIStateImpl page) {
        Map<String, String> values = new java.util.TreeMap<>();
        page.snapshot().forEach((key, value) -> { if (ControlValues.isKey(key)) values.put(key, (String) value); });
        return ControlValues.read(values);
    }

    @GameTest(template = "empty_floor", batch = "kubejs_hud")
    public static void aScriptShowsSeveralHuds(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper), other = PageMenuGameTest.player(helper);
        UIStateImpl hello = UIStateManager.find(UiIds.personal("kubejs_hud_hello", player));
        helper.assertTrue(hello != null && hello.isViewer(player), "the HUD of the login event is not shown");
        for (ServerPlayer one : List.of(player, other)) run(one, "hud");
        List<UIStateImpl> huds = shownTo(player);
        helper.assertTrue(huds.size() == 2 && huds.stream().noneMatch(hud -> hud.isViewer(other)), huds.size() + " huds, or shared with another player");
        UIStateImpl mana = huds.stream().filter(hud -> hud.name().equals("kubetest:mana")).findFirst().orElseThrow();
        same(helper, 30, mana.get("mana"), "the value of a HUD");
        same(helper, "minecraft:overworld", huds.stream().filter(hud -> hud != mana).findFirst().orElseThrow().get("place"), "the name of a dimension");
        run(player, "hud"); // もう一度出しても、2 つのまま
        helper.assertTrue(shownTo(player).size() == 2, "shown again: " + shownTo(player).size() + " huds");
        run(other, "notice");
        List<String> options = PageMenuGameTest.sent(other).stream().filter(HudOptionsS2CPacket.class::isInstance).map(HudOptionsS2CPacket.class::cast)
                .map(packet -> packet.instanceId().replaceAll("^kubejs_hud_|[/:_][-0-9a-f]{32,36}.*$", "") + " " + packet.options().inFront() + " " + packet.options().seconds()).toList();
        same(helper, List.of("task true 0.0", "notice true 4.0"), options, "the HUDs in front of the screens");
        PageMenuGameTest.disconnect(other);
        PageMenuGameTest.finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "kubejs_box")
    public static void aScriptMakesAContainer(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        for (int round = 0; round < 2; round++) {
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(Items.COAL, 20));
            player.getInventory().setItem(10, new ItemStack(Items.STONE, 5));
            UIStateImpl box = shown(helper, player, "box");
            helper.assertTrue(player.containerMenu instanceof PageContainerMenu && player.containerMenu.slots.size() == 3 + 36, "no slots");
            int inventory = 3;
            PageMenuGameTest.click(player, inventory, 0, ClickType.QUICK_MOVE);
            same(helper, 16, player.containerMenu.getSlot(0).getItem().getCount(), "coal in the slot of a script");
            PageMenuGameTest.click(player, inventory + 1, 0, ClickType.QUICK_MOVE);
            helper.assertTrue(player.containerMenu.getSlot(1).getItem().is(Items.COAL) && held(player, Items.STONE) == 5, "a function of the script did not refuse the stone"); // 石炭の残りは入る
            player.containerMenu.broadcastChanges();
            same(helper, 16, box.get("coal"), "a value that follows the items");
            act(player, box, "make", "9");
            helper.assertTrue(!player.containerMenu.getSlot(2).hasItem(), "a number that is too large was used");
            act(player, box, "make", "3");
            same(helper, 3, player.containerMenu.getSlot(2).getItem().getCount(), "a number of the client");
            PageMenuGameTest.click(player, 2, 0, ClickType.QUICK_MOVE);
            helper.assertTrue(held(player, Items.DIAMOND) == 3, "the result was not taken");
            player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));
            helper.assertTrue(player.containerMenu == player.inventoryMenu && held(player, Items.COAL) == 20, "the items did not come back: " + held(player, Items.COAL));
            List<UIStateImpl> next = shownTo(player); // onClose の中の openShop は、1 つおき
            helper.assertTrue(next.size() == 1 - round, "pages after closing: " + next.size());
            next.forEach(UIStateImpl::close);
        }
        PageMenuGameTest.finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "kubejs_world")
    public static void aScriptPutsScreensIntoTheWorld(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        run(player, "world");
        UIStateImpl screen = UIStateManager.find("kubetest:round");
        helper.assertTrue(screen != null && Integer.valueOf(1).equals(screen.get("round")), "the screen has no page of the script");
        helper.assertTrue(HologramRegistry.ids().contains("kubetest_sign"), "no hologram");
        Hologram tag = HologramRegistry.all().stream().filter(h -> h.id().equals("kubetest_tag")).findFirst().orElseThrow().page(); // EF14-2
        same(helper, new Hologram("holo_kubetest_tag", null, new net.minecraft.world.phys.Vec3(0, 2.6, 0), 1f, 0.5f, 0f, -10f, 5f, true, player.getUUID(), Double.POSITIVE_INFINITY, false), tag, "the hologram over the head");
        same(helper, EntityPose.facing(30).withScale(1.2f).asStill(), EntityPoses.read((String) UIStateManager.find("holo_kubetest_tag").get(EntityPoses.key("guide"))), "the pose of the villager");
        // スクリプトが startup_scripts で登録したブロックでできている（EF12-5。blocks.js の 1 ブロック 256 px）
        BlockPos corner = player.blockPosition().offset(-1, 0, -4);
        same(helper, "kubetest:screen", BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(corner).getBlock()).toString(), "the block of the screen");
        same(helper, "768x512", screen.describeSize(), "the size of the page");
        screen.dispatchAction("next", player, new net.minecraft.nbt.CompoundTag());
        same(helper, 2, screen.get("round"), "after a button of the screen");
        run(player, "noworld");
        helper.assertTrue(java.util.Collections.disjoint(HologramRegistry.ids(), List.of("kubetest_sign", "kubetest_tag")) && shownTo(player).isEmpty() && UIStateManager.find("kubetest:round") == null, "left: holograms " + HologramRegistry.ids() + ", pages " + UIStateManager.stateIds());
        PageMenuGameTest.finish(helper, player);
    }

    /** そのまま使えるサンプル（{@code examples/kubejs}。EF11-4）: 掘って買う画面と HUD、アイテムを売る容れ物、ワールドの画面。 */
    @GameTest(template = "empty_floor", batch = "kubejs_example")
    public static void theExampleIsAGame(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        command(player, "quarry");
        UIStateImpl screen = page(player, "quarry:screen"), hud = page(player, "quarry:hud");
        for (int i = 0; i < 12; i++) act(player, screen, "dig", "");
        for (String wrong : new String[] {"miner", "ore", "constructor", ""}) act(player, screen, "buy", wrong); // 足りない物と、売っていない物
        same(helper, "12 12 0", screen.get("ore") + " " + hud.get("ore") + " " + screen.get("perSecond"), "ore after digging");
        act(player, screen, "buy", "pickaxe");
        same(helper, "2 2 2", screen.get("ore") + " " + hud.get("ore") + " " + screen.get("perHit"), "ore after buying");
        helper.assertTrue(screen.getString("blocks").startsWith("0,0,0:minecraft:coal_ore;2,0,1:minecraft:deepslate;"), "the quarry in 3D: " + screen.get("blocks"));

        player.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 6));
        player.getInventory().setItem(10, new ItemStack(Items.DIRT, 6));
        command(player, "quarry cart");
        for (int slot : new int[] {5, 6}) PageMenuGameTest.click(player, slot, 0, ClickType.QUICK_MOVE);
        player.containerMenu.broadcastChanges();
        UIStateImpl cart = page(player, "quarry:cart");
        same(helper, "1200 6", cart.get("worth") + " " + held(player, Items.DIRT), "the worth of the cart");
        act(player, cart, "sell", "");
        same(helper, "1.2K true", hud.get("ore") + " " + player.containerMenu.getSlot(0).getItem().isEmpty(), "ore after selling");
        player.connection.handleContainerClose(new ServerboundContainerClosePacket(player.containerMenu.containerId));

        command(player, "quarry board"); // 管理する人だけ
        helper.assertTrue(UIStateManager.find("quarry_board") == null, "a player without rights placed the board");
        var server = helper.getLevel().getServer();
        server.getPlayerList().op(player.getGameProfile());
        command(player, "quarry board");
        UIStateImpl board = UIStateManager.find("quarry_board");
        helper.assertTrue(board != null, "no board");
        same(helper, player.getGameProfile().getName() + " 1.2K", ((Map<?, ?>) ((List<?>) board.get("rows")).getFirst()).get("name") + " " + ((Map<?, ?>) ((List<?>) board.get("rows")).getFirst()).get("ore"), "the first row");
        server.getPlayerList().deop(player.getGameProfile());
        for (UIStateImpl state : List.of(screen, hud, board)) state.close();
        PageMenuGameTest.finish(helper, player);
    }

    /** 書き間違いは、スクリプトのファイル名と行つきで分かる。失敗する受け手は、サーバーを止めない。 */
    @GameTest(template = "empty_floor", batch = "kubejs_mistakes", timeoutTicks = 200)
    public static void aMistakeIsReportedWithItsLine(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        UIStateImpl mistakes = (UIStateImpl) EnderFrameAPI.get().hud(player, Ui.html("<button onclick='server:make'>").session("kubetest:mistakes"));
        for (String wrong : new String[] {"page", "option", "zoom", "control", "value", "unknown", "noblock", "nosuchblock", "noscreen", "handler"}) act(player, mistakes, "make", wrong);
        act(player, shownTo(player).stream().filter(page -> page != mistakes).findFirst().orElseThrow(), "go", "");
        act(player, mistakes, "make", "menu");
        for (int i = 0; i < 5; i++) player.containerMenu.broadcastChanges();
        mistakes.close();
        PageMenuGameTest.disconnect(player);
        helper.succeedWhen(() -> {
            List<String> lines = lines();
            for (String[] wanted : new String[][] {
                    {"'kubetest shop' is not the name of a page", "page:"}, {"a page has no 'widht'", "option:"}, {"zoom is true when the player may zoom the page, or false, not big", "zoom:"}, {"the elements need a CSS selector", "control:"}, {"the value 'f' is a", "value:"},
                    {"The page 'kubetest:shpo' is not on the server", "unknown:"},
                    {"placeScreen needs a block", "noblock:"}, {"there is no block 'kubetest:scren'. Register one in kubejs/startup_scripts", "nosuchblock:"}, {"'minecraft:stone' is no screen block", "noscreen:"},
                    {"has no onclick=\"server:gone\"", "handler:"},
                    {"Error in page.on('go')", "handler:"}, {"Error in menu.value('broken')", "menu:"}, {"the value 'strange' is a function", "menu:"}}) {
                List<String> found = lines.stream().filter(line -> line.contains(wanted[0])).toList();
                helper.assertTrue(!found.isEmpty(), "not reported: " + wanted[0]);
                helper.assertTrue(found.getFirst().contains("start.js#" + lineOf(wanted[1])), "without its line (" + lineOf(wanted[1]) + "): " + found.getFirst());
                helper.assertTrue(found.size() == 1, found.size() + " times: " + wanted[0]);
            }
        });
    }

    /** {@code /reload} でスクリプトを読み直しても、受け手は 2 重にならない。 */
    @GameTest(template = "empty_floor", batch = "kubejs_reload", timeoutTicks = 1200)
    public static void aReloadDoesNotDoubleTheHandlers(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        UIState log = log();
        UIStateImpl before = shown(helper, player, "box");
        int[] step = {0};
        helper.getLevel().getServer().reloadResources(helper.getLevel().getServer().getPackRepository().getSelectedIds()).thenRunAsync(() -> step[0] = 1, helper.getLevel().getServer());
        helper.succeedWhen(() -> {
            helper.assertTrue(step[0] == 1, "still reading");
            step[0] = 2;
            act(player, before, "make", "2"); // 開いたままのページは、そのまま動く
            same(helper, 2, player.containerMenu.getSlot(2).getItem().getCount(), "a page that stayed open");
            same(helper, 1, log.get("actions"), "the handlers of one action");
            UIStateImpl shop = shown(helper, player, "shop");
            act(player, shop, "buy", "minecraft:bread");
            same(helper, "5 2", shop.get("coins") + " " + log.get("actions"), "after the reload");
            log.close();
            PageMenuGameTest.disconnect(player);
        });
    }

    // ------------------------------------------------------------------ 部品

    /** スクリプトが書き込む記録（{@code start.js}）。 */
    private static UIState log() { return EnderFrameAPI.get().stateOf(Ui.html("<p></p>").session("kubetest:log")); }

    private static void run(ServerPlayer player, String name) { command(player, "kubetest " + name); }

    private static void command(ServerPlayer player, String line) {
        player.level().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), line);
    }

    private static UIStateImpl page(ServerPlayer player, String name) {
        return shownTo(player).stream().filter(state -> state.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no page '" + name + "': " + shownTo(player)));
    }

    /** 見ているページ。入ったときにスクリプトが出す HUD（hud.js の {@code hello}）は除く。 */
    private static List<UIStateImpl> shownTo(ServerPlayer player) {
        return UIStateManager.stateIds().stream().map(UIStateManager::find).filter(state -> state.isViewer(player) && !state.instanceId().startsWith("kubejs_hud_hello")).toList();
    }

    /** {@code name} のコマンドを流し、増えたページを返す。 */
    private static UIStateImpl shown(GameTestHelper helper, ServerPlayer player, String name) {
        run(player, name);
        return shownTo(player).stream().filter(state -> state.name().equals("kubetest:" + name)).findFirst()
                .orElseThrow(() -> new IllegalStateException("the script did not open '" + name + "': " + shownTo(player)));
    }

    private static void act(ServerPlayer player, UIStateImpl page, String action, String value) {
        UiRequests.act(player, UiActionC2SPacket.of(page.instanceId(), "server:" + action, "go", "onclick", value));
    }

    private static int held(ServerPlayer player, Item item) { return player.getInventory().countItem(item); }

    private static List<String> lines() {
        try {
            return Files.readAllLines(LOG, StandardCharsets.ISO_8859_1).stream().filter(line -> line.contains("KubeJS Server")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@code start.js} の中で、{@code start} で始まる行の番号。 */
    private static int lineOf(String start) {
        try {
            List<String> script = Files.readAllLines(Path.of("kubejs/server_scripts/start.js"));
            for (int i = 0; i < script.size(); i++) if (script.get(i).strip().startsWith(start)) return i + 1;
            return -1;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void same(GameTestHelper helper, Object expected, Object actual, String what) {
        helper.assertTrue(expected.equals(actual), what + ": expected " + expected + ", but was " + actual);
    }
}
