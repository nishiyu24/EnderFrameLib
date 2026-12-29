package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicInteger;

/** 本物の {@code /reload} が、開いている頁を元から読み直させること（EF6-1）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ReloadGameTest {

    @GameTest(template = "empty_floor", batch = "datapack_reload", timeoutTicks = 600)
    public static void reloadReadsTheOpenPagesAgain(GameTestHelper helper) {
        AtomicInteger read = new AtomicInteger();
        // ファイルでないので、開発の起動の見張り（DatapackWatch）は気づかない
        UIStateManager.getOrCreatePage("reload_test").loadFrom(() -> "<p>" + read.incrementAndGet() + "</p>");
        helper.assertTrue(read.get() == 1, "the page was read " + read.get() + " times when it was opened");
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "reload");
        helper.succeedWhen(() -> {
            helper.assertTrue(read.get() == 2, "/reload left the page as it was");
            UIStateManager.close("reload_test");
        });
    }
}
