package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;

/** 形を組む別のスレッド。仕事には写しだけを渡し、終わった結果は {@link WorldScene#offer} へ入れる。 */
final class Workers implements AutoCloseable {
    /** 同時に頼む組み立ての数と、見え方の当て直しの数（取り込みを待つ結果を含む）、取り込みを待つ区画の数の上限。 */
    private static final int BUILDS = 48, FILLS = 16, WAITING = 256;

    private final BlockRenderDispatcher blocks;
    private final BlockAtlas atlas;
    private final MeshFiller filler;
    private final ExecutorService threads;
    private final AtomicInteger building = new AtomicInteger(), filling = new AtomicInteger(), failures = new AtomicInteger();
    private volatile LightBasis.Bake bake;
    private volatile Eye eye;
    private volatile boolean closed;

    Workers(BlockRenderDispatcher blocks, BlockAtlas atlas, FloatPool pool) {
        this.blocks = blocks;
        this.atlas = atlas;
        this.filler = new MeshFiller(atlas, pool);
        threads = Executors.newFixedThreadPool(Math.clamp(Runtime.getRuntime().availableProcessors() / 3, 1, 4), r -> {
            Thread t = new Thread(r, "mcworld-build");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    @Override
    public void close() {
        closed = true;
        threads.shutdownNow();
    }

    void eye(Eye eye) { this.eye = eye; }

    LightBasis.Bake bake() { return bake; }

    void bake(LightBasis.Bake bake) { this.bake = bake; }

    int buildRoom(WorldScene scene) { return bake == null || scene.built() > WAITING ? 0 : BUILDS - building.get(); }

    int fillRoom(int waiting) { return FILLS - waiting - filling.get(); }

    int failures() { return failures.get(); }

    boolean idle() { return building.get() == 0 && filling.get() == 0; }

    void build(WorldCopy.Job job, WorldScene to) {
        building.incrementAndGet();
        run(building, job.done(), () -> to.offer(new WorldScene.Built(job.x(), job.y(), job.z(), SectionBuilder.build(blocks, atlas, job.region(), job.corner(), job.extra()))),
                () -> "区画 " + job.x() + ", " + job.y() + ", " + job.z() + " を組めない");
    }

    void fill(Region.Fill job, WorldScene to) {
        filling.incrementAndGet();
        run(filling, () -> { }, () -> to.offer(fill(job)), () -> "まとまり " + job.region().x + ", " + job.region().y + ", " + job.region().z + " の見え方を当てられない");
    }

    private void run(AtomicInteger count, Runnable done, Runnable work, java.util.function.Supplier<String> failed) {
        try {
            threads.execute(() -> {
                try {
                    if (!closed) work.run();
                } catch (RuntimeException | Error e) {
                    if (failures.getAndIncrement() < 20) McWorld.LOG.error(failed.get(), e);
                } finally {
                    done.run();
                    count.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) { // 閉じた後
            count.decrementAndGet();
        }
    }

    private Region.Filled fill(Region.Fill job) {
        Eye e = eye;
        LightBasis.Bake b = bake;
        Region r = job.region();
        MeshFiller.Look look = new MeshFiller.Look(e.x() - r.x * r.blocks, e.y() - r.y * r.blocks, e.z() - r.z * r.blocks, r.gap(e.x(), e.y(), e.z()),
                2 * Math.tan(Math.toRadians(e.fov()) / 2) / e.pixels(), b, (e.fog()[0] + e.fog()[1] + e.fog()[2]) / 3, Math.max(1, e.fog()[4]));
        MeshFiller.Applied[] applied = new MeshFiller.Applied[Layer.GROUPS];
        MeshFiller.Filled[] filled = new MeshFiller.Filled[Layer.GROUPS];
        for (int g = 0; g < applied.length; g++) {
            if (MeshFiller.count(job.parts(), g) == 0) continue;
            MeshFiller.Applied before = job.before() == null ? null : job.before()[g];
            applied[g] = filler.decide(job.parts(), g, look, before);
            if (applied[g] != before) filled[g] = filler.fill(job.parts(), g, applied[g], look);
        }
        return new Region.Filled(r, job.epoch(), applied, filled, b.number, e.x(), e.y(), e.z());
    }
}
