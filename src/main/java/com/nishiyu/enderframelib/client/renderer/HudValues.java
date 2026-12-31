package com.nishiyu.enderframelib.client.renderer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.nishiyu.enderframelib.client.TemplateUse;
import com.nishiyu.enderframelib.client.WatchedEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** HUD と追跡表示の雛形へコピーする値を、クライアントのエンティティとブロックから集める（Minecraft のスレッド）。 */
final class HudValues {
    private static final int TICKS_PER_SECOND = 20;

    private HudValues() {}

    /** 追跡表示の板 1 枚の値。{@code paths} は、サーバーから届く値のうち使うもの。 */
    static Map<String, String> tracked(LivingEntity entity, TemplateUse use, List<String> paths) {
        Map<String, String> out = new HashMap<>();
        living(entity, use, out);
        Map<String, String> sent = WatchedEntities.of(entity.getId());
        for (String path : paths) if (sent.containsKey(path)) out.put("nbt." + path, sent.get(path));
        return out;
    }

    /** 照準の先の値（何も無ければ空）。 */
    static Map<String, String> target(Minecraft mc, TemplateUse use) {
        Map<String, String> out = new HashMap<>();
        @Nullable HitResult hit = mc.hitResult;
        if (hit == null || hit.getType() == HitResult.Type.MISS) return out;
        if (hit instanceof EntityHitResult at && at.getEntity() instanceof LivingEntity living) {
            living(living, use, out);
            out.put("is_on_fire", String.valueOf(living.isOnFire()));
            out.put("type", "entity");
            out.put("is_entity", "true");
        } else if (hit instanceof BlockHitResult at && mc.level != null) {
            BlockState state = mc.level.getBlockState(at.getBlockPos());
            out.put("name", state.getBlock().getName().getString());
            out.put("icon", "minecraft:" + BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
            out.put("hardness", String.valueOf(state.getDestroySpeed(mc.level, at.getBlockPos())));
            out.put("type", "block");
            out.put("is_block", "true");
        }
        WatchedEntities.target().forEach((path, value) -> out.put("nbt." + path, value));
        return out;
    }

    private static void living(LivingEntity entity, TemplateUse use, Map<String, String> out) {
        out.put("name", entity.getDisplayName().getString());
        out.put("hp", String.valueOf((int) entity.getHealth()));
        out.put("max_hp", String.valueOf((int) entity.getMaxHealth()));
        out.put("hp_percent", String.valueOf(Math.round((entity.getHealth() / Math.max(1f, entity.getMaxHealth())) * 100)));
        out.put("armor", String.valueOf(entity.getArmorValue()));
        if (!use.effects()) return;
        String effects = effects(entity.getActiveEffects(), use.durations());
        if (effects == null) return;
        out.put("active_effects", effects);
        out.put("nbt.active_effects", effects);
    }

    /** 効果の一覧の JSON（無ければ null）。残り時間は秒（切り上げ。終わらない効果は -1）。 */
    private static @Nullable String effects(Iterable<MobEffectInstance> active, boolean durations) {
        JsonArray out = new JsonArray();
        for (MobEffectInstance effect : active) {
            ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value());
            if (id == null) continue;
            out.add(effect(id.toString(), effect.getAmplifier(), durations ? effect.getDuration() : null));
        }
        return out.isEmpty() ? null : out.toString();
    }

    /** 効果 1 つの行。{@code ticks} は残り時間（渡さないなら null）。 */
    static JsonObject effect(String id, int amplifier, @Nullable Integer ticks) {
        JsonObject row = new JsonObject();
        row.addProperty("id", id);
        row.addProperty("amplifier", amplifier);
        if (ticks != null) row.addProperty("duration", ticks < 0 ? -1 : Math.ceilDiv(ticks, TICKS_PER_SECOND));
        return row;
    }
}
