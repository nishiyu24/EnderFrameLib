package com.nishiyu.enderframelib.devtest.mcworld;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.jetbrains.annotations.Nullable;

/**
 * クライアントのワールドを見張り、区画のコピーと、組み直す区画の仕事を作る（Minecraft のスレッドだけ）。
 *
 * <p>クライアントには「ブロックが変わった」の公開の知らせが無いので、次の 3 つから拾う。どれも Minecraft の動きを変えない。</p>
 * <ul>
 *   <li>ブロック: 塊の保存の印（{@code LevelChunk#isUnsaved}）。{@code setBlockState} が立て、保存をしないクライアントでは誰も読まず下ろさない。
 *       立った塊だけ、区画の中身の指紋を比べる。</li>
 *   <li>塊の届き直し: {@link ChunkEvent.Load}。</li>
 *   <li>光: 光の層は書き換えられず差し替わるので、実体が替わったかを順に見る。</li>
 * </ul>
 */
final class WorldCopy implements AutoCloseable {
    /** 組み立てる区画 1 つの仕事（不変。別のスレッドが読む）。{@code urgent} は、手元の変化（遠くの地形より先に組む）。 */
    record Job(int x, int y, int z, RegionView region, List<AddSectionGeometryEvent.AdditionalSectionRenderer> extra, Runnable done, boolean urgent) {
        BlockPos corner() { return new BlockPos(x << 4, y << 4, z << 4); }
    }

    /** 作った仕事の届け先（組み立てる側）。 */
    interface Sink {
        void build(Job job);

        /** 何も無い区画（空気だけ）。 */
        void empty(int x, int y, int z, boolean urgent);

        /** 見える範囲から外れた塊の柱。 */
        void remove(int x, int z);

        /** 今、急がない仕事を足してよい数。 */
        int room();
    }

    private static final class Part {
        @Nullable
        SectionCopy copy;
        /** コピーしたときの、ブロックの指紋と光の層の実体。 */
        long print;
        @Nullable
        DataLayer block, sky;
        /** 組み立ててほしい番号と、最後に仕事にした番号。 */
        int wanted = 1, sent;
        boolean busy;
    }

    private static final class Column {
        final int x, z;
        final LevelChunk chunk;
        /** ワールドの下の 1 段から上の 1 段まで。 */
        final Part[] parts;
        /** 塊の中身が変わったかもしれない。 */
        boolean touched;
        boolean lit;
        /** 仕事にしていない区画があるかもしれない。 */
        boolean waits = true;

        Column(LevelChunk chunk) {
            this.chunk = chunk;
            this.x = chunk.getPos().x;
            this.z = chunk.getPos().z;
            this.parts = new Part[chunk.getSectionsCount() + 2];
            for (int i = 0; i < parts.length; i++) parts[i] = new Part();
        }
    }

    /** 1 フレームに見回る柱の割合の逆数。 */
    private static final int SLICES = 8;
    /** 手元の柱の数（目のある柱と周りの 8 本。{@link #offsets} の初め）。手が届くブロックは必ずこの中にある。 */
    private static final int NEAR = 9;

    private final ClientLevel level;
    private final int radius;
    private final Sink sink;
    private final RegionView.Rules rules;
    private final Long2ObjectOpenHashMap<Column> columns = new Long2ObjectOpenHashMap<>();
    /** 中心からの距離の順の、見える範囲の柱の位置。 */
    private final List<int[]> offsets = new ArrayList<>();
    /** 組み立て終えた区画（別のスレッドが入れる）。 */
    private final ConcurrentLinkedQueue<Part> done = new ConcurrentLinkedQueue<>();
    private final FriendlyByteBuf scratch = new FriendlyByteBuf(Unpooled.buffer(16384));
    private final Listening<ChunkEvent.Load> loads;
    private final Rounds rounds = new Rounds();
    private int centerX = Integer.MIN_VALUE, centerZ;
    private boolean pending = true;
    /** 窓の面（窓として映さないなら null）。 */
    @Nullable
    private Cut cut;

    WorldCopy(ClientLevel level, int radius, int blend, Sink sink) {
        this.level = level;
        this.radius = radius;
        this.sink = sink;
        this.rules = RegionView.Rules.of(level, blend);
        for (int z = -radius - 1; z <= radius + 1; z++) for (int x = -radius - 1; x <= radius + 1; x++) {
            if (ChunkTrackingView.isWithinDistance(0, 0, radius, x, z, true)) offsets.add(new int[] {x, z});
        }
        offsets.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
        this.loads = new Listening<>(NeoForge.EVENT_BUS, ChunkEvent.Load.class, this::loaded);
    }

    ClientLevel level() { return level; }

    @Override
    public void close() {
        loads.close();
        columns.clear();
        scratch.release();
    }

    private void loaded(ChunkEvent.Load e) {
        if (e.getLevel() != level) return;
        Column c = columns.get(e.getChunk().getPos().toLong());
        if (c != null) c.touched = true;
    }

