package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.devtest.mcworld.InnerWorldGameTest.Someone;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** モニターで遊んでよいかを決めるのはサーバー: 距離・ブロック・1 台に 1 人・外の体。クライアントの申告は「どのモニターか」だけを信じる。 */
@GameTestHolder(McWorld.OWNER)
@PrefixGameTestTemplate(false)
public final class MonitorGameTest {
    private MonitorGameTest() {}

    /** 北を向いた 2×1 のモニターを 1 枚にして、左下（見る人から見て。北向きでは東の端）の位置を返す。 */
    private static BlockPos build(GameTestHelper helper, int x, int z) {
        BlockPos left = helper.absolutePos(new BlockPos(x + 1, 1, z)), right = helper.absolutePos(new BlockPos(x, 1, z));
        ServerLevel level = helper.getLevel();
        for (BlockPos p : List.of(left, right)) {
            level.setBlockAndUpdate(p, Monitor.block.defaultBlockState());
            ((Monitor) level.getBlockEntity(p)).setFacing(Direction.NORTH);
        }
        Monitor.draw(level, left);
        return left;
    }

    private static void stand(Someone s, BlockPos monitor, double away) { s.outer.moveTo(monitor.getX(), monitor.getY() - 1, monitor.getZ() - away, 0, 0); }

    private static Object shown(GameTestHelper helper, BlockPos at) { return Monitor.at(helper.getLevel(), at).screenState().get("who"); }

    /** {@code s} が {@code at} で遊ぼうとして、理由 {@code why} で断られるか。 */
    private static void refused(GameTestHelper helper, Someone s, BlockPos at, String why, String what) {
        s.shut.clear();
        s.ask(true, at);
        helper.assertTrue(s.inner() == null && s.shut.equals(List.of(why)), what + ": " + s.shut);
    }

    private static void enters(GameTestHelper helper, Someone s, BlockPos at) {
        s.shut.clear();
        s.ask(true, at);
        helper.assertTrue(s.inner() != null && s.shut.isEmpty(), "could not enter at the monitor: " + s.shut);
        helper.assertTrue(s.outer.getGameProfile().getName().equals(shown(helper, at)), "the others do not see who is playing: " + shown(helper, at));
        s.send(new ServerboundAcceptTeleportationPacket(s.last(ClientboundPlayerPositionPacket.class).getId()));
    }

    private static void out(GameTestHelper helper, Someone s, String why) {
        s.read();
        helper.assertTrue(s.inner() == null && s.shut.equals(List.of(why)), "still inside, or a wrong reason: " + s.shut);
    }

    @GameTest(template = "empty_floor", batch = "mcworld_monitor", timeoutTicks = 4_000)
    public static void theServerDecidesWhoPlaysAtAMonitor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos first = build(helper, 0, 4), second = build(helper, 4, 4);
        Someone a = new Someone(server, level, "monitor-a", true), b = new Someone(server, level, "monitor-b", true), c = new Someone(server, level, "monitor-c", false);
        for (Someone s : List.of(a, b, c)) {
            s.outer.setGameMode(GameType.SURVIVAL);
            s.outer.setHealth(s.outer.getMaxHealth()); // 前の回に死んだまま保存されている
            stand(s, first, 2);
        }
        helper.assertTrue(Monitor.at(level, first).face().equals(new Face(first, Direction.NORTH, 2, 1)), "the monitor did not become one screen: " + Monitor.at(level, first).face());
        helper.assertTrue("".equals(shown(helper, first)), "someone plays at a new monitor: " + shown(helper, first));

        // 断る: 権限・遠い・裏・画面でない所・右のブロック・消えた画面・読み込まれていない塊・世界の外・観戦
        refused(helper, c, first, "中の世界に入る権限がありません", "a player without permission");
        stand(a, first, 7);
        refused(helper, a, first, InnerWorld.FAR, "from 7 blocks away");
        stand(a, first, -3);
        refused(helper, a, first, InnerWorld.FAR, "from behind");
        a.outer.moveTo(Double.NaN, first.getY(), first.getZ() - 2, 0, 0);
        refused(helper, a, first, InnerWorld.FAR, "from nowhere");
        stand(a, first, 2);
        refused(helper, a, first.above(), InnerWorld.BROKEN, "at a block that is no monitor");
        refused(helper, a, first.west(), InnerWorld.BROKEN, "at a block that is not the master");
        BlockPos away = first.offset(100_000, 0, 0);
        refused(helper, a, away, InnerWorld.BROKEN, "in a chunk that is not loaded");
        helper.assertFalse(level.hasChunkAt(away), "the request loaded a chunk");
        refused(helper, a, first.atY(100_000), InnerWorld.BROKEN, "outside of the world");
        a.outer.setGameMode(GameType.SPECTATOR);
        refused(helper, a, first, "今は遊べません", "a spectator");
        a.outer.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(InnerWorld.level() == null, "a refused player opened the inner world");

