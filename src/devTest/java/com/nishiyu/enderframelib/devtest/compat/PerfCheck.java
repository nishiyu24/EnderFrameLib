package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.authlib.GameProfile;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.WorldRepaints;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.TrackerBoards;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.devtest.compat.PerfMeter.Opening;
import com.nishiyu.enderframelib.devtest.compat.PerfMeter.Reading;
import com.nishiyu.enderframelib.devtest.compat.mc.PerfGate;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.Traffic;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.lwjgl.opengl.GL11;

/**
 * 実用に足るかの計測（EF0-1。{@code -Dcompat.check=perf,perf.scenes=B}）。場面と合格の線は {@code docs/MOD_IMPROVEMENT_PLAN.md} の EF0-1 にあり、
 * 線は測る前に決めた。ここの {@link #LINES} はそのコピーなので、片方だけを変えない。どの値も、同じ起動・同じ場所で画面を出していないときとの差。
 * 前に見ている画面（B1・C）は、「あり」と「なし」を数フレームごとに切り替えて比べる（{@link PerfDiff}）。切り替えられないものは、出す前と後に比べ、
 * 3 回の中央値で決める。描き直しの回数と枚数は、ここではなく単体試験（{@code RepaintSequenceTest}）が見る。結果は起動先の {@code compat/perf-<場面>.tsv} とログ。場面ごとの起動に分けて順に回す（{@code scripts/perf-check.ps1}。並べると
 * 値が狂う）。
 */
