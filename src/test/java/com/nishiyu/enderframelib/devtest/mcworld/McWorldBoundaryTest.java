package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** コピーのワールド（{@code devtest/mcworld}）を、いつでも別のリポジトリへ移せる形に保つ: 外への依存は決めた所だけ、外からの参照は無い。 */
class McWorldBoundaryTest {
    private static final String HERE = "com.nishiyu.enderframelib.devtest.mcworld", MOD = "com.nishiyu.enderframelib.";
    private static final Path ROOT = Path.of("src/devTest/java/com/nishiyu/enderframelib/devtest/mcworld"), ASSETS = Path.of("src/devTest/resources/assets/mcworld");
    /** 使ってよい外の型（Netty は、中のワールドのパケットをバイトにする所と、その接続の開閉の状態だけ）。 */
    private static final List<String> ALLOWED = List.of("java.", "com.mojang.", "net.minecraft.", "net.neoforged.", "org.joml.", "org.lwjgl.", "org.slf4j.",
            "org.jetbrains.annotations.", "it.unimi.dsi.fastutil.", "io.netty.buffer.", "io.netty.channel.embedded.", "io.netty.handler.codec.DecoderException", "io.github.bulixengine.extension.", "io.github.bulixengine.host.", "io.github.bulixengine.web.");
    /** 模型と絵の名前だけを書いてよいファイル。 */
    private static final List<String> NAMED = List.of("blockstates/monitor.json", "models/item/monitor.json", "blockstates/gate.json", "models/block/gate.json", "models/item/gate.json");
    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?([\\w.]+);", Pattern.MULTILINE);

    private static List<Path> sources(Path root) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    /** EnderFrameLib に触ってよい型と、そこから使ってよいパッケージ（画面・ページはクライアント、モニターのブロックは公開 API）。 */
    private static final Map<String, List<String>> TOUCHES = Map.of("McWorldScreen.java", List.of(MOD + "api.", MOD + "client."), "Monitor.java", List.of(MOD + "api."));

