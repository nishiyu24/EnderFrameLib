package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.server.ServerTargetSyncHandler.NbtPathFilter;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 1 tick の間だけ使う、エンティティの値のコピー（EF3-3）。同じエンティティを何人が見ていても、NBT へ書き出すのは 1 度だけにする。よく使う値は書き出さずに
 * 読む。以前は見る人ごとに全てのエンティティを丸ごと書き出していた（プレイヤーなら持ち物も含む）。
 */
public final class EntityValues {
    private static final int MAX_VALUE_LENGTH = 256;

    private final Map<Entity, One> seen = new IdentityHashMap<>();
    private int saved;

    /** エンティティ {@code entity} の {@code paths} の値。読み出しを許していないパスと、数でも文字列でもないものは入れない。 */
    public Map<String, String> of(Entity entity, List<String> paths) {
        One one = seen.computeIfAbsent(entity, One::new);
        Map<String, String> out = new HashMap<>();
        for (String path : paths) {
            if (!NbtPathFilter.isRootAllowed(path, entity instanceof Player)) continue;
            one.read.computeIfAbsent(path, one::read).ifPresent(value -> out.put(path, value));
        }
        return out;
    }

    /** NBT へ書き出した回数。 */
    public int saved() {
        return saved;
    }

    private final class One {
        final Entity entity;
        final Map<String, Optional<String>> read = new HashMap<>();
        @Nullable CompoundTag nbt;

        One(Entity entity) {
            this.entity = entity;
        }

        /** ほかの MOD のエンティティが、読む途中で例外を投げたら、その値は「無い」とする（EF1-18）。 */
        Optional<String> read(String path) {
            try {
                Optional<Tag> direct = entity instanceof LivingEntity living ? direct(living, path) : null;
                if (direct != null) return direct.map(EntityValues::text);
                if (nbt == null) {
                    nbt = new CompoundTag(); // 書き出せないエンティティを、同じ tick に何度も試さない
                    nbt = entity.saveWithoutId(new CompoundTag());
                    saved++;
                }
                return Optional.ofNullable(text(find(nbt, path)));
            } catch (RuntimeException | LinkageError e) {
                ModCode.failed(entity, "reading the values", "pages do not get them", e);
                return Optional.empty();
            }
        }
    }

    /**
     * NBT へ書き出さずに読む値。書き出したときと同じ形にする（{@code EntityValuesGameTest} が全ての種類で比べる）。書き出しても入らない値は
     * 空の {@link Optional}、ここで読めないパスは null。
     */
    private static @Nullable Optional<Tag> direct(LivingEntity entity, String path) {
        return switch (path) {
            case "Health" -> Optional.of(FloatTag.valueOf(entity.getHealth()));
            case "AbsorptionAmount" -> Optional.of(FloatTag.valueOf(entity.getAbsorptionAmount()));
            case "Air" -> Optional.of(ShortTag.valueOf((short) entity.getAirSupply()));
            case "Fire" -> Optional.of(ShortTag.valueOf((short) entity.getRemainingFireTicks()));
            case "FallDistance" -> Optional.of(FloatTag.valueOf(entity.fallDistance));
            case "HurtTime" -> Optional.of(ShortTag.valueOf((short) entity.hurtTime));
            case "DeathTime" -> Optional.of(ShortTag.valueOf((short) entity.deathTime));
            case "Invulnerable" -> Optional.of(ByteTag.valueOf(entity.isInvulnerable()));
            case "PortalCooldown" -> Optional.of(IntTag.valueOf(entity.getPortalCooldown()));
            case "CustomName" -> Optional.ofNullable(entity.getCustomName())
                    .map(name -> StringTag.valueOf(Component.Serializer.toJson(name, entity.registryAccess())));
            case "CustomNameVisible" -> onlyIf(entity.isCustomNameVisible());
            case "Silent" -> onlyIf(entity.isSilent());
            case "NoGravity" -> onlyIf(entity.isNoGravity());
            case "Glowing" -> onlyIf(entity.hasGlowingTag());
            case "NoAI" -> entity instanceof Mob mob ? onlyIf(mob.isNoAi()) : null;
            case "Age" -> entity instanceof AgeableMob mob ? Optional.of(IntTag.valueOf(mob.getAge())) : null;
            default -> null;
        };
    }

    /** 真のときだけ書かれる印。 */
    private static Optional<Tag> onlyIf(boolean set) {
        return set ? Optional.of(ByteTag.valueOf(true)) : Optional.empty();
    }

    static @Nullable Tag find(CompoundTag root, String path) {
        Tag current = root;
        for (String part : path.split("\\.")) {
            if (!(current instanceof CompoundTag tag) || !tag.contains(part)) return null;
            current = tag.get(part);
        }
        return current;
    }

    /** 数か文字列なら、その文字列。表と一覧は返さない（部分木を丸ごと送らない）。 */
    static @Nullable String text(@Nullable Tag tag) {
        if (!(tag instanceof NumericTag) && !(tag instanceof StringTag)) return null;
        String text = tag.getAsString();
        return text.length() > MAX_VALUE_LENGTH ? text.substring(0, MAX_VALUE_LENGTH) : text;
    }
}
