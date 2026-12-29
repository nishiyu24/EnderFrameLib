package com.nishiyu.enderframelib.api.template;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** 保存と読み込みを、1.21.1 の形（NBT の表）で書けるようにする。表の項目はそのまま並べるので、1.21.1 のワールドの画面も読める。 */
abstract class McBlockEntity extends BlockEntity {
    private static final MapCodec<CompoundTag> WHOLE = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    McBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    protected final void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, level != null ? level.registryAccess() : RegistryAccess.EMPTY);
        out.store(WHOLE, tag);
    }

    @Override
    protected final void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        loadAdditional(in.read(WHOLE).orElseGet(CompoundTag::new), in.lookup());
    }

    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {}

    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {}

    /** 壊すとき（1.21.1 では {@code Block.onRemove} が呼ぶ）。 */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null && !level.isClientSide()) onScreenBlockBreaking();
        super.preRemoveSideEffects(pos, state);
    }

    abstract void onScreenBlockBreaking();
}
