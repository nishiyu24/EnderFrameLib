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
 * サーバーのページと CSS を見張り、変わったら {@code /reload} を待たずに開いているページへ出す。ゲームのフォルダーに置いたページ（EF11-1）はいつも見て、そこから何も
 * 読んでいなければ何もしない。データパック（EF6-1）を見るのは、開発の起動だけ。
 */
public final class PageWatch {
    /** ファイルを見る間隔（tick）。 */
    private static final int EVERY_TICKS = 20;

    /** 見つけた変化。{@code datapack} は、替わっていれば今のデータパックのページ。 */
    private record Found(boolean placed, @Nullable Map<ResourceLocation, SourcedText> datapack) {
        boolean any() { return placed || datapack != null; }
    }

    private final FolderWatch folder;
    private final boolean datapacks;
    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);

    PageWatch(FolderWatch folder, boolean datapacks) {
        this.folder = folder;
        this.datapacks = datapacks;
    }

    static void start(ServerEvents events) { events.tickEnd(open()::tick); }

    /** ここから後の変化を見る、新しい見張り。 */
    public static PageWatch open() { return new PageWatch(McResourceText.folder().watch(), Loader.development()); }

    private void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY_TICKS != 0 || !looking.isDone() || !datapacks && folder.idle()) return;
        ResourceManager from = server.getResourceManager();
        looking = CompletableFuture.supplyAsync(() -> look(from), Util.ioPool()).thenAcceptAsync(found -> show(server, from, found), server).exceptionally(e -> {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] could not look at the files of the pages", e);
            return null;
        });
    }

    /**
     * 見張りの回を待たずに、今見る（開発のツール。サーバーのスレッドの外から、一度に 1 つ）。変わったページは、次の tick に、見ている人へ送る。サーバーの
     * 見張りも後で同じ変化を見つけるが、同じ本文なので送り直さない。
     *
     * @return 変わったファイルがあったか
     */
    public boolean lookNow(MinecraftServer server) {
        ResourceManager from = server.getResourceManager();
        Found found = look(from);
        if (found.any()) server.executeBlocking(() -> show(server, from, found));
        return found.any();
    }

    /** 変わったかを見ずに、サーバーの全てのページを読み直して、見ている人へ送る（開発のツール）。 */
    public static void readAll(MinecraftServer server) {
        ResourceManager from = server.getResourceManager();
        CompletableFuture.supplyAsync(() -> new Found(true, EnderFrameDataPackManager.readAll(from)), Util.ioPool()).thenAcceptAsync(found -> {
            PageText.forgetAll();
            show(server, from, found);
        }, server).exceptionally(e -> {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] could not read the pages again", e);
            return null;
        });
    }

    /** {@link #tick} の、フォルダーだけを今のスレッドで見る形（試験）。 */
    boolean lookAtFolder() {
        Found found = new Found(!folder.changed().isEmpty(), null);
        show(found);
        return found.any();
    }

    private Found look(ResourceManager from) {
        boolean placed = !folder.changed().isEmpty();
        if (!datapacks) return new Found(placed, null);
        var now = EnderFrameDataPackManager.readAll(from);
        return new Found(placed, EnderFrameDataPackManager.isLoaded(now) && !PageText.linksChanged() ? null : now);
    }

    private static void show(MinecraftServer server, ResourceManager from, Found found) {
        if (server.getResourceManager() == from) show(found);
        else if (found.placed) show(new Found(true, null)); // 見ている間に /reload が済んだ
    }

    private static void show(Found found) {
        if (found.datapack != null) EnderFrameDataPackManager.load(found.datapack);
        else if (found.placed) PageText.forgetAll();
        else return;
        UIStateManager.readPagesAgain();
    }
}
