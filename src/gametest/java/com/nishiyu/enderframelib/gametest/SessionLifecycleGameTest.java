package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.server.Holograms;
import com.nishiyu.enderframelib.server.ServerPayloadHandler;
import com.nishiyu.enderframelib.server.ServerPubSubManager;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;


/** 見終わったページの片付けと、片付けたページ・再起動の後の復帰（EF2-3・EF2-8）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class SessionLifecycleGameTest {

    @GameTest(template = "empty_floor", batch = "saved_hologram", timeoutTicks = 100)
    public static void aCommandHologramComesBackAfterARestart(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        run(server, "ef hologram spawn saved_holo " + at.getX() + " " + at.getY() + " " + at.getZ() + " enderframelib:animation_test");
        run(server, "ef session load saved_tablet enderframelib:animation_test");
        ServerPlayer player = player(helper);

        restart(server);
        UiRequests.request(player, "saved_tablet"); // アイテムに映すページは公開。持っている人のクライアントが、ID で頼む
        UIStateImpl tablet = UIStateManager.find("saved_tablet");
        helper.assertTrue(tablet != null && tablet.isViewer(player), "the page of an item did not come back");
        run(server, "ef session clear saved_tablet");
        player.setServerLevel(server.getLevel(Level.NETHER));
        UiRequests.request(player, "holo_saved_holo");
        helper.assertTrue(!UIStateManager.find("holo_saved_holo").isViewer(player), "a player in another dimension got the page of the hologram");
        player.setServerLevel(helper.getLevel());
        helper.assertTrue(HologramRegistry.ids().contains("saved_holo"), "the hologram was not saved");
        UiRequests.request(player, "holo_saved_holo");
        UIStateImpl page = UIStateManager.find("holo_saved_holo");
        helper.assertTrue(page != null && page.isLoaded() && page.isViewer(player), "the page did not come back");

        run(server, "ef hologram remove saved_holo");
        restart(server);
        helper.assertTrue(HologramRegistry.count() == 0, "a removed hologram came back");
        UiRequests.request(player, "holo_saved_holo");
        helper.assertTrue(UIStateManager.find("holo_saved_holo") == null, "the page of a removed hologram came back");
        finish(helper, player);
    }

    /**
     * エンティティに付いて動くホログラム（EF14-2）: 起動し直しても相手を覚えていて、相手が死ねば、ページごと消える。プレイヤーが死んでも残る（生き返る）。
     */
    @GameTest(template = "empty_floor", batch = "following_hologram", timeoutTicks = 100)
    public static void aHologramGoesWithTheMobItFollows(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = player(helper);
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 2, 1)), other = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 2, 1));
        Hologram tag = Hologram.at("holo_pig_tag", new Vec3(0, 1.5, 0), 1f, 0.5f).asBillboard();
        Holograms.loadOwnPage(server, "pig_tag", ResourceLocation.parse("enderframelib:animation_test"), 320, 160);
        Holograms.spawn(helper.getLevel(), "pig_tag", tag.following(pig));
        Holograms.spawn(helper.getLevel(), "own_tag", tag.following(player));
        restart(server);
        helper.assertTrue(HologramRegistry.all().stream().anyMatch(h -> pig.getUUID().equals(h.page().follows())), "the entity was not saved: " + HologramRegistry.all());

        other.discard();
        Holograms.entityGone(server, player);
        helper.assertTrue(HologramRegistry.ids().containsAll(java.util.Set.of("pig_tag", "own_tag")), "gone too early: " + HologramRegistry.ids());
        pig.discard();
        helper.assertTrue(HologramRegistry.ids().equals(java.util.Set.of("own_tag")), "after the pig: " + HologramRegistry.ids());
        restart(server);
        helper.assertTrue(HologramRegistry.ids().equals(java.util.Set.of("own_tag")), "it came back: " + HologramRegistry.ids());
        Holograms.remove(server, "own_tag");
        finish(helper, player);
    }

    /** {@code docs/COMMAND_GUIDE.html} の 3.6: ページの値を命令で替え、片付ける（EF6-2・EF8-2）。 */
    @GameTest(template = "empty_floor", batch = "state_commands", timeoutTicks = 100)
    public static void commandsChangeTheValuesOfAPage(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = player(helper);
        run(server, "ef open " + player.getGameProfile().getName() + " enderframelib:animation_test 640 360 gametest_values");
        UIStateImpl page = UIStateManager.find("gametest_values");
        helper.assertTrue(page != null && page.isViewer(player), "the page was not opened");

        run(server, "ef state set gametest_values title \"WAVE 1 - START!\"");
        run(server, "ef state set gametest_values hp 450");
        run(server, "ef state set gametest_values danger true");
        helper.assertTrue(page.snapshot().equals(java.util.Map.of("title", "WAVE 1 - START!", "hp", 450, "danger", true)), "values: " + page.snapshot());

        run(server, "ef state set gametest_missing title x");
        helper.assertTrue(UIStateManager.find("gametest_missing") == null, "a command made a UI for an unknown id");

        run(server, "ef state clear gametest_values");
        helper.assertTrue(page.isClosed() && page.viewers().isEmpty() && UIStateManager.find("gametest_values") == null, "the page was not closed for its viewers");
        finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "closed_page", timeoutTicks = 100)
    public static void aClosedPageLeavesNoViewerAndNoSubscription(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        EnderFrameAPI api = EnderFrameAPI.get();
        api.open(player, Ui.html("<p data-channel='gametest:stats' data-bind='n'></p>"));
        api.hud(player, Ui.html("<p>shared</p>").session("gametest:hud"));
        api.hud(player, Ui.html("<p>own</p>"));
        ServerPubSubManager.subscribe(player, "gametest:stats");
        String screen = UiIds.personal("script", player), unnamed = UiIds.personal("custom_hud", player);
        UIStateImpl shared = UIStateManager.find("gametest:hud");
        helper.assertTrue(UIStateManager.find(screen).isViewer(player) && shared.isViewer(player), "nobody views the opened pages");

        // クライアントが送るもの（閉じたページと、使わなくなったチャンネル）
        ServerPayloadHandler.handleStopViewing(new StopViewingC2SPacket(screen, Integer.MAX_VALUE), player);
        ServerPayloadHandler.handleStopViewing(new StopViewingC2SPacket("gametest:hud", Integer.MAX_VALUE), player);
        ServerPayloadHandler.handleStopViewing(new StopViewingC2SPacket(unnamed, Integer.MAX_VALUE), player);
        ServerPayloadHandler.handleSubscribe(new SubscribeC2SPacket("gametest:stats", true), player);
        api.clearHud(player);
        helper.assertTrue(UIStateManager.find(screen) == null, "the player's own page is still there");
        helper.assertTrue(UIStateManager.find(unnamed) == null, "the player's own HUD is still there");
        helper.assertTrue(!shared.isViewer(player) && !shared.isClosed(), "the shared page still has a viewer, or was closed for everyone");
        helper.assertTrue(EnderFrameServerState.describeState().contains(" subscribers=0 "), "left over: " + EnderFrameServerState.describeState());
        shared.close();
        finish(helper, player);
    }

    @GameTest(template = "empty_floor", batch = "watch_dimension", timeoutTicks = 100)
    public static void aHudKeepsItsValuesInAnotherDimension(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        ServerPayloadHandler.handleWatchEntities(new WatchEntitiesC2SPacket(java.util.List.of("Health"), java.util.List.of()), player);
        EnderFrameServerState.onPlayerChangedDimension(player);
        helper.assertTrue(EnderFrameServerState.describeState().contains(" entityWatches=1 "), "the client was not told to ask again: " + EnderFrameServerState.describeState());
        finish(helper, player);
    }

    /** 起動し直した後と同じく、登録簿を空にして始める（ワールドの保存は残る。データパックの読み込みはほかの試験と共有なので触らない）。 */
    private static void restart(MinecraftServer server) {
        UIStateManager.close("holo_saved_holo");
        HologramRegistry.clear();
        EnderFrameServerState.onServerStarted(server);
    }

    private static void run(MinecraftServer server, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, command);
    }

    /** クライアントから届いたパケットの文脈（送った人と、その場で動かす列だけ）。 */
    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer player(GameTestHelper helper) {
        return helper.makeMockServerPlayerInLevel();
    }

    private static void finish(GameTestHelper helper, ServerPlayer player) {
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }
}
