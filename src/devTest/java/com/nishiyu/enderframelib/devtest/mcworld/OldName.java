package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.List;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * 前の版の中のワールドの続き。次元が 1 つで {@code mcworld:inner} という名前だったので、その名前で保存してある場所を、オーバーワールドに読み替える。
 * 人の記録（居る所・寝床・倒れた所・持っているコンパス）と地図は読むときに、村人の覚えている場所はワールドに出るときに直す。
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class OldName {
    static final ResourceLocation NAME = ResourceLocation.fromNamespaceAndPath(McWorld.NAMESPACE, "inner");
    /** 地図の読み方。 */
    static final SavedData.Factory<MapItemSavedData> MAPS = new SavedData.Factory<>(MapItemSavedData.factory().constructor(), (tag, registries) -> MapItemSavedData.load(fix(tag), registries),
            DataFixTypes.SAVED_DATA_MAP_DATA);
    private static final List<MemoryModuleType<GlobalPos>> PLACES = List.of(MemoryModuleType.HOME, MemoryModuleType.JOB_SITE, MemoryModuleType.POTENTIAL_JOB_SITE, MemoryModuleType.MEETING_POINT,
            MemoryModuleType.LIKED_NOTEBLOCK_POSITION);

    private OldName() {}

    /** {@code tag} の中の古い名前を、全て書き替える。 */
    static CompoundTag fix(CompoundTag tag) {
        for (String k : List.copyOf(tag.getAllKeys())) tag.put(k, fixed(tag.get(k)));
        return tag;
    }

    private static Tag fixed(Tag t) {
        if (t instanceof CompoundTag c) return fix(c);
        if (t instanceof ListTag l) l.replaceAll(OldName::fixed);
        return t instanceof StringTag s && s.getAsString().equals(NAME.toString()) ? StringTag.valueOf(Level.OVERWORLD.location().toString()) : t;
    }

    /** 直さないと、村人は寝床と仕事場を「別の次元にある」と思い続ける。 */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent e) {
        if (!e.loadedFromDisk() || !(e.getLevel() instanceof InnerLevel l) || !(e.getEntity() instanceof LivingEntity body)) return;
        var brain = body.getBrain();
        for (var place : PLACES) {
            if (!brain.checkMemory(place, MemoryStatus.VALUE_PRESENT)) continue;
            GlobalPos at = brain.getMemory(place).orElseThrow();
            if (at.dimension().location().equals(NAME)) brain.setMemory(place, GlobalPos.of(l.dimension(), at.pos()));
        }
    }
}
