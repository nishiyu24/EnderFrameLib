package com.nishiyu.enderframelib.api.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

/** 画面のブロックの保存の形（EF2-21）: 左下のブロックを、ワールドの座標でなく、画面の中の場所で覚える。 */
class ScreenPartTest {
    private static final BlockPos MASTER = new BlockPos(-7, 70, 12), FAR = new BlockPos(1000, -60, -3000);

    /** どの向きの画面でも、どのブロックからも同じ左下を指し、別の場所へ移しても、そこでの左下を指す。 */
    @Test
    void everyPartFindsTheMasterWhereverTheScreenIs() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int column = 0; column < 3; column++) {
                for (int row = 0; row < 2; row++) {
                    BlockPos pos = MASTER.relative(facing.getCounterClockWise(), column).above(row);
                    ScreenPart part = ScreenPart.at(pos, MASTER, facing, 3, 2);
                    assertEquals(new ScreenPart(column, row, 3, 2), part, facing + " " + column + "," + row);
                    assertEquals(MASTER, part.master(pos, facing));
                    assertEquals(MASTER.offset(FAR), part.master(pos.offset(FAR), facing));
                }
            }
        }
    }

    /** 画面に入らない場所と、この MOD が作らない大きさは、1 つのブロックだけの画面として読む。 */
    @Test
    void whatIsNotInTheScreenStandsAlone() {
        for (BlockPos outside : new BlockPos[] {MASTER.west(3), MASTER.east(), MASTER.above(2), MASTER.below(), MASTER.north(), FAR}) {
            assertEquals(ScreenPart.ALONE, ScreenPart.at(outside, MASTER, Direction.NORTH, 3, 2), outside.toString());
        }
        int most = EnderScreenBlockEntity.MAX_SIZE;
        assertEquals(new ScreenPart(most - 1, 0, most, most), ScreenPart.of(most - 1, 0, most, most));
        for (int[] bad : new int[][] {{0, 0, most + 1, 1}, {0, 0, 1, Integer.MAX_VALUE}, {0, 0, 0, 1}, {0, 0, -3, 2}, {3, 0, 3, 2}, {-1, 0, 3, 2}, {0, 2, 3, 2}, {0, Integer.MIN_VALUE, 3, 2}}) {
            assertEquals(ScreenPart.ALONE, ScreenPart.of(bad[0], bad[1], bad[2], bad[3]));
        }
    }

    /** 番号の無い、前の版の保存（実物）: 同じ場所なら同じ画面、別の場所（コピー）なら 1 つだけの画面。次の保存からは、新しい形になる。 */
    @Test
    void theFormBeforeThisVersionIsRead() throws Exception {
        CompoundTag old = TagParser.parseTag("{CustomTemplate:\"enderframelib:state_test\",Drawn:1b,Facing:\"north\",H:2,Master:" + MASTER.asLong()
                + "L,State:{votes:3},StateTemplate:\"enderframelib:state_test\",W:3}");
        BlockPos end = MASTER.west(2).above();
        assertEquals(new ScreenPart(0, 0, 3, 2), ScreenPart.load(old, MASTER, Direction.NORTH));
        assertEquals(new ScreenPart(2, 1, 3, 2), ScreenPart.load(old, end, Direction.NORTH));
        assertEquals(ScreenPart.ALONE, ScreenPart.load(old, FAR, Direction.NORTH));
        assertEquals(ScreenPart.ALONE, ScreenPart.load(new CompoundTag(), FAR, Direction.NORTH));

        CompoundTag saved = new CompoundTag();
        ScreenPart.load(old, end, Direction.NORTH).save(saved, null);
        assertFalse(saved.contains("Master"), saved.toString());
        assertEquals(new ScreenPart(2, 1, 3, 2), ScreenPart.load(saved, FAR, Direction.NORTH), "a copy is the same part of another screen");
        // 前の版のデータを持つアイテムは、置いたブロックの新しい形に重ねて読まれる
        CompoundTag item = new CompoundTag();
        ScreenPart.ALONE.save(item, null);
        assertEquals(FAR, ScreenPart.load(item.merge(old), FAR, Direction.NORTH).master(FAR, Direction.NORTH));
        assertNull(ScreenPart.loadOldFacing(item), "the placed block faces the player, not where the old one did");
    }

    /** 前の形の向きは、ブロックの状態へ移すまで、そのまま保存し直す。移した後は、もう保存しない（EF2-22）。 */
    @Test
    void theFacingIsReadOnlyFromTheOldForm() throws Exception {
        for (String form : new String[] {"", "ScreenFormat:2,"}) {
            CompoundTag old = TagParser.parseTag("{" + form + "Facing:\"east\",Column:1,Row:0,W:2,H:1}");
            assertEquals(Direction.EAST, ScreenPart.loadOldFacing(old), form);
            CompoundTag again = new CompoundTag();
            new ScreenPart(1, 0, 2, 1).save(again, ScreenPart.loadOldFacing(old));
            assertEquals(Direction.EAST, ScreenPart.loadOldFacing(again), again.toString());
            assertEquals(new ScreenPart(1, 0, 2, 1), ScreenPart.load(again, FAR, Direction.EAST));
        }
        CompoundTag saved = new CompoundTag();
        ScreenPart.ALONE.save(saved, null);
        assertFalse(saved.contains("Facing"), saved.toString());
        for (String none : new String[] {"{}", "{Facing:\"up\"}", "{Facing:\"?\"}"}) assertNull(ScreenPart.loadOldFacing(TagParser.parseTag(none)), none);
    }

    /** 前の形の構造物を回すと、状態の回った分だけ、保存した向きも回る。 */
    @Test
    void anOldFacingTurnsWithTheBlock() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Direction from : Direction.Plane.HORIZONTAL) {
                assertEquals(facing, ScreenPart.turned(facing, from, from));
                assertEquals(facing.getClockWise(), ScreenPart.turned(facing, from, from.getClockWise()));
                assertEquals(facing.getOpposite(), ScreenPart.turned(facing, from, from.getOpposite()));
                assertEquals(facing.getCounterClockWise(), ScreenPart.turned(facing, from, from.getCounterClockWise()));
            }
        }
    }

    /** 左右を反転した画面では、右の端のブロックが左の端になる。2 回で元に戻る。 */
    @Test
    void aMirroredPartIsOnTheOtherSide() {
        ScreenPart corner = new ScreenPart(0, 1, 3, 2);
        assertEquals(new ScreenPart(2, 1, 3, 2), corner.mirrored());
        assertEquals(corner, corner.mirrored().mirrored());
        assertEquals(new ScreenPart(1, 0, 3, 2), new ScreenPart(1, 0, 3, 2).mirrored());
    }
}
