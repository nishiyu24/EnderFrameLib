package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

/**
 * 目から見た向きごとの、向こうに見える地形か空の色（表示の値）の見積もり。雨や煙の重ね方を、向こうの色に合わせるのに使う（{@link ThingScene#over}）。初めと、
 * 遠くへ移ったときに全ての向きを 1 度ずつ調べ、後は毎フレーム、画面の中の数か所（と、画面の外も含む {@link #ROUND} か所）だけを調べて、向きのマス（正八面体の展開図）へならして入れる。
 */
final class Backdrop {
    /** マスの 1 辺の数。 */
    static final int N = 32;
    /** 1 フレームに画面の中を調べる数と、向きを問わず順に調べる数、その遠さ（ブロック）。 */
    private static final int RAYS = 14, ROUND = 2, REACH = 64;
    /** 1 フレームにこれより動いたら、全て調べ直す（ブロック）。 */
    private static final double JUMP = 8;

    private final Minecraft mc = Minecraft.getInstance();
    private final BlockAtlas atlas;
    /** {@code 0xAARRGGBB}（0 = まだ調べていない）。 */
    private final int[] cells = new int[N * N];
    /** ブロックの、面ごとの最初の四角形（無ければ null）。 */
    private final Map<BlockState, BakedQuad[]> faces = new IdentityHashMap<>();
    private int turn, round;
    private double x = Double.NaN, y, z;

    Backdrop(BlockAtlas atlas) { this.atlas = atlas; }

    /** 続きを調べ、今のマスのコピーを返す（Minecraft のスレッド）。 */
    int[] look(ClientLevel level, Eye eye) {
        float high = (float) Math.tan(Math.toRadians(eye.fov()) / 2) * 1.1f;
        Vector3f way = new Vector3f();
        double dx = eye.x() - x, dy = eye.y() - y, dz = eye.z() - z;
        boolean jumped = !(dx * dx + dy * dy + dz * dz < JUMP * JUMP);
        x = eye.x();
        y = eye.y();
        z = eye.z();
        for (int i = 0; i < (jumped ? N * N : ROUND); i++) {
            round = (round + 389) % (N * N); // マスの数と互いに素（近くのマスが続かない）
            cells[round] = soften(jumped ? 0 : cells[round], color(level, eye, way(round, way)));
        }
        for (int i = 0; i < RAYS; i++) {
            turn = turn + 1 & 0xFFFF;
            double a = turn * 0.7548776662466927 % 1, b = turn * 0.5698402909980532 % 1; // 画面をむらなく回る点の列
            way.set((float) (a * 2 - 1) * high * eye.aspect(), (float) (b * 2 - 1) * high, -1).normalize().rotate(eye.rotation());
            int at = cell(way);
            cells[at] = soften(cells[at], color(level, eye, way));
        }
        return cells.clone();
    }

