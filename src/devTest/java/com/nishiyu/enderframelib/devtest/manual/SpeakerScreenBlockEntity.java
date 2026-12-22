package com.nishiyu.enderframelib.devtest.manual;

import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * スピーカーへ結べる画面のブロックエンティティ（M6f-7H-7。開発の起動だけ。{@link ManualSamples}）。配布の MOD のディスプレイブロックは
 * スピーカーを結ばない（{@code WebScreenBlockEntity#getLinkedSpeakers} は MOD を使う側の口）ので、音の出どころがスピーカーへ移ることを
 * ゲームの中で確かめるためにだけ置く。結んだ位置は NBT に残り、ブロックの更新でクライアントへ届く。
 */
public class SpeakerScreenBlockEntity extends EnderScreenBlockEntity {
    private final List<BlockPos> speakers = new ArrayList<>();

    public SpeakerScreenBlockEntity(BlockPos pos, BlockState state) {
        super(ManualSamples.SPEAKER_SCREEN_ENTITY, pos, state);
    }

    @Override
    public int getPixelsPerBlock() {
        return 384;
    }

    @Override
    public List<BlockPos> getLinkedSpeakers() {
        return List.copyOf(speakers);
    }

    /** 結ぶスピーカーを {@code positions} にする（空なら外す）。サーバーで呼ぶとクライアントへ送る。 */
    public void setLinkedSpeakers(List<BlockPos> positions) {
        speakers.clear();
        speakers.addAll(positions);
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (BlockPos p : speakers) list.add(NbtUtils.writeBlockPos(p));
        tag.put("Speakers", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        speakers.clear();
        for (Tag t : tag.getList("Speakers", Tag.TAG_INT_ARRAY)) {
            if (t instanceof net.minecraft.nbt.IntArrayTag a && a.size() == 3) {
                speakers.add(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
            }
        }
    }
}
