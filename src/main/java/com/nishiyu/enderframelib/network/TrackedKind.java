package com.nishiyu.enderframelib.network;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/** 追跡表示が相手にするエンティティの種類（{@code data-tracker-type}）。クライアントとサーバーが同じ表で選ぶ。 */
public enum TrackedKind {
    LIVING(LivingEntity.class),
    PLAYER(Player.class),
    MONSTER(Monster.class),
    ANIMAL(Animal.class);

    private final Class<? extends LivingEntity> type;

    TrackedKind(Class<? extends LivingEntity> type) {
        this.type = type;
    }

    public Class<? extends LivingEntity> type() {
        return type;
    }

    /** 名前 {@code name} の種類（知らない名前なら全ての生き物）。 */
    public static TrackedKind named(String name) {
        for (TrackedKind kind : values()) if (kind.name().equals(name.trim().toUpperCase(Locale.ROOT))) return kind;
        return LIVING;
    }
}