    @Test
    void onlyTheScreenAndTheMonitorTouchTheMod() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources(ROOT)) {
            String text = Files.readString(p), name = p.getFileName().toString();
            Matcher m = IMPORT.matcher(text);
            while (m.find()) if (ALLOWED.stream().noneMatch(m.group(1)::startsWith) && !m.group(1).startsWith(HERE + ".") && TOUCHES.getOrDefault(name, List.of()).stream().noneMatch(m.group(1)::startsWith)) wrong.add(name + ": " + m.group(1));
            String rest = IMPORT.matcher(text).replaceAll("").replace(HERE, "");
            if (rest.contains(MOD) || rest.contains("io.github.bulixengine.core") || rest.contains("io.github.bulixengine.common")) wrong.add(name + ": 完全な名前での参照");
        }
        assertEquals(List.of(), wrong);
    }

    @Test
    void nothingOutsideRefersToIt() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("src/devTest/java"), Path.of("src/test/java"))) {
            for (Path p : sources(root)) {
                if (!p.toString().replace('\\', '/').contains("/devtest/mcworld/") && Files.readString(p).contains("devtest.mcworld")) wrong.add(p.toString());
            }
        }
        assertEquals(List.of(), wrong);
    }

    /** 塊を下ろす時間は必ず限る（限らないと、作られている途中の塊を待ち続けて、サーバーが止まる）。止まらないことは {@code InnerWorldGameTest} が見る。 */
    @Test
    void chunksAreUnloadedInLimitedTime() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources(ROOT)) if (Pattern.compile("[cC]hunk\\w*(\\(\\))?\\.tick\\(\\s*\\(\\)\\s*->\\s*true").matcher(Files.readString(p)).find()) wrong.add(p.getFileName().toString());
        assertEquals(List.of(), wrong);
    }

    /** 人がいる間の刻みも、自分で時間を限る（サーバーの残り時間は、休まずに刻む GameTest のサーバーでは何十秒も溜まる）。 */
    @Test
    void aTickIsLimitedInTime() throws IOException {
        String s = Files.readString(ROOT.resolve("InnerWorld.java"));
        int at = s.indexOf("levels.tick(");
        assertTrue(at > 0 && s.startsWith("levels.tick(() -> time.getAsBoolean() && System.nanoTime() < until)", at), s.substring(Math.max(at, 0), at + 80));
    }

    /**
     * 中のワールドの仕事の続きは、中のワールドの列にだけ積み、列が空くまで閉じない。サーバー全体の列に積むと、閉じた後に回って来た続きが、もう答えない保存先を待ってサーバーを
     * 止める。止まらないことは {@code InnerWorldGameTest} が見る。
     */
    @Test
    void theWorldIsNotClosedWhileItsOwnWorkIsLeft() throws IOException {
        String level = Files.readString(ROOT.resolve("InnerLevel.java")), levels = Files.readString(ROOT.resolve("InnerLevels.java"));
        assertTrue(level.contains("public void onBlockStateChange(") && !level.contains("super.onBlockStateChange(") && level.contains("ServerParts.tasks(getChunkSource()).tell("), "the places of beds and nests");
        assertTrue(levels.contains("done &= !chunks.chunkMap.hasWork() && ServerParts.tasks(chunks).getPendingTasksCount() == 0"), "unload");
    }

    /** サーバーの側のファイルの仕事は、残りを数える {@code Errands} に頼む。数えていない仕事があると、GameTest の刻みがその終わりを待てず、試験が機械の速さで落ちる。 */
    @Test
    void workOnFilesIsCounted() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path p : sources(ROOT)) if (Files.readString(p).matches("(?s).*[iI]oPool\\(\\).*")) found.add(p.getFileName().toString());
        assertEquals(List.of("Errands.java"), found);
    }

    /** 中のワールドから抜ける人の記録は、乗り物から降ろす前に書く（乗っている物は、その人の記録の中にだけ残る）。続きから乗っていることは {@code ShelfGameTest} が見る。 */
    @Test
    void ridersAreWrittenBeforeTheyGetOff() throws IOException {
        String s = Files.readString(ROOT.resolve("InnerWorld.java"));
        int write = s.indexOf("records.write(p)"), off = s.indexOf("p.stopRiding()");
        assertTrue(write > 0 && off > write, "write " + write + ", stopRiding " + off);
    }

    /**
     * 残した景色の窓は、外のワールドを描く目（なめらかに下がり、歩くと揺れる）から見る。体の目の場所から見ると、奥が枠と一緒に揺れて、貼った絵に見える。
     * 見え方そのものは、実機の {@code mcworld.only=sway} が見張る。
     */
    @Test
    void theWindowIsSeenByTheEyeThatDraws() throws IOException {
        String s = Files.readString(ROOT.resolve("MonitorView.java"));
        int at = s.indexOf("Pane.of(");
        assertTrue(at > 0 && s.startsWith("Pane.of(face, w, EyeTracker.outer(),", at) && s.indexOf("Pane.of(", at + 1) < 0, s.substring(Math.max(at, 0), at + 90));
    }

    /** Minecraft の絵・音・模型はリポジトリに入れない（実行時に、プレイヤーの Minecraft から読む）。ブロックの見た目は、Minecraft の模型と絵の名前だけを書く。 */
    @Test
    void theAssetsAreOnlyPagesAndNames() throws IOException {
        List<String> wrong = new ArrayList<>();
        try (Stream<Path> s = Files.walk(ASSETS)) {
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                String name = ASSETS.relativize(p).toString().replace('\\', '/');
                boolean named = NAMED.contains(name) && Files.size(p) < 200 && Pattern.compile("\"(minecraft|mcworld):block/").matcher(Files.readString(p)).find();
                if (!name.endsWith(".html") && !name.endsWith(".css") && !named) wrong.add(name);
            }
        }
        assertEquals(List.of(), wrong);
    }
}
