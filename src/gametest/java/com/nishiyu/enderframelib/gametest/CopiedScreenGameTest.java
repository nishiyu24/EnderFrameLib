package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.BlockScreens;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** コピーした画面のブロックは、元とは別の画面になり、壊しても元に触らない（EF2-21）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class CopiedScreenGameTest {
    private static final String TEMPLATE = "enderframelib:state_test", PAGE = "enderframelib:animation_test", BOARD = "copied_board";
    /** 元の画面の左下と、コピーの左下。北向きなので、右は西。 */
    private static final BlockPos FROM = new BlockPos(2, 1, 1), TO = new BlockPos(2, 4, 1);

    /** 画面のブロックを {@code from} の周りから {@code to} の周りへコピーする方法。 */
    private interface Copy { void run(GameTestHelper helper, BlockPos from, BlockPos to); }

    @GameTest(template = "empty_floor", batch = "copied_clone", timeoutTicks = 100)
    public static void aClonedScreenIsAScreenOfItsOwn(GameTestHelper helper) {
        eachHasItsOwnValues(helper, (h, from, to) -> clone(h, from.west(), from, to.west()));
    }

    @GameTest(template = "empty_floor", batch = "copied_structure", timeoutTicks = 100)
    public static void aScreenInAStructureIsAScreenOfItsOwn(GameTestHelper helper) {
        eachHasItsOwnValues(helper, (h, from, to) -> structure(h, from.west(), to.west()));
    }

    private static void eachHasItsOwnValues(GameTestHelper helper, Copy copy) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), to = helper.absolutePos(TO);
        EnderScreenBlockEntity original = TestScreens.place(level, from, Direction.NORTH, 2, 1);
        original.setCustomTemplateId(TEMPLATE);
        original.screenState().set("votes", 3);
        helper.startSequence()
                .thenExecute(() -> copy.run(helper, from, to))
                .thenIdle(2)
                .thenExecute(() -> {
                    EnderScreenBlockEntity copied = screen(helper, to, to, 2, 1);
                    screen(helper, to.west(), to, 2, 1);
                    helper.assertTrue(votes(copied) == 3, "the copy did not bring the values: " + votes(copied));
                    copied.screenState().set("votes", 5);
                    helper.assertTrue(votes(original) == 3, "the copy writes into the original");
                    level.removeBlock(to.west(), false); // コピーの、左下でない方
                    helper.assertTrue(!copied.isActive(), "the rest of the broken copy is still a screen");
                    screen(helper, from, from, 2, 1);
                    screen(helper, from.west(), from, 2, 1);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(votes(original) == 3, "breaking the copy changed the original: " + votes(original));
                    level.removeBlock(to, false);
                    copy.run(helper, from, to);
                })
                .thenIdle(2)
                .thenExecute(() -> level.removeBlock(from, false)) // 今度は、元を壊す
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(votes(screen(helper, to, to, 2, 1)) == 3, "breaking the original changed the copy");
                    finish(helper, from, to);
                });
    }

    /** ID を決めてあるページは、コピーも同じページを映す。最後の 1 枚が無くなるまで閉じない。 */
    @GameTest(template = "empty_floor", batch = "copied_page", timeoutTicks = 100)
    public static void aPageShownByTwoScreensStaysUntilBothAreGone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), to = helper.absolutePos(TO);
        EnderScreenBlockEntity original = TestScreens.place(level, from, Direction.NORTH, 2, 1);
        BlockScreens.show(original, ResourceLocation.parse(PAGE), 96, 64, BOARD);
        UIStateImpl page = UIStateManager.find(BOARD);
        page.set("votes", 3);
        helper.startSequence()
                .thenExecute(() -> clone(helper, from.west(), from, to.west()))
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(BOARD.equals(screen(helper, to, to, 2, 1).getSessionId()), "the copy shows another page");
                    level.removeBlock(to, false);
                    helper.assertTrue(UIStateManager.find(BOARD) == page && Integer.valueOf(3).equals(page.get("votes")), "breaking the copy closed the page of the original");
                    screen(helper, from, from, 2, 1);
                    clone(helper, from.west(), from, to.west());
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    level.removeBlock(from.west(), false);
                    helper.assertTrue(UIStateManager.find(BOARD) == page, "breaking the original closed the page of the copy");
                    level.removeBlock(to, false);
                    helper.assertTrue(UIStateManager.find(BOARD) == null, "nobody shows the page any more, but it is still there");
                    finish(helper, from, to);
                });
    }

    /** ID を決めていないページは、場所ごとに別のページ。コピーしたらすぐに、コピーのページができる。 */
    @GameTest(template = "empty_floor", batch = "copied_own_page", timeoutTicks = 100)
    public static void aPageWithoutAnIdIsMadeForTheCopy(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), to = helper.absolutePos(TO);
        EnderScreenBlockEntity original = TestScreens.place(level, from, Direction.NORTH, 2, 1);
        BlockScreens.show(original, ResourceLocation.parse(PAGE), 96, 64, "");
        helper.startSequence()
                .thenExecute(() -> clone(helper, from.west(), from, to.west()))
                .thenIdle(2)
                .thenExecute(() -> {
                    String id = screen(helper, to, to, 2, 1).getSessionId();
                    UIStateImpl page = UIStateManager.find(id);
                    helper.assertTrue(!id.equals(original.getSessionId()) && page != null && page.isLoaded() && PlacedScreens.isPlaced(id), "the copy has no page: " + id);
                    level.removeBlock(to, false);
                    helper.assertTrue(UIStateManager.find(id) == null && UIStateManager.find(original.getSessionId()) != null, "the wrong page was closed");
                    finish(helper, from, to);
                });
    }

    /** 画面の一部だけのコピーは、ブロックごとに 1 枚の画面になる。元には触らない。 */
    @GameTest(template = "empty_floor", batch = "copied_part", timeoutTicks = 100)
    public static void aPartOfAScreenStandsAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), to = helper.absolutePos(TO);
        EnderScreenBlockEntity original = TestScreens.place(level, from, Direction.NORTH, 2, 1);
        original.setCustomTemplateId(TEMPLATE);
        original.screenState().set("votes", 3);
        helper.startSequence()
                .thenExecute(() -> {
                    clone(helper, from, from, to);                              // 左下だけ
                    clone(helper, from.west(), from.west(), to.west(2));        // 左下でない方だけ
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(votes(screen(helper, to, to, 1, 1)) == 3, "the values of the copied part are gone");
                    screen(helper, to.west(2), to.west(2), 1, 1);
                    for (BlockPos pos : List.of(to, to.west(2))) level.removeBlock(pos, false);
                    screen(helper, from, from, 2, 1);
                    helper.assertTrue(votes(original) == 3, "breaking the copies changed the original: " + votes(original));
                    finish(helper, from, to);
                });
    }

    /** 前の版は、左下の場所をワールドの座標で保存した。その形の画面はそのまま使え、コピーしてあったブロックは、元の画面に触らない。 */
    @GameTest(template = "empty_floor", batch = "copied_before", timeoutTicks = 100)
    public static void aCopyMadeBeforeThisVersionStandsAlone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(FROM), to = helper.absolutePos(TO);
        String old = " enderframelib_gametest:screen{Facing:\"north\",Master:" + from.asLong() + "L,W:2,H:1,Drawn:1b";
        String values = ",CustomTemplate:\"" + TEMPLATE + "\",StateTemplate:\"" + TEMPLATE + "\",State:{votes:3}}";
        run(helper, "setblock " + text(from) + old + values);
        run(helper, "setblock " + text(from.west()) + old + "}");
        run(helper, "setblock " + text(to) + old + values);
        helper.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    EnderScreenBlockEntity original = screen(helper, from, from, 2, 1);
                    helper.assertTrue(votes(original) == 3 && votes(screen(helper, to, to, 1, 1)) == 3, "the saved values are gone");
                    level.removeBlock(to, false);
                    screen(helper, from, from, 2, 1);
                    screen(helper, from.west(), from, 2, 1);
                    helper.assertTrue(votes(original) == 3, "breaking the old copy changed the original: " + votes(original));
                    finish(helper, from, to);
                });
    }

    /** チャンクが外れただけでは、壊れたことにしない。読み直せば、画面も値もそのままある。 */
    @GameTest(template = "empty_floor", batch = "copied_unloaded", timeoutTicks = 400)
    public static void aScreenIsNotBrokenWhenItsChunkIsUnloaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = (helper.absolutePos(FROM).getX() >> 4) + 64, z = helper.absolutePos(FROM).getZ() >> 4;
        BlockPos far = new BlockPos((x << 4) + 8, -50, (z << 4) + 8);
        level.setChunkForced(x, z, true);
        level.getChunk(x, z);
        EnderScreenBlockEntity screen = TestScreens.place(level, far, Direction.NORTH, 2, 1);
        screen.setCustomTemplateId(TEMPLATE);
        screen.screenState().set("votes", 3);
        level.setChunkForced(x, z, false);
        helper.succeedWhen(() -> {
            helper.assertTrue(screen.isRemoved() && level.getChunkSource().getChunkNow(x, z) == null, "the chunk is still loaded");
            level.getChunk(x, z);
            screen(helper, far.west(), far, 2, 1);
            EnderScreenBlockEntity again = screen(helper, far, far, 2, 1);
            helper.assertTrue(again != screen && votes(again) == 3, "the values are gone: " + votes(again));
            level.removeBlock(far, false);
            level.removeBlock(far.west(), false);
            helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        });
    }

    // ------------------------------------------------------------------ ツール

    /** {@code pos} のブロックが、{@code master} を左下とする {@code width}×{@code height} の映している画面の一部であること。 */
    static EnderScreenBlockEntity screen(GameTestHelper helper, BlockPos pos, BlockPos master, int width, int height) {
        EnderScreenBlockEntity be = (EnderScreenBlockEntity) helper.getLevel().getBlockEntity(pos);
        String is = be == null ? "nothing" : be.getScreenWidth() + "x" + be.getScreenHeight() + " at " + be.getScreenMasterPos() + (be.isActive() ? "" : ", not drawn");
        helper.assertTrue(be != null && be.isActive() && be.getScreenWidth() == width && be.getScreenHeight() == height && be.getScreenMasterPos().equals(master)
                && be.isMaster() == pos.equals(master), "the block at " + pos + " should be a part of a " + width + "x" + height + " screen at " + master + ", but is " + is);
        return be;
    }

    static int votes(EnderScreenBlockEntity screen) { return screen.screenState().getInt("votes", 0); }

    private static void clone(GameTestHelper helper, BlockPos begin, BlockPos end, BlockPos to) {
        run(helper, "clone " + text(begin) + " " + text(end) + " " + text(to));
    }

    /** 構造物のブロックと同じに、{@code from} から東へ 2 つのブロックを保存し、{@code to} へ置く。 */
    private static void structure(GameTestHelper helper, BlockPos from, BlockPos to) {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(helper.getLevel(), from, new BlockPos(2, 1, 1), false, null);
        template.placeInWorld(helper.getLevel(), to, to, new StructurePlaceSettings(), helper.getLevel().getRandom(), 2);
    }

    static String text(BlockPos pos) { return pos.getX() + " " + pos.getY() + " " + pos.getZ(); }

    static void run(GameTestHelper helper, String command) {
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void finish(GameTestHelper helper, BlockPos from, BlockPos to) {
        for (BlockPos pos : List.of(from, from.west(), to, to.west())) helper.getLevel().removeBlock(pos, false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
            helper.succeed();
        });
    }
}
