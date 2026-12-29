package com.nishiyu.enderframelib.mc;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiFunction;
import java.util.function.Supplier;

/** ワールドの保存を、1.21.1 の形（NBT の表へ書く・表から読む）で書けるようにする。 */
public abstract class McSavedData extends SavedData {

    public record Factory<T extends McSavedData>(Supplier<T> fresh, BiFunction<CompoundTag, HolderLookup.Provider, T> read, @Nullable DataFixTypes fixes) {}

    public abstract CompoundTag save(CompoundTag tag, HolderLookup.Provider registries);

    public static <T extends McSavedData> T open(SavedDataStorage storage, Factory<T> factory, String name) {
        return storage.computeIfAbsent(new SavedDataType<T>(Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, name.substring(name.indexOf('_') + 1)),
                level -> factory.fresh.get(),
                level -> CompoundTag.CODEC.xmap(tag -> factory.read.apply(tag, registries(level)), saved -> saved.save(new CompoundTag(), registries(level)))));
    }

    private static HolderLookup.Provider registries(@Nullable ServerLevel level) {
        return level != null ? level.registryAccess() : RegistryAccess.EMPTY;
    }
}
