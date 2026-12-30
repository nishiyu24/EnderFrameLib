package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.resource.FolderWatch;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.state.PageText;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの頁と CSS を見張り、変わったら {@code /reload} を待たずに開いている頁へ出す。ゲームのフォルダーに置いた頁（EF11-1）はいつも見て、そこから何も
 * 読んでいなければ何もしない。データパック（EF6-1）を見るのは、開発の起動だけ。
 */
final class PageWatch {
    /** ファイルを見る間隔（tick）。 */
    private static final int EVERY_TICKS = 20;

    /** 見つけた変化。{@code datapack} は、替わっていれば今のデータパックの頁。 */
    private record Found(boolean placed, @Nullable Map<ResourceLocation, SourcedText> datapack) {}

    private final FolderWatch folder;
    private final boolean datapacks;
    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);

    PageWatch(FolderWatch folder, boolean datapacks) {
        this.folder = folder;
        this.datapacks = datapacks;
    }

    static void start(ServerEvents events) { events.tickEnd(new PageWatch(McResourceText.folder().watch(), Loader.development())::tick); }

    private void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS != 0 || !looking.isDone() || !datapacks && folder.idle()) return;
        ResourceManager from = server.getResourceManager();
        looking = CompletableFuture.supplyAsync(() -> look(from), Util.ioPool()).thenAcceptAsync(found -> {
            if (server.getResourceManager() == from) show(found);
            else if (found.placed) show(new Found(true, null)); // 見ている間に /reload が済んだ
        }, server).exceptionally(e -> {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] could not look at the files of the pages", e);
            return null;
        });
    }

    /** {@link #tick} の、フォルダーだけを今のスレッドで見る形（試験）。 */
    void lookAtFolder() { show(new Found(!folder.changed().isEmpty(), null)); }

    private Found look(ResourceManager from) {
        boolean placed = !folder.changed().isEmpty();
        if (!datapacks) return new Found(placed, null);
        var now = EnderFrameDataPackManager.readAll(from);
        return new Found(placed, EnderFrameDataPackManager.isLoaded(now) && !PageText.linksChanged() ? null : now);
    }

    private static void show(Found found) {
        if (found.datapack != null) EnderFrameDataPackManager.load(found.datapack);
        else if (found.placed) PageText.forgetAll();
        else return;
        UIStateManager.readPagesAgain();
    }
}