        // 1 台に 1 人、1 人に 1 台
        enters(helper, a, first);
        refused(helper, b, first, "ほかの人が遊んでいます", "a second player at the same monitor");
        a.ask(true, second);
        helper.assertTrue(a.inner() != null && a.shut.equals(List.of("別のモニターで遊んでいます")) && "".equals(shown(helper, second)), "one player at two monitors: " + a.shut);
        stand(b, second, 2);
        enters(helper, b, second);
        a.shut.clear();

        stand(a, first, 7); // 手の届く長さ + 4 までは続く
        helper.startSequence().thenExecuteAfter(3, () -> {
            helper.assertTrue(a.inner() != null, "a was removed too early: " + a.shut);
            stand(a, first, 12);
        }).thenExecuteAfter(3, () -> {
            out(helper, a, InnerWorld.FAR);
            helper.assertTrue("".equals(shown(helper, first)) && "monitor-b".equals(shown(helper, second)), "the pages do not follow: " + shown(helper, first) + ", " + shown(helper, second));
            helper.assertTrue(b.inner() != null, "b was removed with a: " + b.shut);
            // 右のブロックを壊しても、1 枚の画面が消える
            level.setBlockAndUpdate(second.west(), Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(3, () -> {
            out(helper, b, InnerWorld.BROKEN);
            helper.assertTrue(Monitor.at(level, second) == null, "a broken monitor still shows something");
            stand(a, first, 2);
            enters(helper, a, first);
            helper.assertTrue(a.outer.hurt(level.damageSources().genericKill(), 1), "a was not hurt");
            out(helper, a, "傷ついたので、中の世界から出ました");
            enters(helper, a, first);
            a.outer.kill();
        }).thenExecuteAfter(3, () -> {
            out(helper, a, "傷ついたので、中の世界から出ました");
            stand(b, first, 2);
            refused(helper, a, first, "今は遊べません", "a dead player");
            enters(helper, b, first);
            // 遊んでいる間に別の次元へ移る
            b.outer.teleportTo(server.getLevel(Level.NETHER), 0, 100, 0, 0, 0);
        }).thenExecuteAfter(3, () -> {
            out(helper, b, InnerWorld.BROKEN);
            b.outer.teleportTo(level, first.getX(), first.getY() - 1, first.getZ() - 2, 0, 0);
            enters(helper, b, first);
            server.getPlayerList().remove(b.outer); // 切断
            helper.assertTrue(b.inner() == null && "".equals(shown(helper, first)), "a player who left is still playing: " + shown(helper, first));
        }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
            for (Someone s : List.of(a, c)) server.getPlayerList().remove(s.outer);
            for (BlockPos p : List.of(first, first.west(), second, second.west())) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }).thenSucceed();
    }

    /** 中の世界に置いたモニターは映らない（中の世界の中で、もう 1 つの画面を持たない）。 */
    @GameTest(template = "empty_floor", batch = "mcworld_monitor_nested", timeoutTicks = 4_000)
    public static void aMonitorInsideStaysOff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "monitor-n", true);
        a.ask(true);
        a.send(new ServerboundAcceptTeleportationPacket(a.last(ClientboundPlayerPositionPacket.class).getId()));
        BlockPos at = a.inner().blockPosition().above(3);
        InnerWorld.level().owner().guard(() -> {
            InnerWorld.level().setBlockAndUpdate(at, Monitor.block.defaultBlockState());
            Monitor.block.setPlacedBy(InnerWorld.level(), at, InnerWorld.level().getBlockState(at), a.inner(), Monitor.block.asItem().getDefaultInstance());
        });
        helper.assertTrue(InnerWorld.level().getBlockEntity(at) instanceof Monitor m && !m.isActive(), "a monitor inside the inner world was turned on");
        a.ask(false);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> server.getPlayerList().remove(a.outer)).thenSucceed();
    }
}
