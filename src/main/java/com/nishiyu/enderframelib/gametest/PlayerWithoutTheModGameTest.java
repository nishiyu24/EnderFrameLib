package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** EnderFrameLib の無いプレイヤーが居ても、サーバーは落ちず、見分けられること（EF10-1）。本物の接続は {@code scripts/join-check.py} が見る。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class PlayerWithoutTheModGameTest {

    @GameTest(template = "empty_floor", batch = "without_the_mod", timeoutTicks = 100)
    public static void aPlayerWithoutTheModSeesNoPage(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel(); // 通信の口を 1 つも知らせていない接続
        EnderFrameAPI api = EnderFrameAPI.get();
        helper.assertTrue(!api.isInstalledFor(player), "a player without the mod counts as having it");
        api.open(player, Ui.html("<p>page</p>").session("without_the_mod"));
        api.hud(player, Ui.html("<p>hud</p>").session("without_the_mod_hud"));
        api.clearHud(player, "without_the_mod_hud");
        helper.assertTrue(!player.hasDisconnected(), "the page disconnected the player");
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        UIStateManager.close("without_the_mod");
        UIStateManager.close("without_the_mod_hud");
        helper.succeed();
    }
}