final class PerfCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String SCENES = System.getProperty("perf.scenes", "B"), STILL = "enderframelib:devtest_perf_still", MOVING = "enderframelib:devtest_perf_moving";
    /** 低性能 PC の線で合否を付ける（{@code -Dperf.machine=low}）。既定は開発機の見込みの線。 */
    private static final boolean LOW = System.getProperty("perf.machine", "dev").equals("low");
    private static final int ROUNDS = Integer.getInteger("perf.rounds", 3);
    /** 60 FPS の回の長さ（ms。上位 5% の値が 12 フレーム分になる）。GPU の回は、間隔が揃うので短くてよい。 */
    private static final long SPAN = Long.getLong("perf.ms", 4000), GPU_SPAN = SPAN * 3 / 8;

    /** 合格の線: 低性能 PC と開発機。 */
    private record Line(double low, double dev) {}

    private static final Map<String, Line> LINES = new LinkedHashMap<>();
    static {
        LINES.put("A cpu", new Line(0.2, 0.1));
        LINES.put("B1 cpu", new Line(2, 1));
        LINES.put("B1 gpu", new Line(2, 0.2));
        LINES.put("B2 cpu", new Line(0.5, 0.25));
        LINES.put("B2 gpu", new Line(0.5, 0.1));
        for (int at : new int[] {3, 16, 48}) {
            LINES.put("C" + at + " cpu", new Line(4, 2));
            LINES.put("C" + at + " gpu", new Line(4, 0.4));
        }
        LINES.put("D cpu", new Line(3, 1.5));
        LINES.put("D longest", new Line(100, 50));
        LINES.put("D shown", new Line(500, 250));
        LINES.put("E1 cpu", new Line(4, 2));
        LINES.put("E1 gpu", new Line(2, 0.2));
        LINES.put("E1 tick", new Line(2, 1));
        LINES.put("E2 cpu", new Line(8, 4));
        LINES.put("E2 gpu", new Line(4, 0.4));
        LINES.put("E2 tick", new Line(5, 2.5));
        LINES.put("G packets", new Line(1, 1));
        LINES.put("G KB/s", new Line(25, 25));
        LINES.put("G tick", new Line(2, 1));
        LINES.put("F longest", new Line(250, 125));
        LINES.put("F shown", new Line(1000, 500));
    }
    private static final Line LATE = new Line(1, 1);

    private static final Map<String, List<Double>> VALUES = new LinkedHashMap<>();
    private static final Map<String, PerfDiff> DIFFS = new LinkedHashMap<>();
    private static final List<String> RAW = new ArrayList<>();

    private PerfCheck() {}

    static void run() throws IOException {
        note("機械\t%s\t%d スレッド\tヒープ %d MB\t%s", System.getenv().getOrDefault("PROCESSOR_IDENTIFIER", System.getProperty("os.arch")), Runtime.getRuntime().availableProcessors(),
                Runtime.getRuntime().maxMemory() >> 20, on(() -> GL11.glGetString(GL11.GL_RENDERER)));
        doing(() -> showHud(true));
        command("gamerule sendCommandFeedback false", "gamerule logAdminCommands false");
        value("参考 起動からタイトルまで", CompatCheck.titleMs);
        first();
        if (SCENES.equals("F")) { // 最初の画面だけ
            report();
            return;
        }
        PerfMeter.measure(0, 3000, false); // 暖機（捨てる）
        full = PerfMeter.loadFor(GPU_MS);
        note("GPU を詰まらせる四角\t%d 枚\t%.0f ms", full, GPU_MS);
        if (SCENES.contains("Z")) calibration();
        if (SCENES.contains("B")) still();
        if (SCENES.contains("C")) moving();
        if (SCENES.contains("D")) container();
        if (SCENES.contains("E")) trackers();
        if (SCENES.contains("G")) viewers();
        report();
    }

    // ------------------------------------------------------------------ ツール

    private static void note(String line, Object... args) {
        String text = String.format(Locale.ROOT, line, args);
        RAW.add(text);
        EnderFrameLib.LOGGER.info("[perf] {}", text);
    }

    private static void server(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> task.accept(server.getPlayerList().getPlayers().getFirst())).join();
    }

    private static void value(String key, double v) { VALUES.computeIfAbsent(key, k -> new ArrayList<>()).add(v); }

    /** 60 FPS に限った回と、GPU を詰まらせた回（間隔が GPU の時間になる）。 */
    private record Pair(Reading paced, Reading full) {}

    /** GPU を詰まらせる重さ（ms。CPU の 1 フレームより長くする）と、その四角の数。 */
    private static final double GPU_MS = LOW ? 25 : 8;
    private static int full;

    /** 画面を出していないときの値。出した回の前と後の 2 回の平均（起動の直後ほど重いので、片方だけと比べると差がずれる）。 */
    private record Base(double cpu, double gpu, double late, double tick) {
        static Base of(Pair a, Pair b) {
            return new Base((a.paced.cpuP50() + b.paced.cpuP50()) / 2, (a.full.gap() + b.full.gap()) / 2, (a.paced.lateShare() + b.paced.lateShare()) / 2,
                    (a.paced.tick() + b.paced.tick()) / 2);
        }
    }

    private static Pair pair(String name) {
        Reading paced = PerfMeter.measure(60, SPAN, false);
        PerfMeter.load = full;
        Reading loaded = PerfMeter.measure(0, GPU_SPAN, false);
        PerfMeter.load = 0;
        note(name, "60", paced);
        note(name, "GPU", loaded);
        return new Pair(paced, loaded);
    }

    private static void note(String name, String how, Reading r) {
        note("%s\t%s\t%.0f fps\tCPU p50 %.3f p95 %.3f p99 %.3f\t受け手 %.4f\t20 ms 超 %.2f%%\t間隔 p50 %.3f 最長 %.1f\t論理 %.0f/秒\t描き直し %.0f/秒\ttick %.2f p95 %.2f\tCPU の合計 %.1f コア（論理のワーカー %.2f・エンジンの作業スレッド %.2f）\t画素 %.1f MB",
                name, how, r.fps(), r.cpuP50(), r.cpuP95(), r.cpuP99(), r.events(), r.lateShare() * 100, r.gap(), r.longest(),
                r.logicPerSecond(), r.repaintsPerSecond(), r.tick(), r.tickP95(), r.cores(), r.logicCores(), r.painterCores(), r.pixelBytes() / 1048576.0);
    }

    /** 前に見ている画面の値: 描いたり描かなかったりを切り替えて、隣どうしを比べる。 */
    private static Reading screens(String name, boolean gpu) {
        PerfMeter.load = gpu ? full : 0;
        PerfMeter.Alternated a = PerfMeter.alternate(gpu ? 0 : 60, SPAN * (gpu ? 4 : 5) / 2, on -> PerfGate.closed = !on);
        PerfMeter.load = 0;
        note(name, gpu ? "GPU" : "60", a.all());
        DIFFS.put(name + (gpu ? " gpu" : " cpu"), gpu ? a.gap() : a.cpu());
        if (!gpu) value(name + " late", a.lateShare() * 100);
        return a.all();
    }

    /** 画面を出したときの値から、出していないときの値を引いて控える。 */
    private static void against(String key, Pair with, Base without) {
        value(key + " cpu", with.paced.cpuP50() - without.cpu);
        value(key + " gpu", with.full.gap() - without.gpu);
        value(key + " late", (with.paced.lateShare() - without.late) * 100);
    }

    private static void settled(IntConsumer place, int count) {
        for (int i = 0; i < count; i++) place.accept(i);
        boolean all = until(() -> on(() -> ClientWebManager.sessions().stream().filter(s -> s.stats().repaints() > 0).count()) == count, 20_000);
        if (!all) say(false, "画面が %d 枚そろわない（%d 枚）", count, on(() -> ClientWebManager.sessions().size()));
        sleep(1000);
    }

    private static void emptied() {
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
        sleep(500);
    }

    // ------------------------------------------------------------------ 場面

    /** F: エンジンをまだ 1 度も使っていないときに開くページ。 */
    private static void first() {
        Opening o = PerfMeter.opening("perf_first", () -> server(p -> EnderFrameAPI.get().open(p, Ui.datapack(STILL).session("perf_first"))));
        note("F\t最長 %.1f\t映るまで %.1f", o.longest(), o.shown());
        value("F longest", o.longest());
        value("F shown", o.shown());
        shot("perf-first");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        emptied();
    }

    private static final String FRONT = "tp @a 0.5 -60 0.5 0 0", BACK = "tp @a 0.5 -60 0.5 180 0";

    /** Z: 測り方の校正。同じものどうしは 0、重さの分かる仕事はその重さになるか。ほかの仕事（8 本のスレッド）があっても変わらないか。 */
    private static void calibration() {
        command(FRONT);
        int quads = (int) Math.round(full * 0.2 / GPU_MS);
        for (int others : new int[] {0, 8}) {
            Thread[] busy = PerfMeter.others(others);
            for (int round = 1; round <= ROUNDS; round++) {
                for (int more : new int[] {0, quads}) {
                    PerfMeter.load = full;
                    note("Z ほかの仕事 %d 本\tGPU\t足した %.3f ms\t%s", others, more * GPU_MS / full, PerfMeter.alternate(0, SPAN * 2, on -> PerfMeter.load = full + (on ? more : 0)).gap());
                    PerfMeter.load = 0;
                }
                for (int more : new int[] {0, 1}) {
                    note("Z ほかの仕事 %d 本\tCPU\t足した %d ms\t%s", others, more, PerfMeter.alternate(60, SPAN * 5 / 2, on -> {
                        for (long to = System.nanoTime() + (on ? more * 1_000_000L : 0); System.nanoTime() < to; ) Thread.onSpinWait();
                    }).cpu());
                }
            }
            for (Thread t : busy) t.interrupt();
        }
    }

    /** A と B: 3×2 の止まった画面 20 枚（5 列 4 段）を前に見て、次に背を向ける。隣り合うと 1 枚にまとまるので、1 ブロックずつ空ける。 */
    private static void still() {
        Pair before = empty();
        for (int round = 1; round <= ROUNDS; round++) {
            command(FRONT);
            settled(i -> command("ef dev place %d %d 16 north 3 2 %s 1152 768 perf_b%d".formatted(9 - 4 * (i % 5), -60 + 3 * (i / 5), STILL, i)), 20);
            if (round == 1) shot("perf-b");
            Reading front = null;
            if (round == ROUNDS) { // 切り替えて比べるので 1 度でよい。暖まった後に測る
                front = screens("B1", false);
                screens("B1", true);
            }
            command(BACK);
            sleep(1500); // ページは 1 秒で隠れる。隠れたと知らせる 1 度のフレームは数えない（EF3-1）
            Pair back = pair("B2");
            for (Reading r : front == null ? List.of(back.paced) : List.of(front, back.paced)) {
                if (r.logicPerSecond() > 0) say(false, "止まった画面の論理のフレームが動いた（%s %.1f 回/秒）", r == front ? "前" : "後ろ", r.logicPerSecond());
                if (r.repaintsPerSecond() > 0) say(false, "止まった画面を描き直した");
            }
            command("fill -10 -60 16 10 -48 16 air");
            emptied();
            Pair after = empty();
            against("B2", back, Base.of(before, after));
            before = after;
        }
    }

    /** 画面が無いとき: 前を向いて A を取り、背を向けた値（B2 と比べる）を返す。 */
    private static Pair empty() {
        command(FRONT);
        Reading front = PerfMeter.measure(60, SPAN, false);
        note("画面なし 前", "60", front);
        value("A cpu", front.events());
        if (front.logicPerSecond() > 0) say(false, "画面が無いのに論理のフレームが動いた");
        command(BACK);
        return pair("画面なし 後ろ");
    }

    private static long packets() { return Traffic.totals().values().stream().mapToLong(Traffic.Sent::packets).sum(); }

    private static final int[] FAR = {3, 16, 48};
    private static boolean everyFrame() { return EnderFrameBuiltInConfig.CURRENT.worldRepaints == WorldRepaints.UNLIMITED; }

    /**
     * C: 動く 3×2 の画面 4 枚（2 列 2 段）を、3 つの距離から見る。ワールドの面は約 30 回/秒しか描き直さず、間隔の中央値に入らないので、GPU は毎フレーム
     * 描き直す別の起動（{@code compat.set=worldRepaints=Unlimited}）で取る。
     */
    private static void moving() {
        command("tp @a 1.0 -60 57.0 0 0");
        settled(i -> command("ef dev place %d %d 60 north 3 2 %s 1152 768 perf_c%d".formatted(4 - 4 * (i % 2), -60 + 3 * (i / 2), MOVING, i)), 4);
        PerfMeter.measure(0, SPAN * 3, false); // 暖機（捨てる）。初めの 10 秒ほどは、だんだん軽くなる
        for (int far : new int[] {3, 16, 48}) {
            command("tp @a 1.0 -60 " + (60 - far) + ".0 0 0");
            sleep(1000);
            screens("C" + far, everyFrame());
        }
        shot("perf-c48");
        command("fill -10 -60 60 10 -50 60 air");
        emptied();
    }

    /** D: 54 枠のチェスト。回ごとに違うアイテムを入れるので、開くときの値にはアイテムの絵を作る費用も入る。比べる相手に、同じ中身の Minecraft のチェストも開く。 */
    private static void container() {
        command(FRONT);
        Pair before = pair("画面なし");
        for (int round = 1; round <= ROUNDS; round++) {
            int now = round;
            Opening o = PerfMeter.opening(PerfContainer.SESSION, () -> server(p -> PerfContainer.open(p, now)));
            note("D 開く\t最長 %.1f\t映るまで %.1f", o.longest(), o.shown());
            value("D longest", o.longest());
            value("D shown", o.shown());
            doing(() -> key(InputConstants.KEY_ESCAPE));
            emptied();
            // 開く瞬間の内訳: アイテムの無いページを開くときと、ビューを 1 つ作るだけのとき
            Opening plain = PerfMeter.opening("perf_plain", () -> server(p -> EnderFrameAPI.get().open(p, Ui.datapack(STILL).session("perf_plain"))));
            value("参考 アイテムの無いページ longest", plain.longest());
            doing(() -> key(InputConstants.KEY_ESCAPE));
            emptied();
            Opening pictures = PerfMeter.opening("perf_pictures", () -> server(p -> EnderFrameAPI.get().open(p, Ui.html(PerfContainer.pictures(now + 2 * ROUNDS)).size(178, 222).session("perf_pictures"))));
            value("参考 アイテムの絵 54 個のページ longest", pictures.longest());
            doing(() -> key(InputConstants.KEY_ESCAPE));
            emptied();
            value("参考 ビューを作る", on(() -> {
                long from = System.nanoTime();
                var view = ClientViews.create(178, 222, 2f, n -> n, x -> { });
                double ms = (System.nanoTime() - from) / 1e6;
                view.close();
                return ms;
            }));
            Opening again = PerfMeter.opening(PerfContainer.SESSION, () -> server(p -> PerfContainer.open(p, now)));
            value("参考 同じアイテムの 2 回目 longest", again.longest());
            Pair ours = pair("D");
            if (round == 1) shot("perf-d");
            doing(() -> key(InputConstants.KEY_ESCAPE));
            emptied();
            value("参考 Minecraft のチェスト longest", PerfMeter.opening(null, () -> server(p -> PerfContainer.openVanilla(p, now + ROUNDS))).longest());
            Pair vanilla = pair("Minecraft のチェスト");
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> MC.screen == null, 5000);
            Pair after = pair("画面なし");
            Base base = Base.of(before, after);
            against("D", ours, base);
            against("参考 Minecraft のチェスト", vanilla, base);
            before = after;
        }
    }

    /** E: 追跡表示を、囲いの中を歩き回る牛 30 体と 100 体で。10 体に 1 体は子牛（育つまでの残り時間が毎 tick 変わる）。 */
    private static void trackers() {
        // 牛が追跡の範囲（32）の外へ出て、板が減らないように囲う
        command(FRONT, "fill -12 -60 2 12 -59 2 barrier", "fill -12 -60 26 12 -59 26 barrier", "fill -12 -60 2 -12 -59 26 barrier", "fill 12 -60 2 12 -59 26 barrier");
        int there = 0;
        for (int count : new int[] {30, 100}) {
            for (; there < count; there++) {
                command("summon cow %d.5 -60 %d.5 {PersistenceRequired:1b,Age:%d}".formatted(-7 + there % 15, 5 + there / 15 * 2, there % 10 == 0 ? -24000 : 0));
            }
            sleep(1500);
            String key = count == 30 ? "E1" : "E2";
            Pair before = pair("牛 " + count);
            for (int round = 1; round <= ROUNDS; round++) {
                CompatCheck.longestGap.set(0);
                command("ef hud set @a enderframelib:devtest_perf_tracker perf_tracker");
                int least = Math.min(count, TrackerBoards.LIMIT) / 2; // 歩き回るので、画面の外にいる牛には出ない
                if (!until(() -> on(WebHudRenderer::trackerBoards) >= least, 20_000)) say(false, "板がそろわない（%d 枚）", on(WebHudRenderer::trackerBoards));
                sleep(1000);
                value("参考 " + key + " 出す瞬間 longest", CompatCheck.longestGap.get() / 1e6); // 線には無い。目標は EF3-3
                long packets = packets(), from = System.nanoTime();
                Pair with = pair(key);
                double perSecond = (packets() - packets) / ((System.nanoTime() - from) / 1e9);
                note("%s\t板 %d 枚\t送ったパケット %.1f/秒", key, on(WebHudRenderer::trackerBoards), perSecond);
                if (perSecond > 4.5) say(false, "追跡の値を 5 tick に 1 回より多く送った（%.1f/秒）", perSecond);
                if (round == 1) shot("perf-" + key.toLowerCase(Locale.ROOT));
                command("ef hud clear @a");
                emptied();
                Pair after = pair("牛 " + count);
                Base base = Base.of(before, after);
                against(key, with, base);
                value(key + " tick", with.paced.tick() - base.tick);
                before = after;
            }
        }
    }

    /** G: 閲覧者 40 人のページで、毎 tick 50 個の値を変える。書き出し（普段は通信のスレッド）も 1 tick に含めるので、少し多めに出る。 */
    private static void viewers() {
        int people = 40, values = 50, ticks = 400;
        server(host -> {
            for (int round = 0; round <= ROUNDS; round++) {
                UIStateImpl state = (UIStateImpl) UIStateManager.createState("perf:busy", "perf_viewers");
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                long[] sent = new long[2];
                state.setPacketSender((p, packet) -> {
                    if (!(packet instanceof StateDeltaS2CPacket delta)) return;
                    buf.clear();
                    StateDeltaS2CPacket.STREAM_CODEC.encode(buf, delta);
                    sent[0]++;
                    sent[1] += buf.readableBytes();
                });
                change(state, values, 0);
                for (int i = 0; i < people; i++) state.addViewer(new FakePlayer(host.serverLevel(), new GameProfile(UUID.randomUUID(), "perf" + i)));
                long from = System.nanoTime();
                for (int t = 1; t <= ticks; t++) {
                    change(state, values, t);
                    state.flush();
                }
                double ms = (System.nanoTime() - from) / 1e6 / ticks;
                if (round > 0) { // 初めの回は暖機
                    value("G packets", sent[0] / (double) people / ticks);
                    value("G KB/s", sent[1] / 1024.0 / people / ticks * 20);
                    value("G tick", ms);
                }
                state.close();
                buf.release();
            }
        });
    }

    private static void change(UIStateImpl state, int values, int tick) {
        for (int i = 0; i < values; i++) {
            String key = "machine_value_" + i;
            if (i < 25) state.set(key, i * 1000 + tick);
            else if (i < 45) state.set(key, i + tick / 20.0);
            else state.set(key, "running " + tick);
        }
    }

    // ------------------------------------------------------------------ 判定

    private static void report() throws IOException {
        List<String> out = new ArrayList<>(List.of("item\tmedian\tleast\tmost\tline\tresult"));
        VALUES.forEach((key, values) -> {
            List<Double> s = values.stream().sorted().toList();
            double least = s.getFirst(), most = s.getLast(), middle = s.get(s.size() / 2);
            Line line = key.startsWith("参考") ? null : key.endsWith(" late") ? LATE : LINES.get(key);
            double limit = line == null ? Double.NaN : LOW ? line.low : line.dev;
            out.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%.3f\t%s\t%s", key, middle, least, most, line == null ? "-" : String.valueOf(limit), verdict(middle, most - least, limit)));
        });
        DIFFS.forEach((key, d) -> {
            double limit = LOW ? LINES.get(key).low : LINES.get(key).dev;
            out.add(String.format(Locale.ROOT, "%s\t%.3f\t%.3f\t%.3f\t%s\t%s", key, d.value(), d.low(), d.high(), limit, d.verdict(limit)));
        });
        for (String l : out) EnderFrameLib.LOGGER.info("[perf] {}", l);
        out.add("");
        out.addAll(RAW);
        Files.write(Path.of("compat", "perf-" + SCENES + (everyFrame() ? "-every" : "") + ".tsv"), out);
    }

    /** 線までの余裕よりばらつきが大きければ、合否を付けない。 */
    static String verdict(double middle, double spread, double limit) {
        if (Double.isNaN(limit)) return "-";
        if (Math.abs(limit - middle) < spread) return "undecided";
        return middle <= limit ? "pass" : "FAIL";
    }
}
