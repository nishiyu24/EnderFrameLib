package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import com.nishiyu.enderframelib.devtest.mcworld.ServerParts.Tables;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.util.datafix.DataFixTypes;
import org.jetbrains.annotations.Nullable;

/**
 * 中のワールドにいる人の名札と記録（持ち物と場所・進捗・統計）、サーバーの「誰がいるか」の表の入れ替え（サーバーのスレッドだけ）。
 *
 * <p>コピーで開いたワールドでは、中の人は、そのワールドを遊んでいた人の UUID を使う（手なずけた動物・進捗・統計は UUID でつながっている）。1 人遊びでは外の人と同じ
 * UUID になるので、中の処理の間は、UUID で引く表も中の人だけの物に替える（{@link #swap}）。名前は、どのワールドでも外の人と違う（{@link Tunnel#inner}）。</p>
 */
final class Records {
    private final MinecraftServer server;
    private final PlayerList list;
    private final WorldFile file;
    /** サーバーの一覧と表の実体。 */
    private final List<ServerPlayer> roster;
    private final Tables live;
    /** 入れ替えていない間の中の人の分と、入れ替えている間の外の人の分。 */
    private final Tables mine = new Tables(), theirs = new Tables();
    private List<ServerPlayer> outer = List.of();
    private boolean swapped;

    Records(MinecraftServer server, WorldFile file) {
        this.server = server;
        this.file = file;
        list = server.getPlayerList();
        roster = ServerParts.roster(list);
        live = ServerParts.tables(list);
    }

    // ------------------------------------------------------------------ サーバーの表

    /** サーバーの一覧と表を、中の {@code people} だけにする。 */
    void swap(List<ServerPlayer> people) {
        outer = List.copyOf(roster);
        theirs.fill(live);
        live.fill(mine);
        roster.clear();
        for (ServerPlayer p : people) list(p);
        swapped = true;
    }

    /** 中の処理の間に入った人を足す。 */
    void list(ServerPlayer p) {
        roster.add(p);
        live.people().put(p.getUUID(), p);
    }

    /** 外の人だけに戻す。その間に接続が切れた人は、もう載せない。 */
    void restore() {
        mine.fill(live);
        mine.people().clear();
        live.fill(theirs);
        roster.clear();
        for (ServerPlayer p : outer) {
            if (!p.hasDisconnected()) roster.add(p);
            else if (live.people().get(p.getUUID()) == p) live.remove(p.getUUID());
        }
        outer = List.of();
        swapped = false;
    }

    /** 外の人（中の処理の間でも。いなければ null）。 */
    @Nullable ServerPlayer outer(UUID id) { return (swapped ? theirs : live).people().get(id); }

    private Tables tables() { return swapped ? live : mine; }

    // ------------------------------------------------------------------ 名札

    /** 1 人遊びの持ち主として、{@code level.dat} の {@code Player} を使う人か（Minecraft と同じ決め方）。 */
    private boolean host(ServerPlayer outer) { return file.host != null && server.isSingleplayerOwner(outer.getGameProfile()); }

    GameProfile name(ServerPlayer outer) {
        GameProfile usual = Tunnel.inner(outer.getGameProfile());
        if (!file.copied) return usual;
        if (!host(outer)) return Tunnel.inner(outer.getGameProfile(), outer.getUUID(), usual.getName());
        if (!file.host.hasUUID("UUID")) file.host.putUUID("UUID", outer.getUUID());
        return Tunnel.inner(outer.getGameProfile(), file.host.getUUID("UUID"), usual.getName());
    }

    // ------------------------------------------------------------------ 読み書き（中のワールドのフォルダーの中だけ）

    private Path path(String folder, UUID id, String end) { return file.folder.resolve(folder).resolve(id + end); }

    /** {@code id} の進捗と統計を読んでおく（中の処理の間。{@code ServerPlayer} は、無ければ外のワールドのフォルダーから読む）。 */
    void prepare(UUID id) {
        live.stats().put(id, new ServerStatsCounter(server, path("stats", id, ".json").toFile()));
        live.advancements().put(id, new PlayerAdvancements(server.getFixerUpper(), list, server.getAdvancements(), path("advancements", id, ".json"), null)); // 持ち主は、ServerPlayer が作られるときに決まる
    }

    /** 出た人の進捗と統計を捨てる。 */
    void forget(UUID id) {
        PlayerAdvancements a = tables().advancements().get(id);
        if (a != null) a.stopListening();
        tables().remove(id);
    }

    /** {@code outer} の中の人 {@code p} の記録を読み込む。初めて入る人なら null。読めないファイルは上書きせず、入らせない。 */
    @Nullable
    CompoundTag load(ServerPlayer outer, ServerPlayer p) {
        UUID id = p.getUUID();
        CompoundTag t = host(outer) ? file.host : saved(path("playerdata", id, ".dat"));
        if (t == null) return null;
        p.load(t);
        p.setUUID(id);
        return t;
    }

    @Nullable
    private CompoundTag saved(Path from) {
        if (!Files.isRegularFile(from)) return null;
        try {
            CompoundTag t = OldName.fix(NbtIo.readCompressed(from, NbtAccounter.unlimitedHeap()));
            return DataFixTypes.PLAYER.updateToCurrentVersion(server.getFixerUpper(), t, NbtUtils.getDataVersion(t, -1));
        } catch (IOException e) {
            throw new IllegalStateException(from + " を読めません", e);
        }
    }

    /** 記録を書く。{@code level.dat} の {@code Player} の人なら true（{@code level.dat} も書かないと、次に開いたとき前の持ち物に戻る）。 */
    boolean write(ServerPlayer p) {
        CompoundTag t = p.saveWithoutId(new CompoundTag());
        WorldFile.write(t, path("playerdata", p.getUUID(), ".dat"));
        p.getStats().save();
        p.getAdvancements().save();
        if (file.host == null || !file.host.hasUUID("UUID") || !file.host.getUUID("UUID").equals(p.getUUID())) return false;
        file.host = t;
        return true;
    }

    /** {@code /reload} の後。Minecraft は表に載っている人の分だけを読み直すので、中の人の分はここでする（同じく、書いてから読む）。 */
    void reload() {
        for (PlayerAdvancements a : mine.advancements().values()) {
            a.save();
            a.reload(server.getAdvancements());
        }
    }
}
