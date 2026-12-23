package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 誰も画面を開いていない間の状態の変更も、ワールドの保存に回ること（EF1-8）。本物のチャンクの「保存が要る」の印で確かめる。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class StateSaveGameTest {

    private static final BlockPos AT = new BlockPos(1, 2, 1);

    @GameTest(template = "empty_floor", batch = "state_save", timeoutTicks = 100)
    public static void changesWithoutViewersMarkTheChunkForSaving(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.BARREL);
        BlockEntity be = helper.getBlockEntity(AT);
        UIState state = UIStateManager.getOrCreateBlockEntityState("enderframelib:save_test", be);
        state.set("progress", 1);
        LevelChunk chunk = helper.getLevel().getChunkAt(helper.absolutePos(AT));
        helper.runAfterDelay(5, () -> chunk.setUnsaved(false));
        helper.runAfterDelay(6, () -> {
            helper.assertFalse(chunk.isUnsaved(), "the chunk must be clean before the change");
            state.set("progress", 2);
        });
        helper.runAfterDelay(9, () -> {
            helper.assertTrue(chunk.isUnsaved(), "a change without viewers was not marked for saving");
            state.close();
            helper.succeed();
        });
    }
}
