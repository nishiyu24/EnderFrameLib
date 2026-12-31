package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.SortedSet;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 地形のほかの物（エンティティ・ブロックエンティティ・ひび・枠線・パーティクル・手）を、Minecraft 自身の描画の処理に描かせて頂点を集める（Minecraft のスレッド。中のワールドでは
 * {@code Minecraft} の欄を入れ替えた間に呼ぶ）。順は {@code LevelRenderer#renderLevel} と同じ。
 */
final class Things implements AutoCloseable {
    /**
     * 1 フレームに集めた物。{@link #batches} の中身は、次の次の {@link #collect} まで変わらない。
     *
     * @param x        置く所の原点（16 ブロックごとに動く。動かない物の頂点は、目が動いても変わらない）
     * @param pictures GL の絵の番号ごとの中身
     * @param over     重ねる色の表（番号は {@code u + v * 16}。{@code 0xAARRGGBB}）
     * @param behind   目から見た向きごとの、向こうの色（{@link Backdrop#at}）
     * @param light0   面の向きの陰の、2 つの光の向き
     */
    record Drawn(double x, double y, double z, Map<Catcher.Key, Catcher.Batch> batches, Map<Integer, Picture> pictures, int[] over, int[] behind, Vector3f light0, Vector3f light1) { }

    /** 手を目の前へ縮めて置く倍率（見える大きさは変わらず、近くの壁に埋もれない）。 */
    private static final float HAND = 0.3f;
    /** 画面の効果（本物は目の 0.5 先）を、手より手前に置く倍率。 */
    private static final float SCREEN = 0.11f;

    private final Minecraft mc = Minecraft.getInstance();
    private final Map<RenderType, Paint.Reading> types = new IdentityHashMap<>();
    private final Map<ParticleRenderType, Paint.Reading> sheets = new HashMap<>();
    private final Map<Paint.Reading, Paint.Reading> direct = new HashMap<>();
    /** ブロックエンティティのある、周りの塊（時々数え直す）。 */
    private final List<LevelChunk> near = new ArrayList<>();
    private int counted;
    private final Catcher[] turns = new Catcher[2];
    private final float[] mean = new float[3];
    private final Backdrop backdrop;
    private int[] behind = new int[Backdrop.N * Backdrop.N];
    private final Gallery gallery = new Gallery(Picture::ask);
    /** 描けずに落ちた物の種類（1 度だけ記録して、続きから外す）。 */
    private final Set<Object> broken = new HashSet<>();
    private int turn, entities, blockEntities, particles;

    Things(BlockAtlas atlas) {
        backdrop = new Backdrop(atlas);
        for (int i = 0; i < 2; i++) turns[i] = new Catcher(atlas, this::reading, Paint::matrix, (paint, uv) -> solid(atlas, paint, uv));
    }

    private boolean solid(BlockAtlas atlas, Paint paint, float[] uv) {
        if (paint.blocks()) {
            int i = atlas.find((uv[0] + uv[2] + uv[4] + uv[6]) / 4, (uv[1] + uv[3] + uv[5] + uv[7]) / 4);
            return i >= 0 && atlas.sprites[i].alpha > 0.998f;
        }
        if (paint.texture() == 0) return true;
        if (paint.red()) return false;
        Picture p = gallery.get(paint.texture());
        return p != null && p.mean(Math.min(uv[0], uv[4]), Math.min(uv[1], uv[5]), Math.max(uv[0], uv[4]), Math.max(uv[1], uv[5]), mean) > 0.998f;
    }

    private Paint.Reading reading(RenderType type) {
        if (types.size() > 4096) types.clear(); // 毎回新しく作られる種類がある
        return types.computeIfAbsent(type, Paint::of);
    }

    /** 中のワールドの処理が {@code Minecraft#renderBuffers} から受け取る口（自分で描くパーティクルなど）。 */
    Catcher now() { return turns[turn]; }

    /** 最後のフレームに描いた数。 */
    String counts() { return "エンティティ " + entities + "、ブロックエンティティ " + blockEntities + "、パーティクル " + particles + (broken.isEmpty() ? "" : "、描けない " + broken); }

    /** 今見せている物の絵が、全て届いているか（それまで、届いていない絵の物は描かれない）。 */
    boolean settled() { return gallery.settled(); }

    /** 絵の読み戻しの量と、中身が変わり続けている絵の名前（試し）。 */
    String pictures() {
        return gallery.report(id -> ClientParts.textures(mc.getTextureManager()).entrySet().stream().filter(e -> e.getValue().getId() == id).map(e -> e.getKey().toString()).findFirst().orElse("番号 " + id));
    }

    @Override public void close() { gallery.close(); }

    /**
     * 今のフレームの物を集める（{@link Body#draw} の中で呼ぶ）。
     *
     * @param radius 見る塊の数
     * @param cut    窓として止める姿を集めるなら、その窓の面（中の人の視界の外の物も集め、手と枠線、宙に止まって見えるパーティクルと雨は入れない）。中の人の目で見るなら null
     */
    Drawn collect(Body body, Eye eye, float partial, int radius, @Nullable Cut cut) {
        ClientLevel level = body.world();
        Camera camera = body.camera();
        var entityDispatcher = mc.getEntityRenderDispatcher();
        var blockDispatcher = mc.getBlockEntityRenderDispatcher();
        // 外のワールドの描画と共有する物は、終わったら元へ戻す
        var heldLevel = ClientParts.get(ClientParts.DISPATCHER_LEVEL, entityDispatcher);
        Camera heldCamera = entityDispatcher.camera, heldBlockCamera = blockDispatcher.camera;
        Entity heldPick = entityDispatcher.crosshairPickEntity;
        var heldBlockLevel = blockDispatcher.level;
        HitResult heldHit = blockDispatcher.cameraHitResult;
        Quaternionf heldTurn = entityDispatcher.cameraOrientation();
        Vector3f[] lights = ClientParts.lights(), heldLights = lights.clone();
        try {
            entityDispatcher.prepare(level, camera, mc.crosshairPickEntity);
            blockDispatcher.prepare(level, camera, mc.hitResult);
            if (level.effects().constantAmbientLight()) Lighting.setupNetherLevel();
            else Lighting.setupLevel();
            return collect(level, camera, eye, partial, radius, cut, lights);
        } finally {
            ClientParts.set(ClientParts.DISPATCHER_LEVEL, entityDispatcher, heldLevel);
            entityDispatcher.camera = heldCamera;
            entityDispatcher.crosshairPickEntity = heldPick;
            entityDispatcher.overrideCameraOrientation(heldTurn);
            blockDispatcher.level = heldBlockLevel;
            blockDispatcher.camera = heldBlockCamera;
            blockDispatcher.cameraHitResult = heldHit;
            System.arraycopy(heldLights, 0, lights, 0, 2);
        }
    }

    private Drawn collect(ClientLevel level, Camera camera, Eye eye, float partial, int radius, @Nullable Cut cut, Vector3f[] lights) {
        Vec3 at = camera.getPosition();
        double x = Math.floor(at.x / 16) * 16, y = Math.floor(at.y / 16) * 16, z = Math.floor(at.z / 16) * 16;
        double half = Math.tan(Math.toRadians(eye.fov()) / 2);
        Catcher to = turns[turn = 1 - turn];
        to.begin(new Vector3f((float) (at.x - x), (float) (at.y - y), (float) (at.z - z)), new Vector3f((float) (eye.x() - at.x), (float) (eye.y() - at.y), (float) (eye.z() - at.z)), new Vector3f(0, 0, -1).rotate(eye.rotation()),
                (float) (2 * half / eye.pixels() * Math.max(2.5, eye.pixels() * eye.aspect() / 1920.0 * 2.5)));
        to.glint(RenderSystem.getShaderGlintAlpha());
        gallery.next();
        Matrix4f view = new Matrix4f().rotation(new Quaternionf(camera.rotation()).conjugate());
        Frustum frustum = new Frustum(view, new Matrix4f().perspective((float) Math.toRadians(eye.fov()) * 1.05f, eye.aspect(), 0.05f, radius * 64f));
        frustum.prepare(at.x, at.y, at.z);
        if (cut != null) frustum = new Frustum(view, new Matrix4f()) { @Override public boolean isVisible(AABB b) { return b.isInfinite() || cut.behind(b.getCenter()); } };

        entities = blockEntities = particles = 0;
        entities(level, camera, at, frustum, to);
        blockEntities(level, at, partial, radius, frustum, to);
        cracks(level, at, to);
        if (cut == null) {
            outline(level, camera, at, to);
            particles(camera, at, partial, to);
            direct("雨と雪", to, pose -> ClientParts.weather(mc.levelRenderer, mc.gameRenderer.lightTexture(), partial, at));
        }
        direct("ワールドの境界", to, pose -> ClientParts.border(mc.levelRenderer, camera));
        if (cut == null) hand(camera, eye, partial, half, to);
        draw("向こうの色", pose -> behind = backdrop.look(level, eye));

        Map<Catcher.Key, Catcher.Batch> batches = to.end();
        Map<Integer, Picture> pictures = new HashMap<>();
        int[] over = null;
        for (var e : batches.entrySet()) {
            if (e.getValue().quads == 0) continue;
            Paint p = e.getKey().paint();
            for (Paint o : new Paint[] {p, e.getKey().under()}) if (o != null && o.texture() != 0 && !o.blocks()) pictures.computeIfAbsent(o.texture(), gallery::get);
            if (p.stars() != 0) pictures.computeIfAbsent(p.stars(), gallery::get);
            if (over == null && p.overlay() != 0) {
                Picture table = gallery.get(p.overlay());
                if (table != null) over = table.argb;
            }
        }
        return new Drawn(x, y, z, batches, pictures, over, behind, new Vector3f(lights[0]), new Vector3f(lights[1]));
    }

    /** Minecraft が GL へ直接描く物。 */
    private void direct(String kind, Catcher to, java.util.function.Consumer<PoseStack> how) {
        draw(kind, pose -> Relay.run(r -> {
            Paint.Reading same = direct.computeIfAbsent(r, k -> k); // 受け口は、同じ見せ方なら同じ実体で引く
            return to.pen(same, () -> same, Matrix4f::new);
        }, () -> {
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            how.accept(pose);
        }));
    }

    /** 描いてみて、落ちたらその種類を外す（他の MOD の 1 つの失敗で、ワールドを止めない）。 */
    private void draw(Object kind, java.util.function.Consumer<PoseStack> how) {
        if (broken.contains(kind)) return;
        now().thing();
        try {
            how.accept(new PoseStack());
        } catch (RuntimeException e) {
            fail(kind, e);
        }
    }

    private void fail(Object kind, RuntimeException e) {
        broken.add(kind);
        McWorld.LOG.error("{} を描けない", kind, e);
    }

    private void entities(ClientLevel level, Camera camera, Vec3 at, Frustum frustum, Catcher to) {
        var dispatcher = mc.getEntityRenderDispatcher();
        Entity self = camera.getEntity();
        for (Entity e : level.entitiesForRendering()) {
            if (!dispatcher.shouldRender(e, frustum, at.x, at.y, at.z) && !e.hasIndirectPassenger(mc.player)) continue;
            if (e == self && !camera.isDetached() && !(self instanceof LivingEntity l && l.isSleeping())) continue;
            if (e instanceof LocalPlayer && self != e && !(e == mc.player && !mc.player.isSpectator())) continue;
            if (e == mc.player && e != self && wraps(e.getBoundingBox(), at)) continue; // コピーのワールドは、外の人の目の位置から始まる
            if (e.tickCount == 0) {
                e.xOld = e.getX();
                e.yOld = e.getY();
                e.zOld = e.getZ();
            }
            float partial = mc.getTimer().getGameTimeDeltaPartialTick(!level.tickRateManager().isEntityFrozen(e));
            draw(e.getType(), pose -> dispatcher.render(e, Mth.lerp(partial, e.xOld, e.getX()) - at.x, Mth.lerp(partial, e.yOld, e.getY()) - at.y, Mth.lerp(partial, e.zOld, e.getZ()) - at.z,
                    Mth.lerp(partial, e.yRotO, e.getYRot()), partial, pose, to, dispatcher.getPackedLightCoords(e, partial)));
            entities++;
        }
    }

    /** 目 {@code eye} が、体 {@code body}（伸ばした腕を含む）の中にあるか。 */
    static boolean wraps(AABB body, Vec3 eye) { return body.inflate(0.3).contains(eye); }

    private void blockEntities(ClientLevel level, Vec3 at, float partial, int radius, Frustum frustum, Catcher to) {
        var dispatcher = mc.getBlockEntityRenderDispatcher();
        int cx = Mth.floor(at.x) >> 4, cz = Mth.floor(at.z) >> 4;
        if (--counted < 0) {
            counted = 4;
            near.clear();
            for (int dz = -radius; dz <= radius; dz++) for (int dx = -radius; dx <= radius; dx++) {
                LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                if (chunk != null && !chunk.getBlockEntities().isEmpty()) near.add(chunk);
            }
        }
        for (LevelChunk chunk : near) {
            if (chunk.getLevel() != level) continue;
            for (BlockEntity b : chunk.getBlockEntities().values()) {
                if (Monitor.screen(b) || !ClientHooks.isBlockEntityRendererVisible(dispatcher, b, frustum)) continue;
                BlockPos p = b.getBlockPos();
                draw(b.getType(), pose -> {
                    pose.translate(p.getX() - at.x, p.getY() - at.y, p.getZ() - at.z);
                    dispatcher.render(b, partial, pose, crumbling(p, pose, to));
                });
                blockEntities++;
            }
        }
    }

    /** 壊れかけのブロックの、最も進んだひびの段（無ければ -1）。 */
    private int crack(BlockPos p) {
        SortedSet<BlockDestructionProgress> s = ClientParts.cracks(mc.levelRenderer).get(p.asLong());
        return s == null || s.isEmpty() ? -1 : s.last().getProgress();
    }

    /** ひびを重ねる受け口（壊れかけていなければ {@code to} のまま）。 */
    private MultiBufferSource crumbling(BlockPos p, PoseStack pose, Catcher to) {
        int stage = crack(p);
        if (stage < 0) return to;
        VertexConsumer crack = new SheetedDecalTextureGenerator(to.getBuffer(ModelBakery.DESTROY_TYPES.get(stage)), pose.last(), 1);
        return type -> type.affectsCrumbling() ? VertexMultiConsumer.create(crack, to.getBuffer(type)) : to.getBuffer(type);
    }

    private void cracks(ClientLevel level, Vec3 at, Catcher to) {
        for (long key : ClientParts.cracks(mc.levelRenderer).keySet().toLongArray()) {
            BlockPos p = BlockPos.of(key);
            int stage = crack(p);
            if (stage < 0 || p.distToLowCornerSqr(at.x, at.y, at.z) > 1024) continue;
            draw("ひび", pose -> {
                pose.translate(p.getX() - at.x, p.getY() - at.y, p.getZ() - at.z);
                mc.getBlockRenderer().renderBreakingTexture(level.getBlockState(p), p, level, pose,
                        new SheetedDecalTextureGenerator(to.getBuffer(ModelBakery.DESTROY_TYPES.get(stage)), pose.last(), 1), level.getModelData(p));
            });
        }
    }

    /** 見ているブロックの枠線。 */
    private void outline(ClientLevel level, Camera camera, Vec3 at, Catcher to) {
        if (camera.getEntity() != mc.player || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK || mc.player.isSpectator()) return;
        if (!ClientParts.outlined(mc.gameRenderer)) return;
        BlockPos p = hit.getBlockPos();
        BlockState state = level.getBlockState(p);
        if (state.isAir() || !level.getWorldBorder().isWithinBounds(p)) return;
        draw("枠線", pose -> ClientParts.outline(mc.levelRenderer, pose, to.getBuffer(RenderType.lines()), camera.getEntity(), at, p, state));
    }

    private void particles(Camera camera, Vec3 at, float partial, Catcher to) {
        Vector3f ahead = camera.getLookVector();
        for (Map.Entry<ParticleRenderType, Queue<Particle>> e : ClientParts.particles(mc.particleEngine).entrySet()) {
            ParticleRenderType type = e.getKey();
            if (type == ParticleRenderType.NO_RENDER || e.getValue().isEmpty()) continue;
            boolean own = type == ParticleRenderType.CUSTOM; // 自分で renderBuffers へ描く
            if (own && mc.renderBuffers().bufferSource() != to) continue;
            to.thing();
            VertexConsumer pen = to.pen(type, () -> sheets.computeIfAbsent(type, Paint::of), Matrix4f::new);
            for (Particle p : e.getValue()) {
                AABB box = p.getBoundingBox();
                double dx = box.minX - at.x, dy = box.minY - at.y, dz = box.minZ - at.z;
                if (dx * ahead.x + dy * ahead.y + dz * ahead.z < -2) continue;
                if (broken.contains(p.getClass())) continue;
                try {
                    p.render(pen, camera, partial);
                } catch (RuntimeException x) {
                    fail(p.getClass(), x);
                }
                particles++;
            }
        }
    }

    /**
     * 自分の手と持ち物と、画面の効果（水の中・炎・壁の中）。{@code GameRenderer#renderItemInHand} と同じ順で組み、手だけの画角で見えるはずの絵が、ワールドの画角で同じに見える所へ置く。
     */
    private void hand(Camera camera, Eye eye, float partial, double half, Catcher to) {
        LocalPlayer me = mc.player;
        if (camera.getEntity() != me || me.isSleeping()) return;
        Quaternionf back = new Quaternionf(camera.rotation());
        float wide = (float) (half / Math.tan(Math.toRadians(ClientParts.fov(mc.gameRenderer, camera, partial)) / 2));
        Vec3 at = camera.getPosition();
        // 揺れた後の目から見た所 → 縮めて画角を合わせる → ワールドの向きへ
        Matrix4f ahead = new Matrix4f().translation((float) (eye.x() - at.x), (float) (eye.y() - at.y), (float) (eye.z() - at.z)).rotate(eye.rotation());
        if (!mc.options.hideGui && mc.gameMode.getPlayerMode() != GameType.SPECTATOR) {
            to.place(new Matrix4f(ahead).scale(HAND * wide, HAND * wide, HAND).rotate(new Quaternionf(back).conjugate()));
            hand(back, partial, me, to);
        }
        to.place(ahead.scale(SCREEN * wide, SCREEN * wide, SCREEN));
        direct("画面の効果", to, pose -> ScreenEffectRenderer.renderScreenEffect(mc, pose));
        to.place(null);
    }

    private void hand(Quaternionf back, float partial, LocalPlayer me, Catcher to) {
        draw("手", pose -> {
            pose.mulPose(back);
            ClientParts.sway(mc.gameRenderer, pose, partial, mc.options.bobView().get());
            mc.gameRenderer.itemInHandRenderer.renderHandsWithItems(partial, pose, to, me, mc.getEntityRenderDispatcher().getPackedLightCoords(me, partial));
        });
    }
}
