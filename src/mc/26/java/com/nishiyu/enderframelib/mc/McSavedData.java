package com.nishiyu.enderframelib.mc;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * ワールドの保存を、1.21.1 の形（NBT の表へ書く・表から読む）で書けるようにする。置き場所は 26 の決まりに従うので、1.21.1 と違う
 * （{@code data/enderframelib_displays.dat} → {@code dimensions/minecraft/overworld/data/enderframelib/displays.dat}）。
 */
public abstract class McSavedData extends SavedData {

    public record Factory<T extends McSavedData>(Supplier<T> fresh, BiFunction<CompoundTag, HolderLookup.Provider, T> read, @Nullable DataFixTypes fixes) {}

    public abstract CompoundTag save(CompoundTag tag, HolderLookup.Provider registries);

    public static <T extends McSavedData> T open(SavedDataStorage storage, Factory<T> factory, String name) {
        return storage.computeIfAbsent(new SavedDataType<T>(Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, name.substring(name.indexOf('_') + 1)),
                level -> first(level, factory, name),
                level -> CompoundTag.CODEC.xmap(tag -> factory.read.apply(tag, registries(level)), saved -> saved.save(new CompoundTag(), registries(level)))));
    }

    /** まだ保存が無いワールドの最初の中身: 1.21.1 の保存があれば、それを引き継ぐ（Minecraft は、MOD の保存を移さない）。元のファイルは残す。 */
    private static <T extends McSavedData> T first(@Nullable ServerLevel level, Factory<T> factory, String name) {
        Path old = level == null ? null : level.getServer().getWorldPath(LevelResource.DATA).resolve(name + ".dat");
        if (old != null && Files.isRegularFile(old)) {
            try {
                T kept = factory.read.apply(NbtIo.readCompressed(old, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data"), registries(level));
                EnderFrameLib.LOGGER.info("Took over {} of an older Minecraft version", old.getFileName());
                return kept;
            } catch (IOException | RuntimeException e) {
                EnderFrameLib.LOGGER.error("Could not read {} of an older Minecraft version; starting empty and leaving the file as it is", old, e);
            }
        }
        return factory.fresh.get();
    }

    private static HolderLookup.Provider registries(@Nullable ServerLevel level) {
        return level != null ? level.registryAccess() : RegistryAccess.EMPTY;
    }
}
