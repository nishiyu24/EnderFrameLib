package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.HologramRegistry;
import com.nishiyu.enderframelib.server.ServerPayloadHandler;
import com.nishiyu.enderframelib.server.ServerPubSubManager;
import com.nishiyu.enderframelib.server.WebSession;
import com.nishiyu.enderframelib.server.WebSessionManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.lang.reflect.Proxy;
import java.util.concurrent.CompletableFuture;

/** 見終わった頁の片付けと、片付けた頁・再起動の後の復帰（EF2-3・EF2-8）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class SessionLifecycleGameTest {

    @GameTest(template = "empty_floor", batch = "saved_hologram", timeoutTicks = 100)
    public static void aCommandHologramComesBackAfterARestart(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        run(server, "ef hologram spawn saved_holo " + at.getX() + " " + at.getY() + " " + at.getZ() + " enderframelib:showcase");
        ServerPlayer player = player(helper);

        restart(server);
        helper.assertTrue(HologramRegistry.ids().contains("saved_holo"), "the hologram was not saved");
        WebSessionManager.handleSyncRequest(player, "holo_saved_holo");
        WebSession page = WebSessionManager.findStandaloneSession("holo_saved_holo");
        helper.assertTrue(page != null && page.getDocument() != null && page.viewers().contains(player), "the page did not come back");

        run(server, "ef hologram remove saved_holo");
        restart(server);
        helper.assertTrue(HologramRegistry.count() == 0, "a removed hologram came back");
        WebSessionManager.handleSyncRequest(player, "holo_saved_holo");
        helper.assertTrue(WebSessionManager.findStandaloneSession("holo_saved_holo") == null, "the page of a removed hologram came back");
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
        String screen = "script_" + player.getStringUUID(), unnamed = "custom_hud_" + player.getStringUUID();
        WebSession shared = WebSessionManager.findStandaloneSession("gametest:hud");
        helper.assertTrue(WebSessionManager.findStandaloneSession(screen).hasViewers() && shared.hasViewers(), "nobody views the opened pages");

        // クライアントが送るもの（閉じた頁と、使わなくなったチャンネル）
        ServerPayloadHandler.handleWebAction(WebActionC2SPacket.stopViewing(screen, System.nanoTime()), context(player));
        ServerPayloadHandler.handleWebAction(WebActionC2SPacket.stopViewing("gametest:hud", System.nanoTime()), context(player));
        ServerPayloadHandler.handleSubscribe(new SubscribeC2SPacket("gametest:stats", true), context(player));
        api.clearHud(player);
        helper.assertTrue(WebSessionManager.findStandaloneSession(screen) == null, "the player's own page is still there");
        helper.assertTrue(WebSessionManager.findStandaloneSession(unnamed) == null, "the player's own HUD is still there");
        helper.assertTrue(!shared.hasViewers() && !shared.isClosed(), "the shared page still has a viewer, or was closed for everyone");
        helper.assertTrue(EnderFrameServerState.describeState().contains(" subscribers=0 "), "left over: " + EnderFrameServerState.describeState());
        api.closeSession("gametest:hud");
        finish(helper, player);
    }

    /** 起動し直した後と同じく、登録簿を空にして始める（ワールドの保存は残る。データパックの読み込みはほかの試験と共有なので触らない）。 */
    private static void restart(MinecraftServer server) {
        WebSessionManager.removeStandaloneSession("holo_saved_holo");
        HologramRegistry.clear();
        EnderFrameServerState.onServerStarted(server);
    }

    private static void run(MinecraftServer server, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, command);
    }

    /** クライアントから届いたパケットの文脈（送った人と、その場で動かす列だけ）。 */
    private static IPayloadContext context(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[]{IPayloadContext.class}, (proxy, method, args) -> {
            if (method.getName().equals("player")) return player;
            if (method.getName().equals("enqueueWork") && args[0] instanceof Runnable work) {
                work.run();
                return CompletableFuture.completedFuture(null);
            }
            throw new UnsupportedOperationException(method.toString());
        });
    }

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
