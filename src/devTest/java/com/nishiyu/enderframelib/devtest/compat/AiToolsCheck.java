package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.devtest.container.SampleMachine;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/**
 * ワールドにいる間に {@code /ef dev ai on} で AI のツールとつなぐ（{@code -Dcompat.check=aitools}。EF13-8）。AI のツールの代わりに、チャットの「コピー」の設定どおりに
 * 別の Java を動かして、前の形（initialize）で話す。{@code -Dcompat.ai=<分>} なら、その後に {@code compat/ai.json} へ設定を書き、本物の AI のツールが
 * つながるのを待つ（{@code compat/ai.done} が出来るまで）。
 */
final class AiToolsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Path OURS = MC.gameDirectory.toPath().resolve("enderframelib"), LINK = OURS.resolve("ai-link.properties"), PAGE = OURS.resolve("pages/devtest_ai.html"), PAGE3D = OURS.resolve("pages/devtest_ai3d.html"), CSS = OURS.resolve("pages/devtest_ai.css");

    private AiToolsCheck() {}

    static void run() throws Exception {
        say(!Files.exists(LINK) && PagesCheck.answer("ef dev ai", "/ef dev ai on").contains("/ef dev ai on"), "初めは、つなげない");
        String chat = PagesCheck.answer("ef dev ai on", "[");
        say(Files.exists(LINK), "つなげるようにする: %s", chat);
        String settings = on(AiToolsCheck::copied);
        Files.createDirectories(PAGE.getParent());
        Files.writeString(PAGE, "<link rel=stylesheet href=devtest_ai.css><h1 id=title>Shop {{gold}}</h1><button id=buy onclick=\"server:buy:sword\">Buy</button><input id=pin type=password data-model=pin><input id=name data-model=name>");
        Files.writeString(CSS, "body { margin: 0; background: #203040; color: white } #title { margin: 0; color: #ff0000 }");
        String box = "style='position:absolute;top:0;width:100px;height:100px;left:";
        Files.writeString(PAGE3D, "<body style='margin:0;background:#203040'><mc-scene id=pit " + box + "0' data-blocks='0,0,0:minecraft:stone;1,0,0:minecraft:barrel' auto-rotate=true></mc-scene><mc-entity id=cow entity='minecraft:cow' " + box + "100px'></mc-entity>"
                + "<mc-entity id=none entity='minecraft:nobody' " + box + "200px'></mc-entity><p style='position:absolute;top:100px;margin:0'>{{title}}</p>");
        try (Tool tool = new Tool(settings)) {
            use(tool);
            PagesCheck.answer("ef dev ai off", "AI");
            JsonObject off = tool.call("pages", "");
            say(!Files.exists(LINK) && off.has("isError") && text(off).startsWith("Minecraft is not running"), "切ると、つながらない: %s", text(off));
        }
        if (System.getProperty("compat.ai") != null) real();
        Files.deleteIfExists(PAGE);
        Files.deleteIfExists(PAGE3D);
        Files.deleteIfExists(CSS);
    }

    private static void use(Tool tool) throws Exception {
        String pages = text(tool.call("pages", ""));
        say(pages.startsWith("Minecraft ") && pages.contains(", in a world"), "つながる: %s", pages);
        say(on(() -> MC.screen == null) && text(tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120,\"values\":{\"gold\":5}")).startsWith("Opened ai/pages:devtest_ai, 240 x 120."), "開く");
        JsonObject first = tool.call("picture", "\"page\":\"ai/pages:devtest_ai\",\"compare\":true");
        say(red(image(first, 0)) > 50 && blue(image(first, 0)) == 0, "撮る: %s", text(first));
        Files.writeString(CSS, Files.readString(CSS).replace("#ff0000", "#0000ff"));
        CompatCheck.sleep(1500); // 見張りの回が過ぎても、画面に出していないページの変化は、ツールが見つける
        JsonObject changed = tool.call("picture", "\"page\":\"ai/pages:devtest_ai\",\"compare\":true");
        say(blue(image(changed, 0)) > 50 && red(image(changed, 0)) == 0 && text(changed).contains("Changed since its files were edited: "), "CSS を直して撮り直す: %s", text(changed));
        String css = Files.readString(CSS);
        Files.writeString(CSS, css + "\n#buy { colour: red }");
        String mistake = text(tool.call("picture", "\"page\":\"ai/pages:devtest_ai\""));
        say(mistake.contains("1 problem in ai/pages:devtest_ai:") && mistake.contains("devtest_ai.css:2") && mistake.contains("colour"), "書き間違いは、聞かなくても分かる: %s", mistake);
        Files.writeString(CSS, css);
        say(text(tool.call("inspect", "\"page\":\"ai/pages:devtest_ai\",\"selector\":\"#title\"")).contains("#title  pages:devtest_ai.css:1 {"), "規則の書いてある行が分かる");
        say(text(tool.call("click", "\"page\":\"ai/pages:devtest_ai\",\"selector\":\"#buy\"")).contains("The page sent the action buy with \"sword\""), "押すと、動作が AI に返る");
        tool.call("type", "\"page\":\"ai/pages:devtest_ai\",\"into\":\"#pin\",\"text\":\"4321\"");
        String values = text(tool.call("values", "\"page\":\"ai/pages:devtest_ai\""));
        say(values.contains("pin = ••••") && !values.contains("4321"), "パスワードは返らない: %s", values);
        say(on(() -> MC.screen == null), "撮るページは、画面に出ない");

        JsonObject window = tool.call("picture", "\"window\":true");
        BufferedImage whole = image(window, 0);
        save("ai_window", whole);
        say(sign(whole), "つながっている間は、画面の上に印が出る（%d × %d）", whole.getWidth(), whole.getHeight());
        String shown = text(tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120,\"show\":true"));
        say(on(() -> MC.screen != null) && !shown.contains("isError"), "画面に出して開く: %s", shown);
        String click = text(tool.call("click", "\"selector\":\"#buy\",\"page\":\"ai/pages:devtest_ai\""));
        say(click.contains("The page sent the action buy with \"sword\""), "画面に出したページも押せる: %s", click);
        String times = text(tool.call("times", "\"page\":\"ai/pages:devtest_ai\",\"ms\":500"));
        say(times.startsWith("Opening: ") && times.contains(" from the request to the first picture.") && times.contains("<- longest") && times.contains("pages:devtest_ai "), "画面に出したページの時間を、段に分けて言う: %s", times);
        BufferedImage over = image(tool.call("picture", "\"window\":true"), 0);
        save("ai_window_page", over);
        say(sign(over), "画面を開いていても、印は手前");
        doing(() -> MC.screen.onClose());
        tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120,\"show\":true");
        keys(tool);
        doing(() -> MC.screen.onClose());
        String[] left = {""};
        say(until(() -> !(left[0] = pages(tool)).contains("ai/"), 3_000), "プレイヤーが閉じたら、無くなる: %s", left[0]);
        tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120");
        String hover = text(tool.call("hover", "\"selector\":\"#buy\",\"page\":\"ai/pages:devtest_ai\""));
        say(hover.startsWith("The mouse is on #buy."), "画面に出していないページは、指せる: %s", hover);
        many(tool, "動かないページ", "ai/pages:devtest_ai", 240);
        boolean draws = pages.startsWith("Minecraft 1.21"); // 26 は、3D とエンティティをまだ描かない
        turning(tool, draws, false);
        turning(tool, draws, true);
        doing(() -> MC.screen.onClose());
        theirs(tool);
    }

    /** 画面に出したページを、キーで動かす。 */
    private static void keys(Tool tool) throws IOException {
        String page = "\"page\":\"ai/pages:devtest_ai\"";
        tool.call("type", page + ",\"into\":\"#name\",\"text\":\"Alexx\"");
        tool.call("key", page + ",\"key\":\"Backspace\"");
        String typed = text(tool.call("values", page));
        say(typed.contains("name = Alex\n") || typed.endsWith("name = Alex"), "Backspace で 1 字消える: %s", typed);
        tool.call("key", page + ",\"key\":\"Shift+Tab\"");
        tool.call("type", page + ",\"text\":\"77\"");
        String moved = text(tool.call("values", page));
        say(moved.contains("pin = ••") && moved.contains("name = Alex"), "Shift+Tab で前の欄へ移る: %s", moved);
        tool.call("key", page + ",\"key\":\"Shift+Tab\"");
        String entered = text(tool.call("key", page + ",\"key\":\"Enter\""));
        say(entered.contains("The page sent the action buy with \"sword\""), "ボタンへ移って、Enter で押せる: %s", entered);
    }

    /** プレイヤーが開いたページを押すと、プレイヤーが押したのと同じに、サーバーへ届く。 */
    private static void theirs(Tool tool) throws IOException {
        MC.execute(() -> MC.player.connection.sendCommand("efdev machine"));
        say(until(() -> MC.screen instanceof SampleMachine.MachineScreen && OnPage.text("#count").matches("\\d+"), 10_000), "プレイヤーが機械のページを開く");
        String first = OnPage.text("#pressed"); // 1 度も押していなければ、サーバーはまだ値を送っていない
        int before = first.matches("\\d+") ? Integer.parseInt(first) : 0;
        String pressed = text(tool.call("click", "\"page\":\"" + SampleMachine.INSTANCE + "\",\"selector\":\"#press\""));
        say(until(() -> OnPage.text("#pressed").equals(String.valueOf(before + 1)), 5_000), "プレイヤーのページを押すと、サーバーの数が変わる（%d → %s）: %s", before, OnPage.text("#pressed"), pressed);
        doing(() -> MC.screen.onClose());
    }

    /** 回り続ける 3D とエンティティのあるページも、待たずに、いつも同じ絵で撮れる。{@code show} なら、画面に出したページ。 */
    private static void turning(Tool tool, boolean draws, boolean show) throws IOException {
        String opened = text(tool.call("open", "\"name\":\"pages:devtest_ai3d\",\"width\":320,\"height\":120,\"show\":" + show));
        say(opened.contains("Values that the page reads and nobody has set: title.") && opened.contains(draws ? "empty box: mc-entity#none (there is no entity minecraft:nobody)." : "empty box: mc-entity#cow, mc-entity#none, mc-scene#pit (this version of Minecraft does not draw them yet).") && opened.contains(PAGE3D.getFileName().toString()), "開いた答え: %s", opened);
        JsonObject last = tool.call("picture", "\"page\":\"ai/pages:devtest_ai3d\"");
        BufferedImage picture = image(last, 0);
        save("ai_3d" + (show ? "_shown" : ""), picture);
        say(draws == colors(picture, 0, 100) > 10 && draws == colors(picture, 100, 200) > 10 && colors(picture, 200, 300) == 1, "場面とエンティティが写り、無いエンティティの所は空（%d・%d・%d 色）", colors(picture, 0, 100), colors(picture, 100, 200), colors(picture, 200, 300));
        many(tool, show ? "回る 3D のある、画面に出したページ" : "回る 3D のあるページ", "ai/pages:devtest_ai3d", 320);
        String same = text(tool.call("picture", "\"page\":\"ai/pages:devtest_ai3d\""));
        say(same.contains("Nothing changed since the last picture."), "3D は、いつ撮っても同じ絵: %s", same);
    }

    private static void many(Tool tool, String which, String page, int width) throws IOException {
        List<Double> took = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long from = System.nanoTime();
            if (image(tool.call("picture", "\"page\":\"" + page + "\""), 0).getWidth() != width) say(false, "続けて撮れる: %s", which);
            took.add((System.nanoTime() - from) / 1e6);
        }
        took.sort(null);
        say(took.get(10) < 500, "%s を撮る時間 20 回の中央 %.0f ms、最大 %.0f ms", which, took.get(10), took.getLast());
    }

    /** 絵の横 {@code from} から {@code to} までにある色の数（背景も 1 色）。 */
    private static long colors(BufferedImage image, int from, int to) { return java.util.Arrays.stream(image.getRGB(from, 0, to - from, 100, null, 0, to - from)).distinct().count(); }

    private static String pages(Tool tool) {
        try {
            return text(tool.call("pages", ""));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** 本物の AI のツールを待つ。 */
    private static void real() throws Exception {
        Files.writeString(CSS, Files.readString(CSS).replace("#0000ff", "#ff0000"));
        PagesCheck.answer("ef dev ai on", "[");
        Path done = Path.of("compat/ai.done");
        Files.deleteIfExists(done);
        Files.writeString(Path.of("compat/ai.json"), on(AiToolsCheck::copied));
        say(until(() -> Files.exists(done), Long.getLong("compat.ai") * 60_000), "本物の AI のツールが終えた");
        Files.deleteIfExists(Path.of("compat/ai.json"));
        CompatCheck.note("終わりの CSS: %s", Files.readString(CSS));
        PagesCheck.answer("ef dev ai off", "AI");
    }

    /** 「コピー」を押すとコピーされる文。 */
    static String copied() throws ReflectiveOperationException {
        var all = ChatComponent.class.getDeclaredField("allMessages");
        all.setAccessible(true);
        for (Object message : (List<?>) all.get(MC.gui.getChat())) {
            for (Component part : ((GuiMessage) message).content().toFlatList()) {
                ClickEvent click = part.getStyle().getClickEvent();
                if (click != null && click.getAction() == ClickEvent.Action.COPY_TO_CLIPBOARD) return click.getValue();
            }
        }
        throw new IllegalStateException("no text to copy");
    }

    /** 画面の上の真ん中に、印の青い帯があるか（ワールドの上と、ページの上で同じ色）。 */
    private static boolean sign(BufferedImage window) {
        int rgb = window.getRGB(window.getWidth() / 2, 1);
        return (rgb & 255) > (rgb >> 16 & 255) + 60 && (rgb >> 16 & 255) < 80;
    }

    private static int red(BufferedImage image) { return count(image, 16); }

    private static int blue(BufferedImage image) { return count(image, 0); }

    /** {@code shift} の色だけが強い画素の数。 */
    private static int count(BufferedImage image, int shift) {
        int n = 0;
        for (int rgb : image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth())) if ((rgb >> shift & 255) > 200 && (rgb >> 8 & 255) < 80 && (rgb >> 16 - shift & 255) < 80) n++;
        return n;
    }

    static void save(String name, BufferedImage image) throws IOException { ImageIO.write(image, "png", Path.of("compat", name + ".png").toFile()); }

    static String text(JsonObject answer) { return answer.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }

    static BufferedImage image(JsonObject answer, int number) throws IOException {
        JsonArray content = answer.getAsJsonArray("content");
        if (content.size() <= number + 1) throw new IOException(text(answer));
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(content.get(number + 1).getAsJsonObject().get("data").getAsString())));
    }

    /** 設定どおりに動かした、AI のツールの代わり。 */
    static final class Tool implements AutoCloseable {
        private final Process process;
        private final BufferedWriter out;
        private final BufferedReader in;
        private int id;

        /** @param settings チャットの「コピー」でコピーされる設定 */
        Tool(String settings) throws IOException {
            JsonObject server = JsonParser.parseString(settings).getAsJsonObject().getAsJsonObject("mcpServers").getAsJsonObject("enderframelib");
            List<String> command = new ArrayList<>(List.of(server.get("command").getAsString()));
            server.getAsJsonArray("args").forEach(a -> command.add(a.getAsString()));
            process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            out = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
            JsonObject hello = ask("initialize", "\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},\"clientInfo\":{\"name\":\"check\",\"version\":\"1\"}");
            say(hello.get("protocolVersion").getAsString().equals("2025-06-18"), "設定どおりに動かすと、話せる: %s", hello.get("serverInfo"));
            out.write("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}\n");
        }

        JsonObject call(String tool, String arguments) throws IOException { return ask("tools/call", "\"name\":\"" + tool + "\",\"arguments\":{" + arguments + "}"); }

        private JsonObject ask(String method, String params) throws IOException {
            out.write("{\"jsonrpc\":\"2.0\",\"id\":" + ++id + ",\"method\":\"" + method + "\",\"params\":{" + params + "}}\n");
            out.flush();
            String line = in.readLine();
            if (line == null) throw new IOException("the program ended");
            return JsonParser.parseString(line).getAsJsonObject().getAsJsonObject("result");
        }

        @Override
        public void close() throws IOException, InterruptedException {
            out.close();
            say(process.waitFor(5, TimeUnit.SECONDS), "入力を閉じると、終わる");
            process.destroyForcibly();
        }
    }
}
