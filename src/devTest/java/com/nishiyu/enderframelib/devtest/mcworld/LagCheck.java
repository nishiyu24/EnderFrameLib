package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 中のワールドのブロックが変わってから、サンプルのページの絵に出るまでの時間（{@code -Dmcworld.check=lag}。EF9-11）。足元のブロックを赤と緑に替え、
 * クライアントのワールドが替わったフレームと、窓の真ん中の画素が替わったフレームを見る。遠くの地形を読み込んでいる間と、出そろった後。
 */
final class LagCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 読み取る正方形の 1 辺（画素）。 */
    private static final int SIDE = 24;

    /** 替えたブロック 1 つ。時刻とフレームの番号は、描画のスレッドだけが書く。 */
    private static final class Trial {
        final McWorldScreen screen;
        final BlockPos at;
        final Block to;
        long from;
        int fromFrame;
        volatile double ms = -1;
        volatile int frames;

        Trial(McWorldScreen screen, BlockPos at, Block to) {
            this.screen = screen;
            this.at = at;
            this.to = to;
        }
    }

    /** 1 フレームの窓の真ん中の画素（GPU を待たずに、後のフレームで受け取る）。 */
    private record Look(Trial of, int frame, long at, Readback back) {
        boolean shows() {
            int[] good = {0};
            back.read(pixels -> {
                while (pixels.hasRemaining()) {
                    int c = pixels.get(), r = c >> 16 & 255, g = c >> 8 & 255;
                    if (of.to == Blocks.RED_WOOL ? r > g + 40 : g > r + 20) good[0]++;
                }
            });
            return good[0] * 2 > SIDE * SIDE;
        }
    }

    private static final Queue<Look> LOOKS = new ArrayDeque<>();
    @Nullable
    private static volatile Trial now;
    private static int frame;

    private LagCheck() { }

    static void run() throws Exception {
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, e -> changed());
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, e -> painted());
        InnerCheck.bad = 0;
        world(InnerCheck.SAVE, WorldPresets.NORMAL);
        InnerCheck.begin();
        doing(() -> { // 初めて起動したときの設定（垂直同期）。描く速さは結果に書く
            MC.options.enableVsync().set(true);
            MC.getWindow().setFramerateLimit(120);
        });
        McWorldScreen s = on(() -> {
            McWorldScreen w = new McWorldScreen(true);
            w.script(Body.Keys.NONE);
            MC.setScreen(w);
            return w;
        });
        if (!until(() -> on(() -> s.view() != null && s.client() != null && s.client().ready()), 120_000, "中のワールド")) throw new IllegalStateException("中のワールドに入れない");
        InnerCheck.server(() -> { InnerCheck.me().setInvulnerable(true); return null; });
        InnerCheck.world(6000, false, Difficulty.PEACEFUL);
        InnerCheck.as("gamemode creative @s");
        List<Trial> loading = new ArrayList<>(), settled = new ArrayList<>();
        for (int place = 1; place <= 3; place++) { // 離れた所へ移ると、地形を始めから読む
            BlockPos at = stage(s, 3000 * place, 0);
            long until = System.nanoTime() + 12_000_000_000L;
            while (System.nanoTime() < until && !on(() -> s.view().settled())) pair(s, at, loading);
            if (place < 3) continue;
            InnerCheck.settle(s, 90_000, "全ての形");
            for (int i = 0; i < 12; i++) pair(s, at, settled);
        }
        shot("lag");
        InnerCheck.result(loading.size() >= 12 && of(loading, 0.5) <= 150 && middle(loading) <= 7 && of(loading, 1) <= 500, "読み込みの間に替えたブロックが、中央 150 ms・7 フレーム、最大 500 ms 以内に出る", text(loading));
        InnerCheck.result(of(settled, 0.5) <= 100 && middle(settled) <= 5 && of(settled, 1) <= 200, "出そろった後に替えたブロックが、中央 100 ms・5 フレーム、最大 200 ms 以内に出る", text(settled));
        McWorld.LOG.info("[lag] {} fps。読み込みの間 {}", on(MC::getFps), all(loading));
        McWorld.LOG.info("[lag] 出そろった後 {}", all(settled));
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", InnerCheck.bad);
    }

    /** 足元の地形に緑の床を作り、その 1 つを見る。 */
    private static BlockPos stage(McWorldScreen s, int x, int z) {
        InnerCheck.as("tp @s " + (x + 0.5) + " 200 " + (z + 0.5) + " 0 60");
        until(() -> InnerCheck.server(() -> InnerWorld.level().hasChunk(x >> 4, z >> 4)), 30_000, "足元の塊");
        int y = InnerCheck.server(() -> InnerWorld.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) + 4;
        String run = InnerCheck.NAMED + "run ";
        command(run + "fill " + (x - 4) + " " + (y - 1) + " " + (z - 4) + " " + (x + 4) + " " + y + " " + (z + 6) + " minecraft:lime_wool",
                run + "fill " + (x - 4) + " " + (y + 1) + " " + (z - 4) + " " + (x + 4) + " " + (y + 5) + " " + (z + 6) + " minecraft:air");
        InnerCheck.as("tp @s " + (x + 0.5) + " " + (y + 1) + " " + (z + 0.5));
        BlockPos at = new BlockPos(x, y, z + 2);
        until(() -> on(() -> s.client().ready() && s.client().world().getBlockState(at).is(Blocks.LIME_WOOL) && s.client().player().getY() < y + 2), 30_000, "台の上");
        InnerCheck.look(s, at, 0, 0.5, 0);
        // 初めの形が出るまでは、替えた物でなく地形の待ち
        Trial first = new Trial(s, at, Blocks.LIME_WOOL);
        now = first;
        if (!until(() -> first.ms >= 0, 30_000, "台の形")) throw new IllegalStateException("台が映らない");
        return at;
    }

    private static void pair(McWorldScreen s, BlockPos at, List<Trial> to) {
        for (Block b : new Block[] {Blocks.RED_WOOL, Blocks.LIME_WOOL}) {
            Trial t = new Trial(s, at, b);
            now = t;
            command(InnerCheck.NAMED + "run setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + (b == Blocks.RED_WOOL ? "minecraft:red_wool" : "minecraft:lime_wool"));
            until(() -> t.ms >= 0, 6_000, "絵に出る");
            now = null;
            to.add(t);
            sleep(60 + 37 * (to.size() % 5)); // 見回りの周期とそろわないように
        }
    }

    /** フレームの初め: クライアントのワールドが、もう替わったか。 */
    private static void changed() {
        frame++;
        Trial t = now;
        if (t == null || t.from != 0 || t.screen.client() == null || t.screen.client().world() == null || !t.screen.client().world().getBlockState(t.at).is(t.to)) return;
        t.from = System.nanoTime();
        t.fromFrame = frame;
    }

    /** フレームの終わり: 窓の真ん中の画素を頼み、前に頼んだ分が届いていれば、過半が替えた色かを見る。出た時刻は、頼んだフレームの時刻。 */
    private static void painted() {
        for (Look l; (l = LOOKS.peek()) != null && l.back.ready(); ) {
            LOOKS.remove();
            if (l.of.ms < 0 && l.shows()) {
                l.of.frames = l.frame - l.of.fromFrame;
                l.of.ms = (l.at - l.of.from) / 1e6;
            }
            l.back.close();
        }
        Trial t = now;
        if (t == null || t.from == 0 || t.ms >= 0 || t.screen.view() == null) return;
        var target = MC.getMainRenderTarget();
        Part p = t.screen.view().part();
        int left = (int) (target.width * (p.left() + p.width() / 2)) - SIDE / 2, low = (int) (target.height * (1 - p.top() - p.height() / 2)) - SIDE / 2, before = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        LOOKS.add(new Look(t, frame, System.nanoTime(), new Readback(SIDE * SIDE, () -> GL11.glReadPixels(left, low, SIDE, SIDE, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, 0L))));
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, before);
    }

    /** 小さい方から {@code part}（0〜1）の所の時間。6 秒たっても出なかった物は、6 秒とする。 */
    private static double of(List<Trial> all, double part) {
        double[] ms = all.stream().mapToDouble(t -> t.ms < 0 ? 6000 : t.ms).sorted().toArray();
        return ms.length == 0 ? 6000 : ms[(int) Math.round((ms.length - 1) * part)];
    }

    /** 出るまでのフレームの数の中央（速い PC でも、遅れを時間に隠さない）。 */
    private static int middle(List<Trial> all) {
        int[] frames = all.stream().mapToInt(t -> t.ms < 0 ? 999 : t.frames).sorted().toArray();
        return frames.length == 0 ? 999 : frames[frames.length / 2];
    }

    private static String text(List<Trial> all) {
        return String.format(Locale.ROOT, "%d 回、中央 %.0f ms（%d フレーム）、9 割 %.0f ms、最大 %.0f ms、出なかった %d", all.size(), of(all, 0.5), middle(all), of(all, 0.9), of(all, 1),
                all.stream().filter(t -> t.ms < 0).count());
    }

    private static String all(List<Trial> all) { return Arrays.toString(all.stream().mapToInt(t -> (int) Math.round(t.ms)).toArray()); }
}