    /**
     * 1 フレーム分の見回り。変化をコピーへ取り込み、近い区画から仕事にする。
     *
     * <p>手元の柱は、時間が無くても毎フレーム見て、変わった区画を急ぐ仕事にする（壊した・置いたブロックが遅れて見えないように。EF9-11）。</p>
     *
     * @param budget 残りに使ってよい時間（ns）。余りは次のフレームに回す
     */
    void update(double eyeX, double eyeY, double eyeZ, long budget) {
        long now = System.nanoTime(), until = now + budget;
        for (Part p; (p = done.poll()) != null; ) p.busy = false;
        int cx = SectionPos.blockToSectionCoord(eyeX), cz = SectionPos.blockToSectionCoord(eyeZ);
        if (cx != centerX || cz != centerZ) {
            centerX = cx;
            centerZ = cz;
            pending = true;
            columns.values().removeIf(c -> {
                if (ChunkTrackingView.isWithinDistance(cx, cz, radius, c.x, c.z, true)) return false;
                sink.remove(c.x, c.z);
                return true;
            });
        }
        // 見回りは時間の半分まで。残りで必ず、待っている区画を仕事にする
        rounds.go(NEAR, offsets.size(), offsets.size() / SLICES + 1, now + budget / 2, i -> watch(cx + offsets.get(i)[0], cz + offsets.get(i)[1]));
        if (pending) schedule(eyeX, eyeY, eyeZ, until);
    }

    // ------------------------------------------------------------------ 変化を拾う

    private void watch(int x, int z) {
        long key = ChunkPos.asLong(x, z);
        LevelChunk now = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
        Column c = columns.get(key);
        if (c != null && c.chunk != now) {
            columns.remove(key);
            sink.remove(x, z);
            c = null;
        }
        if (now == null) return;
        if (c == null) {
            columns.put(key, c = new Column(now));
            now.setUnsaved(false);
            pending = true;
        }
        if (!c.lit) {
            c.lit = level.getLightEngine().lightOnInSection(SectionPos.of(x, now.getMinSection(), z));
            pending |= c.lit;
        }
        if (now.isUnsaved()) {
            now.setUnsaved(false);
            c.touched = true;
        }
        boolean blocks = c.touched;
        c.touched = false;
        for (int i = 0; i < c.parts.length; i++) if (c.parts[i].copy != null) refresh(c, i, blocks);
    }

