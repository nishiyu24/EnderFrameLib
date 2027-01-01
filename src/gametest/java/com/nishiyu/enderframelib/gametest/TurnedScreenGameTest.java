package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.nishiyu.enderframelib.gametest.CopiedScreenGameTest.run;
import static com.nishiyu.enderframelib.gametest.CopiedScreenGameTest.screen;
import static com.nishiyu.enderframelib.gametest.CopiedScreenGameTest.text;
import static com.nishiyu.enderframelib.gametest.CopiedScreenGameTest.votes;

/** 画面の向きは、ブロックの状態と一緒に回る（EF2-22）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class TurnedScreenGameTest {
    private static final String TEMPLATE = "enderframelib:state_test";
    /** 元の画面の左下（北向きなので、右は西）と、コピーの最も小さい角。 */
    private static final BlockPos FROM = new BlockPos(2, 1, 1), TO = new BlockPos(0, 4, 0);
    private static final BlockPos SIZE = new BlockPos(3, 2, 1);

    /** 回しても反転しても、構造物の中の画面は 1 枚のままで、正しい向きを向き、値も残る。 */
    @GameTest(template = "empty_floor", batch = "turned_structure", timeoutTicks = 200)
    public static void aTurnedStructureTurnsItsScreens(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StructureTemplate template = structure(helper, original(helper, 3, 2), SIZE);
        BlockPos to = helper.absolutePos(TO);
        GameTestSequence steps = helper.startSequence();
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                steps.thenExecute(() -> place(level, template, to, mirror, rotation)).thenIdle(2).thenExecute(() -> {
                    Direction facing = rotation.rotate(mirror.mirror(Direction.NORTH));
                    BlockPos master = whole(helper, to, facing, mirror + ", " + rotation);
                    helper.assertTrue(votes(screen(helper, master, master, 3, 2)) == 3, mirror + ", " + rotation + ": the values are gone");
                    clear(level, to);
                });
            }
        }
        steps.thenExecute(() -> finish(helper, 3));
    }

    /**
     * ワールドの生成で置かれた画面は、ワールドにつながる前に読み込まれる。チャンクを初めて送るときに、同じように整える。前の形で保存したチャンクの向きも、
     * このときにブロックの状態へ移す。
     */
    @GameTest(template = "empty_floor", batch = "turned_by_the_world", timeoutTicks = 200)
    public static void aScreenThatCameWithItsChunkIsPutRightWhenItIsSent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = original(helper, 3, 2).getBlockPos(), to = helper.absolutePos(TO);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        GameTestSequence steps = helper.startSequence();
        for (Mirror mirror : Mirror.values()) {
            steps.thenExecute(() -> {
                Map<BlockPos, CompoundTag> blocks = new LinkedHashMap<>();
                for (BlockPos pos : BlockPos.betweenClosed(from.west(2), from.above())) {
                    int x = pos.getX() - from.getX() + 2; // 左右を反転すると、並びが逆になる
                    blocks.put(to.offset(mirror == Mirror.FRONT_BACK ? 2 - x : x, pos.getY() - from.getY(), 0), saved(level, pos));
                }
                BlockState state = level.getBlockState(from).mirror(mirror);
                if (mirror == Mirror.LEFT_RIGHT) helper.assertTrue(facing(state) == Direction.SOUTH, "the block does not turn: " + state);
                blocks.forEach((pos, tag) -> comesWithItsChunk(level, pos, state, tag));
            }).thenIdle(2).thenExecute(() -> {
                EnderFrameServerState.onChunkSent(player, level.getChunkAt(to));
                EnderFrameServerState.onChunkSent(player, level.getChunkAt(to.east(2)));
                BlockPos master = whole(helper, to, mirror.mirror(Direction.NORTH), "from the chunk, " + mirror);
                helper.assertTrue(votes(screen(helper, master, master, 3, 2)) == 3, mirror + ": the values are gone");
                clear(level, to);
            });
        }
        steps.thenExecute(() -> {
            comesWithItsChunk(level, to, TestScreens.SCREEN.defaultBlockState(), before(to, "east", 1));
            EnderScreenBlockEntity old = screen(helper, to, to, 1, 1);
            helper.assertTrue(old.getFacing() == Direction.EAST && saved(level, to).toString().contains("Facing:\"east\""), "the facing of the old save is not read");
            EnderFrameServerState.onChunkSent(player, level.getChunkAt(to));
            faces(helper, to, Direction.EAST);
            helper.assertTrue(!saved(level, to).contains("Facing"), "the old form is saved again: " + saved(level, to));
            level.removeBlock(to, false);
            EnderFrameServerState.onPlayerLogout(player);
            player.connection.disconnect(Component.literal("gametest done"));
            finish(helper, 3);
        });
    }

    /** 前の版は、向きをブロックエンティティにだけ保存した。その形の画面も、その形で保存した構造物も、正しい向きになる。 */
    @GameTest(template = "empty_floor", batch = "turned_before", timeoutTicks = 100)
    public static void theFacingOfTheFormBeforeThisVersionIsKept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(0, 1, 2)), to = helper.absolutePos(TO);
        for (BlockPos pos : List.of(at, at.north())) run(helper, "setblock " + text(pos) + " enderframelib_gametest:screen" + before(at, "east", 2)); // 東向きの右は北
        StructureTemplate old = new StructureTemplate();
        CompoundTag tag = structure(helper, TestScreens.place(level, to, Direction.NORTH, 1, 1), new BlockPos(1, 1, 1)).save(new CompoundTag());
        for (Tag state : tag.getList("palette", Tag.TAG_COMPOUND)) ((CompoundTag) state).remove("Properties"); // 前の版のブロックには、状態が無い
        for (Tag block : tag.getList("blocks", Tag.TAG_COMPOUND)) ((CompoundTag) block).put("nbt", before(to, "east", 1));
        old.load(level.holderLookup(Registries.BLOCK), tag);
        level.removeBlock(to, false);
        tag = new CompoundTag();
        tag.putString("Name", "enderframelib_gametest:screen");
        helper.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow() == TestScreens.SCREEN.defaultBlockState(), "the blocks of an old chunk are not read");
        for (Direction facing : Direction.Plane.HORIZONTAL) { // まだ誰にも送っていない前の形の画面の上に、スクリプトなどが置き直す
            comesWithItsChunk(level, to, TestScreens.SCREEN.defaultBlockState(), before(to, "south", 1));
            TestScreens.place(level, to, facing, 1, 1);
            faces(helper, to, facing);
            level.removeBlock(to, false);
        }
        helper.startSequence()
                .thenExecute(() -> place(level, old, to, Mirror.NONE, Rotation.CLOCKWISE_90))
                .thenIdle(2)
                .thenExecute(() -> {
                    for (BlockPos pos : List.of(at, at.north())) {
                        screen(helper, pos, at, 2, 1);
                        faces(helper, pos, Direction.EAST);
                    }
                    helper.assertTrue(votes(screen(helper, at, at, 2, 1)) == 3, "the saved values are gone");
                    screen(helper, to, to, 1, 1);
                    faces(helper, to, Direction.SOUTH);
                    for (BlockPos pos : List.of(at, at.north(), to)) level.removeBlock(pos, false);
                })
                .thenIdle(2)
                .thenExecute(() -> finish(helper, 0));
    }

    /** レンチなどで画面の 1 つだけを回すと、画面はブロックごとに分かれる。値は残り、向きをそろえて描けば、元の画面に戻る。 */
    @GameTest(template = "empty_floor", batch = "turned_part", timeoutTicks = 100)
    public static void aTurnedBlockLeavesItsScreen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        EnderScreenBlockEntity original = original(helper, 3, 1);
        BlockPos from = original.getBlockPos(), part = from.west();
        helper.startSequence()
                .thenExecute(() -> level.setBlock(part, level.getBlockState(part).rotate(Rotation.CLOCKWISE_90), Block.UPDATE_ALL))
                .thenIdle(2)
                .thenExecute(() -> {
                    for (BlockPos pos : List.of(from, part, from.west(2))) screen(helper, pos, pos, 1, 1);
                    faces(helper, part, Direction.EAST);
                    helper.assertTrue(votes(original) == 3, "turning a part threw the values away");
                    ((EnderScreenBlockEntity) level.getBlockEntity(part)).setFacing(Direction.NORTH);
                    EnderScreenBlockEntity.draw(level, part);
                    helper.assertTrue(votes(screen(helper, from, from, 3, 1)) == 3, "the screen does not come back");
                    faces(helper, part, Direction.NORTH);
                })
                .thenIdle(2)
                .thenExecute(() -> finish(helper, 3));
    }

    /** 置いたブロックは、初めから置いた人の方を向く。 */
    @GameTest(template = "empty_floor", batch = "turned_to_the_player", timeoutTicks = 100)
    public static void aPlacedBlockFacesThePlayer(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos pos = helper.absolutePos(FROM);
        for (Direction looks : Direction.Plane.HORIZONTAL) {
            player.setYRot(looks.toYRot());
            BlockState state = TestScreens.SCREEN.getStateForPlacement(new BlockPlaceContext(helper.getLevel(), player, InteractionHand.MAIN_HAND, ItemStack.EMPTY,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
            helper.assertTrue(facing(state) == looks.getOpposite(), "looking " + looks + " places " + state);
        }
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        finish(helper, 0);
    }

    // ------------------------------------------------------------------ ツール

    /** {@link #FROM} を左下にした北向きの画面。値を 1 つ持つ。 */
    private static EnderScreenBlockEntity original(GameTestHelper helper, int width, int height) {
        EnderScreenBlockEntity screen = TestScreens.place(helper.getLevel(), helper.absolutePos(FROM), Direction.NORTH, width, height);
        screen.setCustomTemplateId(TEMPLATE);
        screen.screenState().set("votes", 3);
        return screen;
    }

    /** {@code screen} を左下の東の端とする、{@code size} の範囲を保存する。 */
    private static StructureTemplate structure(GameTestHelper helper, EnderScreenBlockEntity screen, BlockPos size) {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(helper.getLevel(), screen.getBlockPos().west(size.getX() - 1), size, false, null);
        return template;
    }

    /** 最も小さい角が {@code to} になるように、反転してから回して置く。 */
    private static void place(ServerLevel level, StructureTemplate template, BlockPos to, Mirror mirror, Rotation rotation) {
        BlockPos at = template.getZeroPositionWithTransform(to, mirror, rotation);
        template.placeInWorld(level, at, at, new StructurePlaceSettings().setMirror(mirror).setRotation(rotation), level.getRandom(), 2);
    }

    /** {@code to} の周りのブロックが、どれも {@code facing} を向いた 1 枚の 3×2 の画面の一部であること。左下の場所を返す。 */
    private static BlockPos whole(GameTestHelper helper, BlockPos to, Direction facing, String how) {
        List<BlockPos> blocks = blocks(helper.getLevel(), to);
        helper.assertTrue(blocks.size() == 6, how + ": there are " + blocks.size() + " blocks");
        Direction right = facing.getCounterClockWise();
        BlockPos master = blocks.stream().min(Comparator.comparingInt(p -> p.getY() * 100 + (p.getX() - to.getX()) * right.getStepX() + (p.getZ() - to.getZ()) * right.getStepZ())).orElseThrow();
        for (BlockPos pos : blocks) {
            faces(helper, pos, facing);
            screen(helper, pos, master, 3, 2);
        }
        return master;
    }

    private static void faces(GameTestHelper helper, BlockPos pos, Direction facing) {
        BlockState state = helper.getLevel().getBlockState(pos);
        EnderScreenBlockEntity be = (EnderScreenBlockEntity) helper.getLevel().getBlockEntity(pos);
        helper.assertTrue(be.getFacing() == facing && facing(state) == facing, "the block at " + pos + " should face " + facing + ", but faces " + be.getFacing() + " and is " + state);
    }

    private static @Nullable Direction facing(BlockState state) { return state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(null); }

    private static List<BlockPos> blocks(ServerLevel level, BlockPos to) {
        return BlockPos.betweenClosedStream(to, to.offset(2, 1, 2)).map(BlockPos::immutable).filter(p -> level.getBlockState(p).is(TestScreens.SCREEN)).toList();
    }

    private static void clear(ServerLevel level, BlockPos to) {
        for (BlockPos pos : blocks(level, to)) level.removeBlock(pos, false);
    }

    private static CompoundTag saved(ServerLevel level, BlockPos pos) { return level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess()); }

    /** チャンクと一緒に読み込まれたブロック: データは、ブロックエンティティがワールドにつながる前に入る。 */
    private static void comesWithItsChunk(ServerLevel level, BlockPos pos, BlockState state, CompoundTag tag) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        level.setBlockEntity(BlockEntity.loadStatic(pos, state, tag, level.registryAccess()));
    }

    /** 前の版が保存した形（実物から）。{@code master} を左下とする、{@code width}×1 の画面。 */
    private static CompoundTag before(BlockPos master, String facing, int width) {
        CompoundTag tag = new CompoundTag(), state = new CompoundTag();
        tag.putString("id", "enderframelib_gametest:screen");
        tag.putString("Facing", facing);
        tag.putLong("Master", master.asLong());
        tag.putInt("W", width);
        tag.putInt("H", 1);
        tag.putBoolean("Drawn", true);
        tag.putString("CustomTemplate", TEMPLATE);
        tag.putString("StateTemplate", TEMPLATE);
        state.putInt("votes", 3);
        tag.put("State", state);
        return tag;
    }

    private static void finish(GameTestHelper helper, int width) {
        for (int x = 0; x < width; x++) for (int y = 0; y < 2; y++) helper.getLevel().removeBlock(helper.absolutePos(FROM).west(x).above(y), false);
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
            helper.succeed();
        });
    }
}
