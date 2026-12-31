package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.AmbientLight;
import io.github.bulixengine.extension.scene3d.BufferAttribute;
import io.github.bulixengine.extension.scene3d.BufferGeometry;
import io.github.bulixengine.extension.scene3d.Group;
import io.github.bulixengine.extension.scene3d.Material;
import io.github.bulixengine.extension.scene3d.Mesh;
import io.github.bulixengine.extension.scene3d.PerspectiveCamera;
import io.github.bulixengine.extension.scene3d.Quaternion;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.extension.scene3d.Texture;
import io.github.bulixengine.extension.scene3d.TextureFilter;
import io.github.bulixengine.extension.scene3d.Vector3;
import io.github.bulixengine.extension.scene3d.Viewport3D;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** コピーしたワールドの 3D の場面（{@link #offer} のほかは論理の側だけ）。区画の形・光・動く絵・空・カメラを、届いた {@link Eye} に合わせて毎フレーム進める。 */
final class WorldScene {
    /** カメラの近い面と遠い面。 */
    static final double NEAR = 0.05, FAR = 4096;
    /** 1 フレームに送る頂点の数の上限（GPU へ送る量を区切る）。1 つの組がこれを超えても、その 1 つは送る。 */
    private static final int VERTICES_PER_FRAME = 12_000;
    /** 場面の原点から目がこれだけ離れたら、原点を移す（座標の桁を保つ）。 */
    private static final double REACH = 1024;

    /** 組み立ての結果。 */
    record Built(int x, int y, int z, SectionMesh mesh, boolean urgent) { }

    private final Scene scene;
    private final Viewport3D window;
    private final PerspectiveCamera camera;
    private final AmbientLight air;
    /** ワールドの全ての物の親（窓を斜めから見るときの、せん断を掛ける。{@link Pane}）。 */
    private final Group outer, inner;
    private final Material[] looks = new Material[Layer.GROUPS];
    private final BlockAtlas atlas;
    private final MeshFiller filler;
    private final Workers workers;
    private final LightBasis basis;
    private final Sky sky;
    private final Clouds clouds;
    private final Sight sight;
    private final ThingScene things;
    /** 動く絵の、今の 1 枚。 */
    @Nullable
    private Texture moving;
    private final int minSection, sections;

    /** 近くのまとまりと遠くのまとまり（番号ごと）、その全部、遠くのまとまりだけ。 */
    private final Long2ObjectOpenHashMap<Region> regions = new Long2ObjectOpenHashMap<>(), wide = new Long2ObjectOpenHashMap<>();
    private final List<Region> order = new ArrayList<>(), far = new ArrayList<>();
    private final ConcurrentLinkedQueue<Built> built = new ConcurrentLinkedQueue<>();
    /** 見え方を当てた結果。{@link #hurried} は手元の変化で、量で区切らずに先に送る。 */
    private final ConcurrentLinkedQueue<Region.Filled> filled = new ConcurrentLinkedQueue<>(), hurried = new ConcurrentLinkedQueue<>();
    private final AtomicInteger builtCount = new AtomicInteger(), filledCount = new AtomicInteger();
    /** 送っている途中の結果と、次に送る組。 */
    @Nullable
    private Region.Filled sending;
    private int nextGroup;
    /** することが残っていない（どのスレッドからでも読む）。 */
    private volatile boolean calm;
    private final int[] used;
    /** 四角形の順のままの番号と、上向きの法線（どの形も同じ。伸ばすだけ）。 */
    private int[] plainIndex = {};
    private float[] up = {};

    private double ox, oz;
    private boolean placed;
    private int sightX, sightY, sightZ, sinceSight, cursor;
    private int sectionCount;
    private boolean sightInside, graphChanged = true;
    private long lastTick = Long.MIN_VALUE;
    private double[] table;
    private LightBasis.Lamps lamps;
    /** 光の色に掛ける、水の中の補正。 */
    private final double[] tint = {1, 1, 1};
    private double drift, driftBefore;
    private int steady, shownFog = -1;
    private float fogStart = -1, fogEnd = -1;
    private long refills, uploads, vertices;

    WorldScene(Scene3D api, String viewport, BlockAtlas atlas, SkyImages images, Workers workers, FloatPool pool, LightBasis basis, int radius, int minSection, int sections) {
        this.atlas = atlas;
        this.workers = workers;
        this.basis = basis;
        this.minSection = minSection;
        this.sections = sections;
        this.filler = new MeshFiller(atlas, pool);
        this.used = new int[atlas.animated.count()];
        this.sight = new Sight(radius, sections);
        scene = api.createScene();
        camera = scene.createPerspectiveCamera(70, NEAR, FAR);
        scene.add(camera);
        air = scene.createAmbientLight(0xFFFFFF, 1);
        scene.add(air);
        scene.add(outer = scene.createGroup());
        outer.add(inner = scene.createGroup());
        var page = scene.createTexture(atlas.pageWidth, atlas.pageHeight, atlas.page).withFilter(TextureFilter.NEAREST);
        for (int g = 0; g < looks.length; g++) {
            Layer layer = Layer.ofGroup(g);
            // 金属らしさ 1・粗さ 1 では、環境光の項が「光 × 基本の色 × 0.5」だけになる（白っぽい照り返しが混ざらない）。0.5 は光の強さで戻す
            looks[g] = scene.createMaterial().setMetalness(1).setRoughness(1).setAlphaTest(layer.alphaTest).setTransparent(layer == Layer.TRANSLUCENT);
            if ((g & 1) == 0) looks[g].setMap(page);
        }
        things = new ThingScene(scene, inner, atlas, page);
        sky = new Sky(scene, inner, images);
        clouds = new Clouds(scene, inner, images);
        window = api.viewport(viewport).orElseThrow();
        window.setScene(scene);
        window.setCamera(camera);
    }

    void dispose() {
        scene.dispose();
        built.clear();
        filled.clear();
        hurried.clear();
        regions.clear();
        wide.clear();
        order.clear();
        far.clear();
    }

    Viewport3D window() { return window; }

    /** 窓が、画面のうちに占める割合。 */
    Part part() { return Part.of(window.getElement(), window.getElement().getOwnerDocument().getDefaultView()); }

    // ------------------------------------------------------------------ 別のスレッドから（どのスレッドからでも）

    void offer(Built b) {
        calm = false;
        builtCount.incrementAndGet();
        built.add(b);
    }

    void offer(Region.Filled f) {
        filledCount.incrementAndGet();
        (f.urgent() ? hurried : filled).add(f);
    }

    /** 届いて、まだ取り込んでいない区画の数。 */
    int built() { return builtCount.get(); }

    boolean calm() { return calm; }

    // ------------------------------------------------------------------ 毎フレーム

    /**
     * @param drawn 地形のほかの物（無ければ前のまま）
     * @param pane  窓として映すときのカメラ（中の人の目で映すなら null。1 度窓にしたら、戻らない）
     */
    void frame(Eye eye, Things.@Nullable Drawn drawn, @Nullable Pane pane) {
        if (still) {
            pane(pane);
            sky.update(eye, pane.x() - ox, pane.y(), pane.z() - oz);
            return;
        }
        if (pane != null && cut == null) {
            cut = pane.window().cut();
            placed = false; // 原点を窓のそばへ
            sightX = Integer.MIN_VALUE;
        }
        place(eye);
        pane(pane);
        light(eye);
        look(eye);
        if (eye.tick() != lastTick) {
            lastTick = eye.tick();
            things.use(used, 1);
            int[] page = atlas.animated.at(lastTick, used);
            things.use(used, -1);
            if (page != null) {
                moving = scene.createTexture(atlas.animated.pageWidth, atlas.animated.pageHeight, page).withFilter(TextureFilter.NEAREST);
                for (int g = 1; g < looks.length; g += 2) looks[g].setMap(moving);
            }
        }
        if (drawn != null) things.update(drawn, eye, ox, oz, moving, tint);
        for (Built b; (b = built.poll()) != null; ) {
            builtCount.decrementAndGet();
            take(b);
        }
        trace(eye);
        for (Region p : far) if (p.turn(p.gap(eye.x(), eye.y(), eye.z()), System.nanoTime())) turned(p);
        schedule(eye);
        send();
        calm = built.isEmpty() && sending == null && filled.isEmpty() && hurried.isEmpty() && workers.idle() && !graphChanged && nothingDirty();
    }

    private void place(Eye eye) {
        if (!placed || Math.abs(eye.x() - ox) > REACH || Math.abs(eye.z() - oz) > REACH) {
            placed = true;
            ox = Math.floor(eye.x() / 16) * 16;
            oz = Math.floor(eye.z() / 16) * 16;
            for (Region r : order) for (Mesh m : r.meshes) if (m != null) put(m, r);
        }
        camera.setPosition(eye.x() - ox, eye.y(), eye.z() - oz);
        camera.setQuaternion(turn(eye.rotation()));
        if (Math.abs(camera.getFov() - eye.fov()) > 1e-4) camera.setFov(eye.fov());
    }

    // ------------------------------------------------------------------ 窓

    /** 窓の面（窓として映していなければ null）と、今のカメラ。 */
    @Nullable
    private Cut cut;
    @Nullable
    private Pane pane;
    /** 中のワールドの霧の範囲と色（窓では、斜めに見るほど視線が伸びるので、範囲を縮めて合わせる）。 */
    private double[] fogRange;
    private int fogRgb;
    private boolean still;

    /** もう変えず、カメラだけを動かす。組み立ての元を手放す。 */
    void still() {
        still = true;
        for (Region r : order) Arrays.fill(r.parts, null);
        built.clear();
        filled.clear();
        hurried.clear();
        sending = null;
    }

    private void pane(@Nullable Pane p) {
        Pane before = pane;
        pane = p;
        if (p == null) return;
        double x = p.x() - ox, y = p.y(), z = p.z() - oz;
        camera.setPosition(x, y, z);
        camera.setQuaternion(turn(p.rotation()));
        camera.setFov(p.fov());
        camera.setClipping(p.near(), FAR);
        outer.setPosition(x, y, z);
        outer.setQuaternion(turn(p.outer()));
        outer.setScale(p.long1(), p.long2(), 1);
        var v = new Vector3d(x, y, z).rotate(new Quaterniond(p.inner()));
        inner.setPosition(-v.x, -v.y, -v.z);
        inner.setQuaternion(turn(p.inner()));
        if (fogRange != null) scene.setFog(fogRgb, fogRange[0] * p.fog(), fogRange[1] * p.fog());
        if (before != null) return;
        var page = window.getElement().getOwnerDocument();
        page.getBody().getClassList().add("window"); // 中の HUD と照準を出さない（作り直されても）
        page.getElementById("menu").getClassList().add("on");
    }

    private static Quaternion turn(Quaternionf q) { return new Quaternion(q.x, q.y, q.z, q.w); }

    /** 中のワールドの点が映る、ページの場所（CSS px。試し）。 */
    double[] shown(double x, double y, double z) {
        var v = window.worldToDocument(inner.localToWorld(new Vector3(x - ox, y, z - oz)));
        return new double[] {v.x(), v.y(), v.z()};
    }

    private void put(Mesh m, Region r) { m.setPosition(r.x * r.blocks - ox, r.y * r.blocks, r.z * r.blocks - oz); }

    private void look(Eye eye) {
        float[] f = eye.fog();
        int rgb = Srgb.rgb(f[0], f[1], f[2]);
        if (rgb != shownFog || f[3] != fogStart || f[4] != fogEnd) {
            shownFog = rgb;
            fogStart = f[3];
            fogEnd = f[4];
            double[] range = fog(f, eye.light(), eye.water());
            fogRange = range;
            fogRgb = rgb;
            scene.setFog(rgb, range[0] * (pane == null ? 1 : pane.fog()), range[1] * (pane == null ? 1 : pane.fog()));
            System.arraycopy(range, 2, tint, 0, 3);
            if (lamps != null) lamps(lamps);
            scene.setBackground(0xFF000000 | rgb);
        }
        sky.update(eye, (pane == null ? eye.x() : pane.x()) - ox, pane == null ? eye.y() : pane.y(), (pane == null ? eye.z() : pane.z()) - oz);
        clouds.update(eye, ox, oz);
    }

    /**
     * エンジンの霧の始まりと終わり。本物は表示の値のまま霧の色へ寄せ、エンジンは線形の値で寄せるので、霧より暗い物は同じ割合でも先に白くなる。
     * （返す値の後ろの 3 つは、光の色に掛ける倍率。）空の光の下の暗い物・中くらいの物・明るい物で、途中の色の差が最も小さくなるように、始まりと終わりをずらす。
     * 終わりは本物より遠くしない（本物では消えている地形の輪郭が、霧の中に残るため）。
     */
    private static double[] fog(float[] f, double[] table, boolean water) {
        float[][] things = {{0.1f, 0.2f, 0.1f}, {0.35f, 0.35f, 0.35f}, {0.6f, 0.58f, 0.5f}};
        float[] fog = new float[3];
        for (int c = 0; c < 3; c++) fog[c] = Srgb.linear(f[c]);
        double least = Double.MAX_VALUE, near = 0, far = 1, last = 1;
        for (double a = -0.2; a < 0.45; a += 0.05) for (double b = 0.7; b < 1.01; b += 0.05) {
            double sum = 0;
            for (double t = 0.1; t < last; t += last / 10) {
                float real = smooth(t), engine = smooth((t - a) / (b - a));
                for (float[] thing : things) for (int c = 0; c < 3; c++) {
                    float from = (float) (thing[c] * table[45 + c]), lit = Srgb.linear(from), d = Srgb.shown(lit + (fog[c] - lit) * engine) - (from + (f[c] - from) * real);
                    sum += d * d;
                }
            }
            if (sum >= least) continue;
            least = sum;
            near = a;
            far = b;
        }
        double width = f[4] - f[3], start = Math.max(0, f[3] + near * width);
        double[] out = {start, Math.max(f[3] + far * width, start + 0.01), 1, 1, 1};
        if (!water) return out;
        // 水の中の霧は青だけが強く、1 つの割合では赤と青が合わない。残りは、光の色を少し変えて近づける
        for (int c = 0; c < 3; c++) {
            least = Double.MAX_VALUE;
            for (double m = 0.5; m < 1.55; m += 0.05) {
                double sum = 0;
                for (double t = 0.1; t < last; t += last / 10) {
                    float real = smooth(t), engine = smooth((t - near) / (far - near));
                    for (float[] thing : things) {
                        float from = (float) (thing[c] * table[45 + c]), lit = (float) (Srgb.linear(from) * m);
                        float d = Srgb.shown(lit + (fog[c] - lit) * engine) - (from + (f[c] - from) * real);
                        sum += d * d;
                    }
                }
                if (sum >= least) continue;
                least = sum;
                out[2 + c] = m;
            }
        }
        return out;
    }

    private static float smooth(double t) {
        double x = Math.clamp(t, 0, 1);
        return (float) (x * x * (3 - 2 * x));
    }

    // ------------------------------------------------------------------ 光

    private void light(Eye eye) {
        LightBasis.Bake bake = workers.bake();
        if (bake == null) {
            bake = basis.bake(0, eye.light(), null);
            workers.bake(bake);
        }
        if (eye.light() == table || Arrays.equals(eye.light(), table)) return;
        table = eye.light();
        lamps = basis.fit(bake, table);
        lamps(lamps);
        // 時刻が進んで、2 つの光だけでは本物の表からずれてきたら、頂点の色を焼き直す。ずれが動いている間は待つ（夕方の間、焼き続けない）
        drift = basis.drift(bake, lamps, table);
        steady = Math.abs(drift - driftBefore) < 0.4 ? steady + 1 : 0;
        if (steady == 0) driftBefore = drift;
        if (drift > LightBasis.REBAKE_NOW && settled(bake) || drift > LightBasis.REBAKE && steady > 40) {
            workers.bake(basis.bake(bake.number + 1, table, lamps));
            steady = 0;
        }
    }

    private boolean settled(LightBasis.Bake bake) {
        for (Region r : order) if (r.visible && r.bake >= 0 && r.bake != bake.number) return false;
        return true;
    }

    private void lamps(LightBasis.Lamps l) {
        double[] v = l.rgb().clone();
        for (int i = 0; i < 6; i++) v[i] *= tint[i % 3];
        double a = Math.max(Math.max(v[0], v[1]), Math.max(v[2], 1e-5)), b = Math.max(Math.max(v[3], v[4]), Math.max(v[5], 1e-5));
        air.setColor(Srgb.rgb(Srgb.exactShown(v[0] / a), Srgb.exactShown(v[1] / a), Srgb.exactShown(v[2] / a)));
        air.setIntensity(2 * a);
        scene.setBlockLight(Srgb.rgb(Srgb.exactShown(v[3] / b), Srgb.exactShown(v[4] / b), Srgb.exactShown(v[5] / b)), 2 * b);
    }

    // ------------------------------------------------------------------ 区画

    private void take(Built b) {
        long key = BlockPos.asLong(b.x >> 1, b.y >> 1, b.z >> 1);
        Region r = regions.get(key);
        if (r == null) {
            long at = BlockPos.asLong(b.x >> 2, b.y >> 2, b.z >> 2);
            Region p = wide.get(at);
            if (p == null) {
                wide.put(at, p = new Region(b.x >> 2, b.y >> 2, b.z >> 2));
                order.add(p);
                far.add(p);
            }
            regions.put(key, r = new Region(b.x >> 1, b.y >> 1, b.z >> 1, p));
            order.add(r);
            for (int i = 0; i < r.parts.length; i++) { // ワールドの上と下の外は届かない
                int y = r.y * 2 + (i >> 2);
                if (y < minSection || y >= minSection + sections) r.parts[i] = SectionMesh.EMPTY;
            }
        }
        int slot = Region.slot(b.x, b.y, b.z);
        SectionMesh before = r.parts[slot];
        r.parts[slot] = b.mesh;
        if (before == null) sectionCount++;
        else for (int s : before.animated) used[s]--;
        for (int s : b.mesh.animated) used[s]++;
        if (before == null || before.sight != b.mesh.sight) graphChanged = true;
        if (b.mesh.quads > 0 || before != null && before.quads > 0) {
            r.urgent |= b.urgent;
            r.changeAll();
        }
    }

    /** 柱 1 つ分の区画を外す。 */
    void remove(int x, int z) {
        for (int y = minSection >> 1; y <= minSection + sections - 1 >> 1; y++) {
            Region r = regions.get(BlockPos.asLong(x >> 1, y, z >> 1));
            if (r == null) continue;
            for (int k = 0; k < 2; k++) {
                int slot = Region.slot(x, k, z), sy = y * 2 + k;
                if (sy < minSection || sy >= minSection + sections || r.parts[slot] == null) continue;
                for (int s : r.parts[slot].animated) used[s]--;
                r.parts[slot] = null;
                sectionCount--;
            }
            r.changeAll();
            if (!r.empty()) continue;
            regions.remove(BlockPos.asLong(r.x, r.y, r.z));
            forget(r);
            Region p = r.parent;
            p.children[Region.slot(r.x, r.y, r.z)] = null;
            if (Arrays.stream(p.children).anyMatch(Objects::nonNull)) continue;
            wide.remove(BlockPos.asLong(p.x, p.y, p.z));
            far.remove(p);
            forget(p);
        }
        graphChanged = true;
    }

    /** まとまりを場面から外し、忘れる。 */
    private void forget(Region r) {
        order.remove(r);
        clear(r);
    }

    private void clear(Region r) {
        r.reset();
        for (int g = 0; g < Layer.GROUPS; g++) drop(r, g);
    }

    private boolean nothingDirty() {
        for (Region r : order) if (r.dirty && r.visible) return false;
        for (Region p : far) if (p.turning()) return false;
        return true;
    }

    /** 近くと遠くのまとまりの役が替わった: 置かなくなった方の形を放し、置く方の形を頼み、見せる方を替える。 */
    private void turned(Region p) {
        turned(p, p);
        for (Region c : p.children) if (c != null) turned(p, c);
    }

    private void turned(Region p, Region r) {
        if (!r.active()) clear(r);
        else if (r.bake < 0 && !r.busy) r.change();
        show(r);
    }

    private static void show(Region r) { for (Mesh m : r.meshes) if (m != null) m.setVisible(r.visible && r.current()); }

    /**
     * 見えるまとまりのうち、中身の変わったもの（近い順）と、目が動いて段や順が変わりうるもの・前の光で焼いたものを、別のスレッドへ頼む。
     * 見えないまとまり（土の中の洞窟）は、見えるまで GPU へ送らない。
     */
    private void schedule(Eye eye) {
        int room = workers.fillRoom(filledCount.get());
        long now = System.nanoTime();
        for (Region r : order) if (r.hurry(now)) renew(r); // 手元の変化は、空きを待たない
        while (room > 0) {
            Region best = null;
            double near = Double.MAX_VALUE;
            for (Region r : order) {
                if (!r.due(now)) continue;
                double d = r.gap(eye.x(), eye.y(), eye.z());
                if (d >= near) continue;
                near = d;
                best = r;
            }
            if (best == null) break;
            renew(best);
            room--;
        }
        LightBasis.Bake bake = workers.bake();
        int turn = Math.min(order.size(), Math.max(32, order.size() / 6));
        for (int i = 0; i < turn && room > 0; i++) {
            Region r = order.get(cursor = (cursor + 1) % order.size());
            if (r.busy || r.dirty || !r.visible || r.bake < 0) continue;
            double mx = eye.x() - r.ex, my = eye.y() - r.ey, mz = eye.z() - r.ez, limit = Math.max(2, 0.12 * r.gap(eye.x(), eye.y(), eye.z()));
            if (r.bake == bake.number && mx * mx + my * my + mz * mz < limit * limit) continue;
            ask(r, r.bake == bake.number ? r.applied : null);
            room--;
        }
    }

    /** 中身の変わったまとまりを、始めから当て直す。 */
    private void renew(Region r) {
        r.dirty = false;
        r.applied = new MeshFiller.Applied[Layer.GROUPS];
        ask(r, null);
    }

    private void ask(Region r, MeshFiller.Applied @Nullable [] before) {
        refills++;
        workers.fill(r.ask(before), this);
    }

    /** 届いた結果を、1 フレームに送る量を区切りながら場面へ入れる。手元の変化は区切らず、その分だけ残りを減らす。 */
    private void send() {
        int room = VERTICES_PER_FRAME;
        for (Region.Filled f; (f = hurried.poll()) != null; ) {
            filledCount.decrementAndGet();
            for (int g = 0; g < Layer.GROUPS; g++) room -= send(f, g);
            sent(f);
        }
        while (room > 0) {
            if (sending == null) {
                sending = filled.poll();
                nextGroup = 0;
                if (sending == null) return;
                filledCount.decrementAndGet();
            }
            while (nextGroup < Layer.GROUPS && room > 0) room -= send(sending, nextGroup++);
            if (nextGroup < Layer.GROUPS) return;
            sent(sending);
            sending = null;
        }
    }

    /** 結果の 1 組を場面へ入れる。戻り値は送った頂点の数。 */
    private int send(Region.Filled from, int g) {
        MeshFiller.Filled f = from.filled()[g];
        Region r = from.region();
        int count = 0;
        if (from.epoch() == r.epoch) { // 違えば、頼んだ後に外した
            if (from.applied()[g] == null) drop(r, g);
            else if (f != null) {
                send(r, g, f);
                count = f.quads() * 4;
                vertices += count;
                uploads++;
            }
        }
        if (f != null) filler.recycle(f);
        return count;
    }

    /** 結果の全ての組を入れ終えた。 */
    private static void sent(Region.Filled from) {
        Region r = from.region();
        if (from.epoch() != r.epoch) return;
        r.busy = false;
        r.applied = from.applied();
        r.bake = from.bake();
        r.ex = from.ex();
        r.ey = from.ey();
        r.ez = from.ez();
    }

    private void send(Region r, int g, MeshFiller.Filled f) {
        Mesh m = r.meshes[g];
        BufferGeometry to = m != null ? m.getGeometry() : scene.createBufferGeometry();
        shared(f.quads());
        to.setAttribute("position", new BufferAttribute(f.position(), 3)).setAttribute("normal", new BufferAttribute(up, 3)).setAttribute("uv", new BufferAttribute(f.uv(), 2))
                .setAttribute("color", new BufferAttribute(f.color(), 4)).setAttribute("light", new BufferAttribute(f.light(), 2)).setIndex(f.index() != null ? f.index() : plainIndex);
        to.update(f.quads() * 4, f.quads() * 6);
        // 取り込んだ後は読まれない。借りた配列を形に持たせない
        to.setAttribute("uv", null).setAttribute("color", null).setAttribute("light", null);
        if (m != null) return;
        r.meshes[g] = m = scene.createMesh(to, looks[g]);
        m.setCastShadow(false);
        m.setReceiveShadow(false);
        m.setVisible(r.visible && r.current());
        put(m, r);
        inner.add(m);
    }

    private void shared(int quads) {
        if (plainIndex.length >= quads * 6) return;
        int n = Math.max(quads, plainIndex.length / 3);
        plainIndex = new int[n * 6];
        for (int i = 0; i < n; i++) MeshFiller.quad(plainIndex, i * 6, i * 4);
        up = new float[n * 12];
        for (int i = 1; i < up.length; i += 3) up[i] = 1;
    }

    private void drop(Region r, int g) {
        Mesh m = r.meshes[g];
        if (m == null) return;
        BufferGeometry shape = m.getGeometry();
        m.dispose();
        if (shape != null) shape.dispose();
        r.meshes[g] = null;
    }

    // ------------------------------------------------------------------ 見えない区画を隠す

    private void trace(Eye eye) {
        int x = (int) Math.floor(eye.x() / 16), y = (int) Math.floor(eye.y() / 16) - minSection, z = (int) Math.floor(eye.z() / 16);
        sinceSight++;
        if (x == sightX && y == sightY && z == sightZ && eye.inside() == sightInside && !(graphChanged && sinceSight > 6)) return;
        sightX = x;
        sightY = y;
        sightZ = z;
        sightInside = eye.inside();
        graphChanged = false;
        sinceSight = 0;
        if (!eye.inside()) {
            sight.clear();
            for (Region r : order) for (int i = 0; i < r.parts.length; i++) {
                int at = r.parts[i] == null || front(r, i) ? -1 : sight.at(r.x * 2 + (i & 1) - x, r.y * 2 + (i >> 2) - minSection, r.z * 2 + (i >> 1 & 1) - z);
                if (at >= 0) sight.put(at, r.parts[i]);
            }
            if (pane == null) sight.trace(y);
            else sight.trace(starts(pane.window(), x, z), cut.into());
        }
        for (Region r : order) {
            if (r.parent == null) continue;
            boolean any = false;
            for (int i = 0; i < r.parts.length; i++) {
                int at = sight.at(r.x * 2 + (i & 1) - x, r.y * 2 + (i >> 2) - minSection, r.z * 2 + (i >> 1 & 1) - z);
                r.seen[i] = !front(r, i) && r.parts[i] != null && r.parts[i].quads > 0 && (eye.inside() || at >= 0 && sight.sees(at));
                any |= r.seen[i];
            }
            if (any == r.visible) continue;
            r.visible = any;
            show(r);
        }
        for (Region p : far) {
            boolean before = p.visible;
            p.look();
            if (before != p.visible) show(p);
        }
    }

    /** 区画の全部が、窓より手前か。 */
    private boolean front(Region r, int i) { return cut != null && cut.frontSection(r.x * 2 + (i & 1), r.z * 2 + (i >> 1 & 1)); }

    /** 窓の掛かる区画（目の柱から見た番号）。 */
    private List<Integer> starts(Pane.Window w, int x, int z) {
        List<Integer> out = new ArrayList<>();
        boolean ax = w.cut().into().getAxis() == Direction.Axis.X;
        double mid = ax ? w.at().z : w.at().x;
        for (double a = -w.width() / 2.0 + 0.01; ; a = Math.min(a + 16, w.width() / 2.0 - 0.01)) {
            for (double b = -w.height() / 2.0 + 0.01; ; b = Math.min(b + 16, w.height() / 2.0 - 0.01)) {
                int across = (int) Math.floor((mid + a) / 16), f = w.cut().first();
                out.add(sight.at((ax ? f : across) - x, (int) Math.floor((w.at().y + b) / 16) - minSection, (ax ? across : f) - z));
                if (b >= w.height() / 2.0 - 0.02) break;
            }
            if (a >= w.width() / 2.0 - 0.02) break;
        }
        return out;
    }

    // ------------------------------------------------------------------ 量

    /** 今の量（表示と計測）。 */
    record Counts(int sections, int shown, int regions, int meshes, long quads, int drawCalls, long triangles, long refills, long uploads, long vertices, int bake, double drift) { }

    Counts counts() {
        int shown = 0, meshes = 0, visible = 0;
        long quads = 0;
        for (Region r : order) {
            quads += r.quads();
            if (r.visible && r.current()) visible++;
            for (boolean b : r.seen) if (b) shown++;
            for (Mesh m : r.meshes) if (m != null) meshes++;
        }
        var s = window.getStats();
        LightBasis.Bake b = workers.bake();
        return new Counts(sectionCount, shown, visible, meshes, quads, s.drawCalls(), s.triangles(), refills, uploads, vertices, b == null ? -1 : b.number, drift);
    }
}
