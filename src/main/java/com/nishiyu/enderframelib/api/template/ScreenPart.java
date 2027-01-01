package com.nishiyu.enderframelib.api.template;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/**
 * 1 つのブロックが、画面のどこにあるか: 左下のブロック（master）から、正面から見て右へ {@code column}、上へ {@code row}。画面の大きさも持つ。
 *
 * <p>ワールドへは、場所でなくこの形で保存する。前は左下の場所をワールドの座標で保存したので、コピーしたブロックが元の画面の一部のつもりになり、
 * 壊すと元の画面が消えた（EF2-21）。</p>
 */
record ScreenPart(int column, int row, int width, int height) {

    /** 保存の形の番号（{@code ScreenFormat}）。番号の無いものは、左下の場所をワールドの座標（{@code Master}）で保存した、前の形。 */
    private static final int FORMAT = 2;

    /** 1 つのブロックだけの画面。 */
    static final ScreenPart ALONE = new ScreenPart(0, 0, 1, 1);

    /** 左下が {@code master} の画面の中の、{@code pos} のブロック。その画面に入らない場所なら {@link #ALONE}。 */
    static ScreenPart at(BlockPos pos, BlockPos master, Direction facing, int width, int height) {
        Direction right = facing.getCounterClockWise();
        int column = (pos.getX() - master.getX()) * right.getStepX() + (pos.getZ() - master.getZ()) * right.getStepZ();
        ScreenPart part = of(column, pos.getY() - master.getY(), width, height);
        return part.master(pos, facing).equals(master) ? part : ALONE;
    }

    /** 保存してあった値から作る。この MOD が作らない値（{@link EnderScreenBlockEntity#MAX_SIZE} を超える・画面の外）なら {@link #ALONE}。 */
    static ScreenPart of(int column, int row, int width, int height) {
        boolean inside = column >= 0 && column < width && width <= EnderScreenBlockEntity.MAX_SIZE && row >= 0 && row < height && height <= EnderScreenBlockEntity.MAX_SIZE;
        return inside ? new ScreenPart(column, row, width, height) : ALONE;
    }

    /** {@code pos} にある、{@code facing} を向いたブロックの保存を読む。前の形なら、左下の場所がこのブロックを含む画面のものかも確かめる。 */
    static ScreenPart load(CompoundTag tag, BlockPos pos, Direction facing) {
        int width = tag.getInt("W"), height = tag.getInt("H");
        if (tag.getInt("ScreenFormat") >= FORMAT) return of(tag.getInt("Column"), tag.getInt("Row"), width, height);
        return tag.contains("Master") ? at(pos, BlockPos.of(tag.getLong("Master")), facing, width, height) : ALONE;
    }

    void save(CompoundTag tag) {
        tag.putInt("ScreenFormat", FORMAT);
        tag.putInt("Column", column);
        tag.putInt("Row", row);
        tag.putInt("W", width);
        tag.putInt("H", height);
    }

    /** {@code pos} にあるこのブロックから見た、左下のブロックの場所。 */
    BlockPos master(BlockPos pos, Direction facing) {
        return pos.relative(facing.getClockWise(), column).below(row);
    }
}
