package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.ServerTargetSyncHandler.NbtPathFilter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 1 人のプレイヤーが頼んだ値と、最後に送った値（EF3-3）。何を頼まれても、読む範囲と数はサーバーの設定まで。 */
public final class EntityWatch {
    /** 照準の先を見る距離（ブロック）。 */
    private static final double REACH = 20;

    private final List<String> target;
    private final List<EntitiesAround> around;
    private boolean fresh = true;
    private Map<String, String> sentTarget = Map.of();
    private Map<Integer, Map<String, String>> sentEntities = Map.of();

    public EntityWatch(WatchEntitiesC2SPacket asked) {
        target = NbtPathFilter.sanitize(asked.target());
        List<EntitiesAround> checked = new ArrayList<>();
        for (EntitiesAround a : asked.around()) {
            List<String> paths = NbtPathFilter.sanitize(a.paths());
            if (a.radius() > 0 && !paths.isEmpty()) checked.add(new EntitiesAround(a.kind(), a.radius(), paths)); // 数でない半径もここで落ちる
        }
        around = List.copyOf(checked);
    }

    boolean isEmpty() {
        return target.isEmpty() && around.isEmpty();
    }

    /** 今の値のうち、前に返したものと違う分（無ければ null）。{@code values} は、同じ tick の全員で使い回す。 */
    public @Nullable EntityValuesS2CPacket next(ServerPlayer player, EntityValues values) {
        // 運営が切ったら、何も見えないことにする（前に送った値を消させ、入れ直せばまた送る。クライアントは頼み直さない）
        ServerSettings settings = ServerSettings.now();
        Map<String, String> nowTarget = target.isEmpty() || !settings.entityValues() ? Map.of() : lookedAt(player, values);
        Map<Integer, Map<String, String>> now = settings.entityValues() ? nearby(player, values, settings) : Map.of();

        Map<Integer, Map<String, String>> changed = new HashMap<>();
        now.forEach((id, read) -> {
            if (!read.equals(sentEntities.get(id))) changed.put(id, read);
        });
        for (int id : sentEntities.keySet()) if (!now.containsKey(id)) changed.put(id, Map.of());
        Optional<Map<String, String>> newTarget = nowTarget.equals(sentTarget) ? Optional.empty() : Optional.of(nowTarget);

        boolean first = fresh;
        fresh = false;
        sentTarget = nowTarget;
        sentEntities = now;
        return first || newTarget.isPresent() || !changed.isEmpty() ? new EntityValuesS2CPacket(first, newTarget, changed) : null;
    }

    /** 周りのエンティティの番号 → 値（値の無いエンティティは入れない）。 */
    private Map<Integer, Map<String, String>> nearby(ServerPlayer player, EntityValues values, ServerSettings settings) {
        Map<Integer, Map<String, String>> out = new HashMap<>();
        for (EntitiesAround a : around) {
            List<LivingEntity> found = new ArrayList<>(player.level().getEntitiesOfClass(a.kind().type(),
                    player.getBoundingBox().inflate(Math.min(a.radius(), settings.entityRadius())), e -> e != player));
            if (found.size() > settings.maxEntities()) {
                found.sort(Comparator.comparingDouble(player::distanceToSqr));
                found = found.subList(0, settings.maxEntities());
            }
            for (LivingEntity entity : found) {
                Map<String, String> read = values.of(entity, a.paths());
                if (!read.isEmpty()) out.computeIfAbsent(entity.getId(), id -> new HashMap<>()).putAll(read);
            }
        }
        return out;
    }

    /** 照準の先のエンティティかブロックエンティティの値（どちらも無ければ空）。 */
    private Map<String, String> lookedAt(ServerPlayer player, EntityValues values) {
        HitResult wall = player.pick(REACH, 1.0F, false); // エンティティは、手前のブロックまで（何も無ければ REACH の先まで）で探す
        Vec3 eye = player.getEyePosition(), end = wall.getLocation();
        AABB path = player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0D);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, eye, end, path, e -> !e.isSpectator() && e.isPickable(), eye.distanceToSqr(end));
        if (entity != null) return values.of(entity.getEntity(), target);

        if (!(wall instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) return Map.of();
        BlockEntity machine = player.level().getBlockEntity(block.getBlockPos());
        if (machine == null) return Map.of();
        CompoundTag nbt;
        try {
            nbt = machine.saveWithoutMetadata(player.registryAccess()); // 読める範囲は許可の一覧が決めるので、余計な鍵を足さない方を使う
        } catch (RuntimeException | LinkageError e) { // ほかの MOD のブロック（EF1-18）
            ModCode.failed(machine, "reading the values", "pages do not get them", e);
            return Map.of();
        }
        Map<String, String> out = new HashMap<>();
        for (String name : target) {
            String value = NbtPathFilter.isRootAllowed(name, false) ? EntityValues.text(EntityValues.find(nbt, name)) : null;
            if (value != null) out.put(name, value);
        }
        return out;
    }
}
