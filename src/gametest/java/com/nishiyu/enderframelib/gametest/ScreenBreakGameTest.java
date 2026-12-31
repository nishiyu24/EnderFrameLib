package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** 画面のブロックは、手で壊しても、コマンドで消しても、ページを残さない（EF7-3）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ScreenBreakGameTest {
    private static final String PAGE = "enderframelib:animation_test", ID = "break_board";

    @GameTest(template = "empty_floor", batch = "screen_break", timeoutTicks = 100)
    public static void aScreenRemovedByACommandClosesItsPage(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 1)), beside = at.west();
        // 端から消す・親のブロックだけ・隣のブロックだけ・ほかのブロックに替える
        for (String command : List.of("fill " + text(beside) + " " + text(at) + " air", "setblock " + text(at) + " air", "setblock " + text(beside) + " air",
                "setblock " + text(at) + " stone")) {
            TestScreens.place(helper.getLevel(), at, Direction.NORTH, 2, 1);
            run(helper, "ef screen load " + text(at) + " " + PAGE + " 96 64 " + ID);
            if (!UIStateManager.pageIds().contains(ID)) bad.add(command + " の前に、画面のページが無い");
            run(helper, command);
            if (UIStateManager.pageIds().contains(ID)) bad.add(command + " の後に、ページが残った");
            for (BlockPos rest : List.of(at, beside)) {
                if (helper.getLevel().getBlockEntity(rest) instanceof EnderScreenBlockEntity screen && screen.getScreenWidth() != 1) bad.add(command + " の後に、残りのブロックが画面のまま");
            }
            run(helper, "fill " + text(beside) + " " + text(at) + " air");
            run(helper, "ef session clear_all");
        }
        helper.assertTrue(bad.isEmpty(), bad.size() + " 件: " + String.join(" ／ ", bad));
        helper.succeed();
    }

    private static String text(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    private static void run(GameTestHelper helper, String command) {
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
