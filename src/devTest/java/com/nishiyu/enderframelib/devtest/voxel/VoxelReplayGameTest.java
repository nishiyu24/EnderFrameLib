package com.nishiyu.enderframelib.devtest.voxel;

import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.OfficialExtensions;
import io.github.bulixengine.host.View;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** P6e: 手元の計測器・クライアントの計測と同じスクリプトを、Minecraft のサーバーの中で最後まで再生する（描画は CPU。塊は別のスレッドで組む）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public final class VoxelReplayGameTest {
    private VoxelReplayGameTest() {}

    @GameTest(template = "empty_floor", batch = "voxel")
    public static void theVoxelReplayPlaysToTheEnd(GameTestHelper helper) {
        // 試験のサーバーはティックを実時間より速く進めるので、ティックで待たずに最後まで再生する（論理の側はサーバーのスレッドの外）
        String wrong = CompletableFuture.supplyAsync(VoxelReplayGameTest::play).join();
        helper.assertTrue(wrong.isEmpty(), wrong);
        helper.succeed();
    }

    /** スクリプトを再生し、違ったことを返す（無ければ空）。 */
    private static String play() {
        ExecutorService builders = Executors.newFixedThreadPool(2);
        try (InputStream in = VoxelReplayGameTest.class.getResourceAsStream("/assets/enderframelib/devtest/voxel.html");
             View v = BulixEngine.html(new String(in.readAllBytes(), StandardCharsets.UTF_8)).size(640, 360).manualTime()
                     .extension(OfficialExtensions.scene3d()).build()) {
            VoxelGame[] made = new VoxelGame[1];
            v.post(w -> made[0] = VoxelGame.in(v, builders, 4, 3)).join();
            VoxelGame g = made[0];
            VoxelReplay replay = new VoxelReplay(640, 360);
            for (int i = 0; i < 2000 && g.pendingChunks() > 0; i++) { // 立つ所の塊を先に組む（実時間の速さに依らない）
                v.stepLogic(0);
                Thread.sleep(2);
            }
            StringBuilder wrong = new StringBuilder();
            double[] start = g.position();
            for (int n = 0; n < VoxelReplay.FRAMES; n++) {
                replay.at(n, v.input()::dispatch);
                v.stepLogic(n * 1000.0 / 60);
                if (n % 90 == 89 && !v.render(v.frames().committed().orElseThrow(), n * 1000.0 / 60)) wrong.append("描けない: ").append(n).append('\n');
                if (n == VoxelReplay.BAG - 1 && Math.hypot(g.position()[0] - start[0], g.position()[2] - start[2]) <= 20) wrong.append("歩いていない\n");
                if (n == VoxelReplay.MENU + 20 && !v.window().getDocument().getElementById("menu").getClassList().contains("open")) wrong.append("メニューが開かない\n");
                if (n == VoxelReplay.AGAIN - 1) {
                    String said = v.window().getDocument().getElementById("signSaid").getTextContent();
                    if (!said.equals("ようこそ " + VoxelReplay.NAME)) wrong.append("看板: ").append(said).append('\n');
                }
            }
            return wrong.toString();
        } catch (Exception e) {
            return e.toString();
        } finally {
            builders.shutdownNow();
        }
    }
}