    /** コピーと今のワールドを比べ、違えばコピーし直して、影響の届く区画を組み直しに回す。 */
    private void refresh(Column c, int i, boolean blocks) {
        Part p = c.parts[i];
        int y = c.chunk.getMinSection() - 1 + i;
        boolean sameBlocks = !blocks || print(c.chunk, i) == p.print;
        SectionPos at = SectionPos.of(c.x, y, c.z);
        if (sameBlocks && layer(LightLayer.SKY, at) == p.sky && layer(LightLayer.BLOCK, at) == p.block) return;
        SectionCopy before = p.copy;
        copy(c, i, sameBlocks);
        int touched = p.copy.affected(before);
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if ((touched >> SectionCopy.bit(dx, dy, dz) & 1) == 0) continue;
            Column n = columns.get(ChunkPos.asLong(c.x + dx, c.z + dz));
            if (n == null || i + dy < 0 || i + dy >= n.parts.length) continue;
            n.parts[i + dy].wanted++;
            n.waits = true;
            pending = true;
        }
    }

    @Nullable
    private DataLayer layer(LightLayer type, SectionPos at) { return level.getLightEngine().getLayerListener(type).getDataLayerData(at); }

    private void copy(Column c, int i, boolean sameBlocks) {
        Part p = c.parts[i];
        int y = c.chunk.getMinSection() - 1 + i;
        SectionPos at = SectionPos.of(c.x, y, c.z);
        p.block = layer(LightLayer.BLOCK, at);
        p.sky = layer(LightLayer.SKY, at);
        p.copy = SectionCopy.of(level, c.chunk, y, p.copy, sameBlocks);
        if (!sameBlocks) p.print = print(c.chunk, i);
    }

    /** 区画のブロックの並びの指紋。 */
    private long print(LevelChunk chunk, int i) {
        if (i == 0 || i > chunk.getSectionsCount()) return 0;
        scratch.clear();
        chunk.getSection(i - 1).getStates().write(scratch);
        long h = 0x243F6A8885A308D3L;
        while (scratch.readableBytes() >= 8) h = Long.rotateLeft((h ^ scratch.readLong()) * 0x9E3779B97F4A7C15L, 31);
        while (scratch.isReadable()) h = (h ^ scratch.readByte()) * 0x9E3779B97F4A7C15L;
        return h;
    }

    // ------------------------------------------------------------------ 仕事にする

    /** 周りの柱が全て届き、光も届いた柱か（端の区画の面と陰が、後から変わらない）。 */
    private boolean ready(Column c) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Column n = columns.get(ChunkPos.asLong(c.x + dx, c.z + dz));
            if (n == null || !n.lit) return false;
        }
        return true;
    }

    private void schedule(double eyeX, double eyeY, double eyeZ, long until) {
        int eye = SectionPos.blockToSectionCoord(eyeY);
        boolean left = false;
        for (int n = 0; n < offsets.size(); n++) {
            int[] o = offsets.get(n);
            Column c = columns.get(ChunkPos.asLong(centerX + o[0], centerZ + o[1]));
            if (c == null || !c.waits || !ChunkTrackingView.isInViewDistance(centerX, centerZ, radius, c.x, c.z)) continue;
            if (!ready(c)) continue; // 届いたら watch が知らせる
            int at = Math.clamp(eye - c.chunk.getMinSection() + 1, 1, c.parts.length - 2);
            boolean busy = false;
            for (int k = 0; k < 2 * c.parts.length; k++) { // 目の高さから上下へ
                int i = at + ((k & 1) == 0 ? k >> 1 : -(k + 1 >> 1));
                if (i < 1 || i >= c.parts.length - 1) continue;
                Part p = c.parts[i];
                if (p.wanted == p.sent) continue;
                if (p.busy) {
                    busy = true;
                    continue;
                }
                boolean urgent = n < NEAR && p.sent != 0; // 1 度組んだ手元の区画が変わった
                if (!urgent && (sink.room() <= 0 || System.nanoTime() > until)) {
                    if (n >= NEAR) return;
                    busy = true; // 手元の残りの柱に、急ぐものがあるかもしれない
                    continue;
                }
                send(c, i, urgent);
            }
            c.waits = busy;
            left |= busy;
        }
        pending = left;
    }

    private void send(Column c, int i, boolean urgent) {
        Part p = c.parts[i];
        p.sent = p.wanted;
        if (cut != null && cut.frontSection(c.x, c.z)) {
            sink.empty(c.x, c.chunk.getMinSection() - 1 + i, c.z, urgent);
            return;
        }
        if (p.copy == null) copy(c, i, false);
        int y = c.chunk.getMinSection() - 1 + i;
        BlockPos corner = new BlockPos(c.x << 4, y << 4, c.z << 4);
        var extra = List.copyOf(ClientHooks.gatherAdditionalRenderers(corner, level));
        if (p.copy.isAir() && extra.isEmpty()) {
            sink.empty(c.x, y, c.z, urgent);
            return;
        }
        SectionCopy[] around = new SectionCopy[27];
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Column n = columns.get(ChunkPos.asLong(c.x + dx, c.z + dz));
            for (int dy = -1; dy <= 1; dy++) {
                Part q = n.parts[i + dy];
                if (q.copy == null) copy(n, i + dy, false);
                around[SectionCopy.bit(dx, dy, dz)] = q.copy;
            }
        }
        var manager = level.getModelDataManager();
        var data = manager.snapshotSectionRegion(c.x - 1, y - 1, c.z - 1, c.x + 1, y + 1, c.z + 1);
        p.busy = true;
        sink.build(new Job(c.x, y, c.z, new RegionView(rules, around, c.x, y, c.z, data, cut), extra, () -> done.add(p), urgent));
    }

    /** 窓より手前のブロックを無いものとし、切り口の区画を組み直す。 */
    void cut(Cut by) {
        cut = by;
        for (Column c : columns.values()) {
            if (!by.touches(c.x, c.z)) continue;
            for (int i = 1; i < c.parts.length - 1; i++) c.parts[i].wanted++;
            c.waits = true;
        }
        pending = true;
    }

    /** 見える範囲に、まだ仕事にしていない区画があるか（計測が読み込みの終わりを待つ）。 */
    boolean settled() {
        return columns.size() >= offsets.size() && done();
    }

    /** 届いている分は、仕事にし終えたか。 */
    boolean done() {
        if (pending) return false;
        for (Column c : columns.values()) for (Part p : c.parts) if (p.busy) return false;
        return true;
    }

    int columns() { return columns.size(); }

    /** まだ揃っていない物（試しの記録用）。 */
    String left() {
        int busy = 0, waits = 0, unready = 0;
        List<String> missing = new ArrayList<>();
        for (int[] o : offsets) {
            int x = centerX + o[0], z = centerZ + o[1];
            Column c = columns.get(ChunkPos.asLong(x, z));
            if (c == null) {
                if (missing.size() < 6) missing.add(o[0] + "," + o[1]);
                continue;
            }
            for (Part p : c.parts) {
                if (p.busy) busy++;
                if (p.wanted != p.sent) waits++;
            }
            if (!ready(c)) unready++;
        }
        return "塊 " + columns.size() + "/" + offsets.size() + "（無い所 " + missing + "）、周りが揃わない塊 " + unready + "、組み立て中 " + busy + "、待ち " + waits + (pending ? "、見回りが残る" : "");
    }
}
