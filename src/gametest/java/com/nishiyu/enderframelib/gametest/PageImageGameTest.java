package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.network.ImageS2CPacket;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.ServedImages;
import com.nishiyu.enderframelib.server.ServerPayloadHandler;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** サーバーのページの画像を、だれに渡すか（EF11-5）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class PageImageGameTest {
    private static final String PAGE = "gametest_images", LOGO = "pages:logo.png";

    @GameTest(template = "empty_floor", batch = "page_images", timeoutTicks = 100)
    public static void onlyAViewerMayAskForAnImage(GameTestHelper helper) {
        ServerPlayer viewer = PageMenuGameTest.player(helper), other = PageMenuGameTest.player(helper);
        ServedImages images = new ServedImages();
        EnderFrameAPI.get().open(viewer, Ui.html("<img src='" + LOGO + "'>").session(PAGE));
        helper.assertTrue(ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket(PAGE, LOGO, ImageS2CPacket.PART_BYTES), viewer), "a viewer was refused");
        helper.assertTrue(!ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket(PAGE, LOGO, 0), other), "a player who does not see the page got an image");
        helper.assertTrue(!ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket("gametest_unknown", LOGO, 0), viewer), "an unknown page got an image");
        for (String name : new String[] {"pages:shop.html", "pages:rules.txt", "server.properties", ""}) {
            helper.assertTrue(!ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket(PAGE, name, 0), viewer), name + " is not an image");
        }
        for (int from : new int[] {-ImageS2CPacket.PART_BYTES, 1}) {
            helper.assertTrue(!ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket(PAGE, LOGO, from), viewer), "a part from " + from);
        }
        EnderFrameAPI.get().findState(PAGE).close();
        helper.assertTrue(!ServerPayloadHandler.handleRequestImage(images, new RequestImageC2SPacket(PAGE, LOGO, 0), viewer), "a closed page got an image");
        for (ServerPlayer player : new ServerPlayer[] {viewer, other}) {
            EnderFrameServerState.onPlayerLogout(player);
            player.connection.disconnect(Component.literal("gametest done"));
        }
        helper.succeed();
    }
}
