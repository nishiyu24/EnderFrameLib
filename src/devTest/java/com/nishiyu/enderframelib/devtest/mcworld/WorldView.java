package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.Scene3D;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1 枚の窓に映すコピーのワールドの全体: Minecraft のスレッドの側（{@link WorldCopy}・{@link Body}・{@link EyeTracker}）と論理の側（{@link WorldScene}）をつなぐ。
 * 画面の土台を知らない（要るのは、ページ（{@link Sheet}）と {@link Scene3D} だけ）。{@link #close} で全て放す。
 */
final class WorldView implements AutoCloseable {
    /** 描画のスレッドで、コピーと仕事作りに 1 フレームで使ってよい時間（ns）。 */
    private static final long BUDGET = 400_000;

    private final Minecraft mc = Minecraft.getInstance();
    private final Sheet sheet;
    private final Executor logic;
    private final Workers workers;
    /** ここからの 4 つは、{@link #freeze} で手放す（null）。 */
    private WorldCopy world;
    private EyeTracker tracker;
    private Things things;
    Body body;
    /** アトラスをコピーしたときの絵の 1 つ（リソースパックを読み直すと実体が替わる）。 */
    private final TextureAtlasSprite mark;
    final int radius;
    /** 論理の側が作る（作り終えるまで null）。 */
    private volatile WorldScene scene;
    private volatile Eye eye;
    /** 映す窓の大きさ（論理の側が毎フレーム測る）。 */
    private volatile Part part;
    private final AtomicBoolean asked = new AtomicBoolean();
    private volatile boolean closed;
    /** 窓として映すときの、カメラの作り手（中の人の目で映すなら null）と、最後に頼んだカメラ。 */
    @Nullable
    private Supplier<Pane> panes;
    @Nullable
    private Pane pane;
    /** 窓の正面の、いつもの見る人。 */
    private Eye seat;
    /** 窓としての姿を、もう集めたか・止めたか。 */
    private boolean posed, frozen;
    private long tick, hostNanos;
    /** 落ちた論理の側の仕事の数。 */
    private volatile int failures;
    @Nullable
    private volatile WorldScene.Counts counts;

    /**
     * @param sheet    映すページ
     * @param viewport 映す {@code <viewport-3d>} の id
     * @param part     その要素が、ページのうちに占める割合
     * @param radius   見える塊の数（本物の「描画距離」）
     */
    WorldView(Body body, Sheet sheet, Supplier<Scene3D> api, String viewport, Part part, int radius) {
        this.sheet = sheet;
        this.logic = task -> sheet.execute(() -> {
            try {
                task.run();
            } catch (RuntimeException | Error e) {
                if (failures++ < 20) McWorld.LOG.error("論理の側の仕事が落ちた", e);
            }
        });
        ClientLevel level = body.world();
        this.body = body;
        this.part = part;
        this.radius = radius;
        TextureAtlas blocks = mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        mark = mark(blocks);
        BlockAtlas atlas = BlockAtlas.capture(blocks);
        SkyImages images = SkyImages.load(mc.getResourceManager());
        FloatPool pool = new FloatPool();
        workers = new Workers(mc.getBlockRenderer(), atlas, pool);
        tracker = new EyeTracker(body, radius);
        things = new Things(atlas);
        body.draw(things, () -> eye = tracker.look(1, 0, part, sheet));
        workers.eye(eye);
        LightBasis basis = new LightBasis(mc.options.gamma().get(), level.dimensionType().ambientLight());
        int minSection = level.getMinSection(), sections = level.getSectionsCount();
        this.logic.execute(() -> {
            if (!closed) scene = new WorldScene(api.get(), viewport, atlas, images, workers, pool, basis, radius, minSection, sections);
        });
        world = new WorldCopy(level, radius, mc.options.biomeBlendRadius().get(), new WorldCopy.Sink() {
            @Override public void build(WorldCopy.Job job) { workers.build(job, scene); }

            @Override
            public void empty(int x, int y, int z, boolean urgent) {
                scene.offer(new WorldScene.Built(x, y, z, SectionMesh.EMPTY, urgent));
            }

            @Override
            public void remove(int x, int z) {
                WorldScene s = scene;
                WorldView.this.logic.execute(() -> { if (!closed) s.remove(x, z); });
            }

            @Override public int room() { return workers.buildRoom(scene); }
        });
    }

    /** 1 刻み（Minecraft のスレッド。20 Hz）。 */
    void tick(Body.Keys keys) {
        long t0 = System.nanoTime();
        tick++;
        body.step(keys);
        if (!body.gone()) tracker.tick();
        hostNanos += System.nanoTime() - t0;
    }

    /** 置き直した後に、目の高さを落ち着かせる。 */
    void settle() { tracker.settle(); }

    // ------------------------------------------------------------------ 窓

    /** ここから、中の人の目でなく、窓 {@code w} として映す。景色が揃ったら {@link #freeze} で止める。 */
    void window(Pane.Window w, Supplier<Pane> from) {
        panes = from;
        pane = from.get(); // 初めの 1 枚から、手を入れない
        world.cut(w.cut());
    }

    /** 止めた姿だけを残し、ワールドのコピー・組み立ての元・中の体を手放す（形は GPU とエンジンが持つ）。この後の {@link #frame} は、カメラだけを動かす。 */
    void freeze() {
        frozen = true;
        workers.close();
        world.close();
        things.close();
        world = null;
        tracker = null;
        things = null;
        body = null;
        logic.execute(() -> { if (!closed && scene != null) scene.still(); });
    }

    boolean posed() { return posed; }

    boolean frozen() { return frozen; }

    @Nullable Pane pane() { return pane; }

    /** 中のワールドの点が映る、ページの場所（CSS px。試し）。 */
    CompletableFuture<double[]> shown(Vec3 at) { return CompletableFuture.supplyAsync(() -> scene.shown(at.x, at.y, at.z), logic); }

    /** 1 フレーム（Minecraft のスレッド）。 */
    void frame(float partial) {
        long t0 = System.nanoTime();
        if (frozen) {
            Pane p = panes.get();
            if (scene != null && !p.equals(pane) && asked.compareAndSet(false, true)) {
                pane = p;
                Eye e = seat;
                logic.execute(() -> {
                    asked.set(false);
                    if (!closed) scene.frame(e, null, p);
                });
            }
            hostNanos += System.nanoTime() - t0;
            return;
        }
        body.frame(partial);
        if (body.gone() && panes == null) return; // 窓なら、体が無くなっても、届いていたワールドで組み立てを続ける
        boolean free = scene != null && asked.compareAndSet(false, true);
        Things.Drawn[] drawn = {null};
        if (!body.gone()) body.draw(things, () -> {
            eye = tracker.look(partial, tick, this.part, sheet);
            if (free) drawn[0] = things.collect(body, eye, partial, radius, pane == null ? null : pane.window().cut());
        });
        posed |= panes != null && drawn[0] != null;
        if (body.gone() && panes == null) return;
        Pane p = panes == null ? null : panes.get();
        Eye e = seat = p == null ? eye : p.window().seat(eye);
        workers.eye(e);
        if (scene != null) world.update(eye.x(), eye.y(), eye.z(), BUDGET);
        if (free) {
            pane = p;
            logic.execute(() -> {
                asked.set(false);
                if (closed) return;
                if (p == null) part = scene.part();
                scene.frame(e, drawn[0], p);
            });
        }
        hostNanos += System.nanoTime() - t0;
    }

    /** 画面を閉じずに作り直しが要るか（リソースパックや次元が替わった）。 */
    boolean stale() { return (body.gone() ? panes == null : body.world() != world.level()) || mark(mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS)) != mark; }

    private static TextureAtlasSprite mark(TextureAtlas atlas) { return atlas.getSprite(MissingTextureAtlasSprite.getLocation()); }

    /** まだ揃っていない物（試しの記録用）。 */
    String left() { return world.left() + (workers.idle() ? "" : "、組み立てのスレッドが動いている") + (scene != null && scene.calm() ? "" : "、画面へ渡し終えていない"); }

    /** 見える範囲を組み終え、場面へ取り込み終えたか（中のワールドから出た後は、届いていた分だけで見る）。 */
    boolean settled() { return scene != null && (body.gone() ? world.done() : world.settled() && things.settled()) && workers.idle() && scene.calm(); }

    /** ここまでに描画のスレッドで使った時間の合計（ns。計測）。 */
    long hostNanos() { return hostNanos; }

    Things things() { return things; }

    int failures() { return failures + workers.failures(); }

    /** 量を数えておく（次の {@link #counts} で読める）。 */
    void count() { logic.execute(() -> { if (!closed && scene != null) counts = scene.counts(); }); }

    @Nullable
    WorldScene.Counts counts() { return counts; }

    Eye eye() { return eye; }

    /** 映す窓の、ページのうちの場所。 */
    Part part() { return part; }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (world != null) {
            workers.close();
            world.close();
            things.close();
        }
        logic.execute(() -> {
            if (scene != null) scene.dispose();
            scene = null;
        });
    }
}
