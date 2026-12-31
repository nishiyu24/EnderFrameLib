package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.devtest.mcworld.InnerWorld.Seat;
import com.nishiyu.enderframelib.devtest.mcworld.Tunnel.Pick;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * 中のワールドに入るのを待っている人（サーバーのスレッドだけ）。いつもの中のワールドには、すぐ入れる。ほかのワールドは、棚（{@link Shelf}）と照らし、{@code level.dat} を見て、
 * まだコピーしていなければコピーしてから入れる。ファイルを読み書きする仕事は別のスレッドでするので、外のワールドの刻みは止まらない。
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class Visits {
    private static final String UNLISTED = "一覧に無いワールドです", OTHERS = "ほかの人が、別の中のワールドで遊んでいます", COPYING = "ほかの人がワールドをコピーしています", BUSY = "ほかのワールドを片付けています";
    /** コピーしている割合を知らせる間（刻み）。 */
    private static final int EVERY = 5;

    /**
     * 別のスレッドで見てきたこと。
     *
     * @param from    コピーする元（今あるコピーの続きを開くなら null）
     * @param asks    開く前に確かめること
     * @param refusal 開けない理由（開ければ null）
     */
    private record Found(@Nullable Path from, Path to, List<String> asks, @Nullable String refusal) { }

    private static final class Visit {
        @Nullable
        final Seat seat;
        final Pick pick;
        final CompletableFuture<Found> found;
        @Nullable
        Copying copying;
        /** 開くフォルダー（まだ決まらなければ null）。 */
        @Nullable
        Path folder;
        String said = "";

        Visit(@Nullable Seat seat, Pick pick, CompletableFuture<Found> found) {
            this.seat = seat;
            this.pick = pick;
            this.found = found;
        }
    }

    private static final Map<UUID, Visit> WAITING = new LinkedHashMap<>();
    /** 一覧を作っている相手。1 人に 1 つずつにする。 */
    private static final Set<UUID> LOOKING = new HashSet<>();
    /** コピーする仕事は、サーバーで 1 つずつ。やめた物も、片付くまで残る。 */
    @Nullable
    private static Copying copying;

    private Visits() {}

    // ------------------------------------------------------------------ 一覧

    /** 一覧を送る。入る権限の無い人には、空の一覧を送る（ワールドの名前を見せない。入ろうとすれば、理由を付けて断る）。 */
    static void look(ServerPlayer outer) {
        if (outer.connection instanceof GuestLink) return;
        MinecraftServer server = outer.server;
        UUID id = outer.getUUID();
        if (!InnerWorld.allowed(outer)) {
            PacketDistributor.sendToPlayer(outer, new Tunnel.Worlds(List.of()));
            return;
        }
        if (!LOOKING.add(id)) return;
        CompletableFuture.supplyAsync(() -> {
            try {
                return Shelf.rows(server);
            } catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger(McWorld.NAMESPACE).error("ワールドの一覧を作れない", e);
                return List.<Shelf.Row>of();
            }
        }, Errands::run).thenAcceptAsync(rows -> {
            LOOKING.remove(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) PacketDistributor.sendToPlayer(p, new Tunnel.Worlds(rows));
        }, server);
    }

    // ------------------------------------------------------------------ 入る

    /** {@code outer} を {@code pick} のワールドに入れる。すぐには入れられなければ、待たせる。 */
    static void ask(ServerPlayer outer, @Nullable Seat seat, Pick pick) {
        MinecraftServer server = outer.server;
        Visit v;
        if (pick.usual()) {
            v = new Visit(seat, pick, CompletableFuture.completedFuture(null));
            v.folder = InnerWorld.folder(server);
        } else {
            Path opened = InnerWorld.opened();
            v = new Visit(seat, pick, CompletableFuture.supplyAsync(() -> find(server, pick, opened), Errands::run));
        }
        WAITING.put(outer.getUUID(), v);
        step(outer, v);
    }

    /** 棚と照らし、{@code level.dat} を見る（別のスレッド）。 */
    private static Found find(MinecraftServer server, Pick pick, @Nullable Path opened) {
        try {
            Path from = Shelf.find(server, pick.world());
            if (from == null) return new Found(null, Shelf.copies(server), List.of(), UNLISTED);
            Path to = Shelf.copies(server).resolve(from.getFileName().toString());
            boolean copied = Files.isRegularFile(to.resolve(WorldFile.NAME)), again = copied && !pick.fresh();
            List<String> asks = new ArrayList<>();
            if (copied && pick.fresh()) asks.add("今のコピーで遊んだ分は消えます");
            Shelf.Look look = again && to.equals(opened) ? null : Shelf.look(again ? to : from, server); // 今開いているコピーは、鍵がかかっている
            if (look != null && look.older()) asks.add(look.version() + " で保存したワールドです。開くと今の版に変わり、そのコピーは元の版に戻せません（元のワールドは変わりません）");
            return new Found(again ? null : from, to, asks, look == null ? null : look.refusal());
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).error("ワールドを調べられない", e);
            return new Found(null, Shelf.copies(server), List.of(), "ワールドを調べられません（ログを見てください）");
        }
    }

    /** 待っている {@code outer} を、進められる所まで進める。 */
    private static void step(ServerPlayer outer, Visit v) {
        String why = InnerWorld.barred(outer, v.seat);
        if (why == null && v.folder == null) why = prepare(outer, v);
        if (why == null && v.folder != null) why = arrive(outer, v);
        if (why == null) return;
        forget(outer.getUUID());
        InnerWorld.refuse(outer, why);
    }

    /** コピーを用意する。入れられない理由（まだ分からなければ null）を返す。 */
    @Nullable
    private static String prepare(ServerPlayer outer, Visit v) {
        if (!v.found.isDone()) return null;
        Found f = v.found.join();
        if (f.refusal != null) return f.refusal;
        if (!f.asks.isEmpty() && !v.pick.agreed()) {
            WAITING.remove(outer.getUUID()); // 答えは、新しい頼みとして来る
            PacketDistributor.sendToPlayer(outer, new Tunnel.Say(String.join("。", f.asks) + "。続けますか？", true));
            return null;
        }
        if (f.from == null) {
            v.folder = f.to;
            return null;
        }
        if (v.copying == null) {
            if (f.to.equals(InnerWorld.opened()) && InnerWorld.busy()) return OTHERS;
            if (copying != null && !copying.done()) {
                if (!copying.cancelled()) return COPYING;
                say(outer, v, BUSY);
                return null;
            }
            v.copying = copying = Copying.start(f.from, f.to, Shelf.work(outer.server));
        }
        if (!v.copying.done()) {
            if (v.said.isEmpty() || outer.server.getTickCount() % EVERY == 0) say(outer, v, v.copying.text());
            return null;
        }
        if (v.copying.bad() != null) return v.copying.bad();
        if (f.to.equals(InnerWorld.opened())) { // コピーしている間に、前のコピーへ誰かが入ったか、まだ閉じ切っていない
            if (InnerWorld.busy()) return OTHERS;
            say(outer, v, BUSY);
            return null;
        }
        try {
            v.copying.finish();
        } catch (IOException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).error("コピーを置けない: {}", f.to, e);
            return "コピーを置けません（ログを見てください）";
        }
        v.copying = copying = null;
        v.folder = f.to;
        return null;
    }

    /** 開くワールドが決まった。別のワールドが開いていれば、閉じ切るのを待つ。 */
    @Nullable
    private static String arrive(ServerPlayer outer, Visit v) {
        Path opened = InnerWorld.opened();
        if (opened != null && !opened.equals(v.folder)) {
            if (InnerWorld.busy()) return OTHERS;
            say(outer, v, BUSY);
            return null;
        }
        WAITING.remove(outer.getUUID());
        InnerWorld.admit(outer, v.seat, v.folder);
        return null;
    }

    private static void say(ServerPlayer outer, Visit v, String text) {
        if (v.said.equals(text)) return;
        v.said = text;
        PacketDistributor.sendToPlayer(outer, new Tunnel.Say(text, false));
    }

    /** 待つのをやめる（コピーしている途中なら、コピー途中の物を消す）。 */
    static void forget(UUID outer) {
        Visit v = WAITING.remove(outer);
        if (v != null && v.copying != null) v.copying.cancel();
    }

    static boolean waiting(UUID outer) { return WAITING.containsKey(outer); }

    // ------------------------------------------------------------------ 催し

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post e) {
        for (UUID id : List.copyOf(WAITING.keySet())) {
            ServerPlayer outer = e.getServer().getPlayerList().getPlayer(id);
            Visit v = WAITING.get(id);
            if (outer == null) forget(id);
            else if (v != null) step(outer, v);
        }
    }

    @SubscribeEvent static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { forget(e.getEntity().getUUID()); }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent e) {
        for (UUID id : List.copyOf(WAITING.keySet())) forget(id);
        LOOKING.clear();
    }
}
