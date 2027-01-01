package com.nishiyu.enderframelib.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 今のワールドのエンティティを UUID で引く（Minecraft のスレッド）。クライアントのワールドが早く引けるのは番号だけなので、見つけた番号を覚える。番号は、
 * 読み込みから外れて戻ると替わる。覚えていない相手がいれば、全部を見て覚え直す（1 tick に 1 度まで）。
 */
final class EntityFinder {
    private final Map<UUID, Integer> numbers = new HashMap<>();
    private long looked = Long.MIN_VALUE;

    @Nullable Entity find(ClientLevel level, UUID id) {
        Entity known = known(level, id);
        if (known != null || looked == level.getGameTime()) return known;
        looked = level.getGameTime();
        numbers.clear();
        for (Entity each : level.entitiesForRendering()) numbers.put(each.getUUID(), each.getId());
        return known(level, id);
    }

    private @Nullable Entity known(ClientLevel level, UUID id) {
        Integer number = numbers.get(id);
        Entity entity = number != null ? level.getEntity(number) : null;
        return entity != null && entity.getUUID().equals(id) ? entity : null;
    }

    void clear() {
        numbers.clear();
        looked = Long.MIN_VALUE;
    }
}