    private int color(ClientLevel level, Eye eye, Vector3f way) {
        Vec3 from = new Vec3(eye.x(), eye.y(), eye.z()), to = from.add(way.x * REACH, way.y * REACH, way.z * REACH);
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, eye.water() ? ClipContext.Fluid.NONE : ClipContext.Fluid.ANY, CollisionContext.empty()));
        float[] fog = eye.fog(), c;
        float haze;
        if (hit.getType() == HitResult.Type.MISS) {
            c = eye.sky().rgb();
            haze = eye.sky().kind() == 1 ? 1 - Math.clamp(way.y * 3, 0f, 1f) : 1;
        } else {
            c = face(level, eye, hit);
            haze = Math.clamp(((float) hit.getLocation().distanceTo(from) - fog[3]) / Math.max(1e-3f, fog[4] - fog[3]), 0f, 1f);
        }
        return 0xFF000000 | Srgb.rgb(c[0] + (fog[0] - c[0]) * haze, c[1] + (fog[1] - c[1]) * haze, c[2] + (fog[2] - c[2]) * haze);
    }

    private float[] face(ClientLevel level, Eye eye, BlockHitResult hit) {
        BlockPos p = hit.getBlockPos();
        Direction side = hit.getDirection();
        BlockState state = level.getBlockState(p);
        TextureAtlasSprite sprite;
        int tint = -1;
        if (state.getBlock() instanceof LiquidBlock) {
            FluidState fluid = state.getFluidState();
            var look = IClientFluidTypeExtensions.of(fluid);
            sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(look.getStillTexture(fluid, level, p));
            tint = look.getTintColor(fluid, level, p);
        } else {
            BakedQuad q = faces.computeIfAbsent(state, this::quads)[side.get3DDataValue()];
            sprite = q == null ? mc.getBlockRenderer().getBlockModel(state).getParticleIcon(ModelData.EMPTY) : q.getSprite();
            if (q != null && q.isTinted()) tint = mc.getBlockColors().getColor(state, level, p, q.getTintIndex());
        }
        int n = atlas.find((sprite.getU0() + sprite.getU1()) / 2, (sprite.getV0() + sprite.getV1()) / 2), light = LevelRenderer.getLightColor(level, p.relative(side));
        float shade = level.getShade(side, true);
        float[] c = n < 0 ? new float[] {0.5f, 0.5f, 0.5f} : new float[] {atlas.sprites[n].r, atlas.sprites[n].g, atlas.sprites[n].b};
        for (int j = 0; j < 3; j++) c[j] *= (tint >> 16 - j * 8 & 255) / 255f * shade * ThingScene.light(eye.light(), light, j);
        return c;
    }

    private BakedQuad[] quads(BlockState state) {
        BakedModel model = mc.getBlockRenderer().getBlockModel(state);
        BakedQuad[] out = new BakedQuad[6];
        for (Direction d : Direction.values()) {
            List<BakedQuad> own = model.getQuads(state, d, RandomSource.create(42), ModelData.EMPTY, null);
            if (own.isEmpty()) own = model.getQuads(state, null, RandomSource.create(42), ModelData.EMPTY, null);
            out[d.get3DDataValue()] = own.isEmpty() ? null : own.getFirst();
        }
        return out;
    }

    /** 前の値へ 1/3 だけ混ぜる（マスの中の細かい違いをならす）。 */
    private static int soften(int old, int now) {
        if (old == 0) return now;
        int out = 0xFF000000;
        for (int k = 0; k < 24; k += 8) out |= ((old >> k & 255) * 2 + (now >> k & 255) + 1) / 3 << k;
        return out;
    }

    // ------------------------------------------------------------------ 向きのマス

    private static float across(float x, float y, float z) {
        float s = 1 / Math.max(1e-6f, Math.abs(x) + Math.abs(y) + Math.abs(z)), u = x * s;
        return ((y >= 0 ? u : (1 - Math.abs(z * s)) * Math.copySign(1, u)) + 1) / 2 * N;
    }

    private static float down(float x, float y, float z) { return across(z, y, x); }

    /** マスの真ん中の向き。 */
    static Vector3f way(int cell, Vector3f out) {
        float u = (cell % N + 0.5f) / N * 2 - 1, v = (cell / N + 0.5f) / N * 2 - 1, y = 1 - Math.abs(u) - Math.abs(v);
        return (y >= 0 ? out.set(u, y, v) : out.set((1 - Math.abs(v)) * Math.copySign(1, u), y, (1 - Math.abs(u)) * Math.copySign(1, v))).normalize();
    }

    static int cell(Vector3f way) { return Math.clamp((int) down(way.x, way.y, way.z), 0, N - 1) * N + Math.clamp((int) across(way.x, way.y, way.z), 0, N - 1); }

    /** {@link #look} のマス {@code cells} から、向き（長さは問わない）の色を、周りの 4 つをならして {@code out} へ。1 つも調べていなければ偽。 */
    static boolean at(int[] cells, float x, float y, float z, float[] out) {
        float u = across(x, y, z) - 0.5f, v = down(x, y, z) - 0.5f, sum = 0;
        int cu = (int) Math.floor(u), cv = (int) Math.floor(v);
        out[0] = out[1] = out[2] = 0;
        for (int k = 0; k < 4; k++) {
            int px = cu + (k & 1), py = cv + (k >> 1), c = cells[Math.clamp(py, 0, N - 1) * N + Math.clamp(px, 0, N - 1)];
            if (c == 0) continue;
            float w = (1 - Math.abs(u - px)) * (1 - Math.abs(v - py)) + 1e-4f;
            sum += w;
            for (int j = 0; j < 3; j++) out[j] += (c >> 16 - j * 8 & 255) / 255f * w;
        }
        for (int j = 0; j < 3 && sum > 0; j++) out[j] /= sum;
        return sum > 0;
    }
}
