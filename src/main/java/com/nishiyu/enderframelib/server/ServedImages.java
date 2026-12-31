package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.network.ImageS2CPacket;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageNames;
import com.nishiyu.enderframelib.resource.ServedFiles;
import com.nishiyu.enderframelib.server.PartTurns.Part;
import com.nishiyu.enderframelib.server.state.UiAccess;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーのフォルダーとデータパックの画像を、ページを見ている人に渡す（EF11-5）。クライアントが、手元に無い画像を 1 切れずつ頼む。ファイルは別のスレッドで読み、
 * 渡す量は {@link PartTurns} が抑える。替わった画像は、全員に知らせる（使っている人が、また頼む）。
 *
 * <p>ページに書いてある名前だけに絞ることはできない（値で決まる名前がある）ので、サーバーのページを見ている人は、フォルダーの画像を名前で頼める。渡すのは画像の名前の
 * ファイルだけ。状態は、サーバーのスレッドだけが触る。</p>
 */
public final class ServedImages {
    /** ファイルが替わったかを見る間隔（tick）。 */
    private static final int WATCH_TICKS = 20;

    private final PartTurns<ServerPlayer> turns = new PartTurns<>();
    private final Set<String> reading = new HashSet<>();
    private @Nullable ServedFiles files;
    /** ファイルを触る仕事。1 つずつ行う。 */
    private CompletableFuture<?> work = CompletableFuture.completedFuture(null);

    public void start(ServerEvents events) {
        events.tickEnd(this::tick);
        events.loggedOut(turns::remove);
        events.datapacksReloaded(() -> datapacksReloaded(Loader.server()));
        events.stopping(this::clear);
        events.stopped(this::clear);
    }

    private ServedFiles files() {
        if (files == null) files = new ServedFiles(McResourceText.folder(), ImageS2CPacket.MAX_IMAGE_BYTES);
        return files;
    }

    /** 画像の 1 切れを頼まれた（回数の上限は {@link ServerPayloadHandler} が先に見る）。渡すことにしたら true。 */
    boolean ask(ServerPlayer player, RequestImageC2SPacket packet) {
        String name = packet.name();
        boolean fits = PageNames.isImage(name) && packet.from() >= 0 && packet.from() % ImageS2CPacket.PART_BYTES == 0;
        if (fits && UiAccess.mayHaveImages(player, packet.instanceId())) return turns.add(player, new Part(name, packet.from()));
        ServerPacketSender.send(player, ImageS2CPacket.none(name, packet.from()));
        return false;
    }

    void tick(MinecraftServer server) {
        if (!turns.isEmpty()) turns.next((player, part) -> give(server, player, part));
        if (server.getTickCount() % WATCH_TICKS == 0 && files != null && !files.isEmpty() && work.isDone()) lookAgain(server, null);
    }

    /** {@code /reload} が済んだ: データパックの画像も見直す。 */
    private void datapacksReloaded(@Nullable MinecraftServer server) {
        if (server != null && files != null && !files.isEmpty()) lookAgain(server, packs(server.getResourceManager()));
    }

    private boolean give(MinecraftServer server, ServerPlayer player, Part part) {
        ServedFiles.Image image = files().known(part.name());
        if (image == null) {
            read(server, part.name());
            return false;
        }
        boolean none = image.isNone() || part.from() >= image.bytes().length;
        ServerPacketSender.send(player, none ? ImageS2CPacket.none(part.name(), part.from()) : ImageS2CPacket.part(part.name(), image.bytes(), image.version(), part.from()));
        return true;
    }

    private void read(MinecraftServer server, String name) {
        if (!reading.add(name)) return;
        ServedFiles from = files();
        ServedFiles.Datapacks packs = packs(server.getResourceManager());
        later(() -> from.read(name, packs), server, image -> reading.remove(name));
    }

    private void lookAgain(MinecraftServer server, ServedFiles.@Nullable Datapacks packs) {
        ServedFiles of = files();
        later(() -> of.changed(packs), server, changed -> {
            for (String name : changed) for (ServerPlayer player : server.getPlayerList().getPlayers()) ServerPacketSender.send(player, ImageS2CPacket.changed(name));
        });
    }

    private <T> void later(java.util.function.Supplier<T> job, MinecraftServer server, java.util.function.Consumer<T> then) {
        work = work.thenApplyAsync(x -> job.get(), Util.ioPool()).thenAcceptAsync(then, server).exceptionally(e -> {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] could not read the images of the pages", e);
            return null;
        });
    }

    private static ServedFiles.Datapacks packs(ResourceManager from) {
        return (ResourceLocation file) -> {
            Resource found = from.getResource(file).orElse(null);
            return found == null ? null : found.open();
        };
    }

    private void clear() {
        turns.clear();
        reading.clear();
        files = null;
    }
}
