package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 誰も画面を開いていない間の状態の変更も、ワールドの保存に回ること（EF1-8）。画面のブロックが「変わった」と知らせた回数で確かめる。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class StateSaveGameTest {

    private static final BlockPos AT = new BlockPos(1, 2, 1);

    @GameTest(template = "empty_floor", batch = "state_save", timeoutTicks = 100)
    public static void changesWithoutViewersMarkTheChunkForSaving(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.BARREL);
        // チャンクの「要保存」は見ない。明るさの計算も、別のスレッドから付ける
        int[] marked = {0};
        BlockEntity be = new BarrelBlockEntity(helper.absolutePos(AT), helper.getBlockState(AT)) {
            @Override
            public void setChanged() {
                marked[0]++;
                super.setChanged();
            }
        };
        helper.getLevel().setBlockEntity(be);
        UIState state = UIStateManager.getOrCreateBlockEntityState("enderframelib:save_test", be);
        state.set("progress", 1);
        int[] before = {0};
        helper.runAfterDelay(6, () -> {
            before[0] = marked[0];
            state.set("progress", 2);
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(marked[0] > before[0], "a change without viewers was not marked for saving");
            state.close();
            helper.succeed();
        });
    }
}
