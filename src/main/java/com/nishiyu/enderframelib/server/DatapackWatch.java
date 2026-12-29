package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.server.state.PageText;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.concurrent.CompletableFuture;

/** 開発の起動で、データパックの頁と CSS を見張り、変わったら {@code /reload} を待たずに開いている頁へ出す（EF6-1）。 */
final class DatapackWatch {
    /** ファイルを見る間隔（tick）。 */
    private static final int EVERY_TICKS = 20;

    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);

    private DatapackWatch() {}

    static void startInDevelopment() {
        if (FMLEnvironment.production) return;
        DatapackWatch watch = new DatapackWatch();
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> watch.tick(e.getServer()));
    }

    private void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS != 0 || !looking.isDone()) return;
        ResourceManager from = server.getResourceManager();
        looking = CompletableFuture.supplyAsync(() -> {
            var now = EnderFrameDataPackManager.readAll(from);
            return EnderFrameDataPackManager.isLoaded(now) && !PageText.linksChanged() ? null : now;
        }, Util.ioPool()).thenAcceptAsync(changed -> {
            if (changed == null || server.getResourceManager() != from) return; // 見ている間に /reload が済んだ
            EnderFrameDataPackManager.load(changed);
            UIStateManager.readPagesAgain();
        }, server).exceptionally(e -> {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] could not look at the pages of the datapacks", e);
            return null;
        });
    }
}
