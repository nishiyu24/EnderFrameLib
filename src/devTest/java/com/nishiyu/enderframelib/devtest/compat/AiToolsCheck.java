package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
 * 世界にいる間に {@code /ef dev ai on} で AI の道具とつなぐ（{@code -Dcompat.check=aitools}。EF13-8）。AI の道具の代わりに、チャットの「写す」の設定どおりに
 * 別の Java を動かして、前の形（initialize）で話す。{@code -Dcompat.ai=<分>} なら、その後に {@code compat/ai.json} へ設定を書き、本物の AI の道具が
 * つながるのを待つ（{@code compat/ai.done} が出来るまで）。
 */
final class AiToolsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Path OURS = MC.gameDirectory.toPath().resolve("enderframelib"), LINK = OURS.resolve("ai-link.properties"), PAGE = OURS.resolve("pages/devtest_ai.html"), CSS = OURS.resolve("pages/devtest_ai.css");

    private AiToolsCheck() {}

    static void run() throws Exception {
        say(!Files.exists(LINK) && PagesCheck.answer("ef dev ai", "/ef dev ai on").contains("/ef dev ai on"), "初めは、つなげない");
        String chat = PagesCheck.answer("ef dev ai on", "[");
        say(Files.exists(LINK), "つなげるようにする: %s", chat);
        String settings = on(AiToolsCheck::copied);
        Files.createDirectories(PAGE.getParent());
        Files.writeString(PAGE, "<link rel=stylesheet href=devtest_ai.css><h1 id=title>Shop {{gold}}</h1><button id=buy onclick=\"server:buy:sword\">Buy</button><input id=pin type=password data-model=pin>");
        Files.writeString(CSS, "body { margin: 0; background: #203040; color: white } #title { margin: 0; color: #ff0000 }");
        JsonObject server = JsonParser.parseString(settings).getAsJsonObject().getAsJsonObject("mcpServers").getAsJsonObject("enderframelib");
        List<String> command = new ArrayList<>(List.of(server.get("command").getAsString()));
        server.getAsJsonArray("args").forEach(a -> command.add(a.getAsString()));
        try (Tool tool = new Tool(command)) {
            use(tool);
            PagesCheck.answer("ef dev ai off", "AI");
            JsonObject off = tool.call("pages", "");
            say(!Files.exists(LINK) && off.has("isError") && text(off).startsWith("Minecraft is not running"), "切ると、つながらない: %s", text(off));
        }
        if (System.getProperty("compat.ai") != null) real();
        Files.deleteIfExists(PAGE);
        Files.deleteIfExists(CSS);
    }

    private static void use(Tool tool) throws Exception {
        String pages = text(tool.call("pages", ""));
        say(pages.startsWith("Minecraft ") && pages.contains(", in a world"), "つながる: %s", pages);
        say(on(() -> MC.screen == null) && text(tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120,\"values\":{\"gold\":5}")).startsWith("Opened ai/pages:devtest_ai, 240 x 120."), "開く");
        JsonObject first = tool.call("picture", "\"page\":\"ai/pages:devtest_ai\",\"compare\":true");
        say(red(image(first, 0)) > 50 && blue(image(first, 0)) == 0, "撮る: %s", text(first));
        Files.writeString(CSS, Files.readString(CSS).replace("#ff0000", "#0000ff"));
        CompatCheck.sleep(1500); // 見張りの回が過ぎても、画面に出していない頁の変化は、道具が見つける
        JsonObject changed = tool.call("picture", "\"page\":\"ai/pages:devtest_ai\",\"compare\":true");
        say(blue(image(changed, 0)) > 50 && red(image(changed, 0)) == 0 && text(changed).contains(" pixels differ from the last picture"), "CSS を直して撮り直す: %s", text(changed));
        say(text(tool.call("click", "\"page\":\"ai/pages:devtest_ai\",\"selector\":\"#buy\"")).contains("The page sent the action buy with \"sword\""), "押すと、動作が AI に返る");
        tool.call("type", "\"page\":\"ai/pages:devtest_ai\",\"into\":\"#pin\",\"text\":\"4321\"");
        String values = text(tool.call("values", "\"page\":\"ai/pages:devtest_ai\""));
        say(values.contains("pin = ••••") && !values.contains("4321"), "パスワードは返らない: %s", values);
        say(on(() -> MC.screen == null), "撮る頁は、画面に出ない");

        JsonObject window = tool.call("picture", "\"window\":true");
        BufferedImage whole = image(window, 0);
        save("ai_window", whole);
        say(sign(whole), "つながっている間は、画面の上に印が出る（%d × %d）", whole.getWidth(), whole.getHeight());
        String shown = text(tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120,\"show\":true"));
        say(on(() -> MC.screen != null) && !shown.contains("isError"), "画面に出して開く: %s", shown);
        String click = text(tool.call("click", "\"selector\":\"#buy\",\"page\":\"ai/pages:devtest_ai\""));
        say(click.contains("The page sent the action buy with \"sword\""), "画面に出した頁も押せる: %s", click);
        BufferedImage over = image(tool.call("picture", "\"window\":true"), 0);
        save("ai_window_page", over);
        say(sign(over), "画面を開いていても、印は手前");
        doing(() -> MC.screen.onClose());
        String[] left = {""};
        say(until(() -> !(left[0] = pages(tool)).contains("ai/"), 3_000), "遊ぶ人が閉じたら、無くなる: %s", left[0]);
        tool.call("open", "\"name\":\"pages:devtest_ai\",\"width\":240,\"height\":120");
        String hover = text(tool.call("hover", "\"selector\":\"#buy\",\"page\":\"ai/pages:devtest_ai\""));
        say(hover.startsWith("The mouse is on #buy."), "画面に出していない頁は、指せる: %s", hover);
        List<Double> took = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long from = System.nanoTime();
            say(image(tool.call("picture", "\"page\":\"ai/pages:devtest_ai\""), 0).getWidth() == 240, "続けて撮れる");
            took.add((System.nanoTime() - from) / 1e6);
        }
        took.sort(null);
        CompatCheck.note("頁を撮る時間 20 回の中央 %.0f ms、最大 %.0f ms", took.get(10), took.getLast());
    }

    private static String pages(Tool tool) {
        try {
            return text(tool.call("pages", ""));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** 本物の AI の道具を待つ。 */
    private static void real() throws Exception {
        Files.writeString(CSS, Files.readString(CSS).replace("#0000ff", "#ff0000"));
        PagesCheck.answer("ef dev ai on", "[");
        Path done = Path.of("compat/ai.done");
        Files.deleteIfExists(done);
        Files.writeString(Path.of("compat/ai.json"), on(AiToolsCheck::copied));
        say(until(() -> Files.exists(done), Long.getLong("compat.ai") * 60_000), "本物の AI の道具が終えた");
        Files.deleteIfExists(Path.of("compat/ai.json"));
        CompatCheck.note("終わりの CSS: %s", Files.readString(CSS));
        PagesCheck.answer("ef dev ai off", "AI");
    }

    /** 「写す」を押すと写る文。 */
    private static String copied() throws ReflectiveOperationException {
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

    /** 画面の上の真ん中に、印の青い帯があるか（世界の上と、頁の上で同じ色）。 */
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

    private static void save(String name, BufferedImage image) throws IOException { ImageIO.write(image, "png", Path.of("compat", name + ".png").toFile()); }

    private static String text(JsonObject answer) { return answer.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }

    private static BufferedImage image(JsonObject answer, int number) throws IOException {
        JsonArray content = answer.getAsJsonArray("content");
        if (content.size() <= number + 1) throw new IOException(text(answer));
        return ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(content.get(number + 1).getAsJsonObject().get("data").getAsString())));
    }

    /** 設定どおりに動かした、AI の道具の代わり。 */
    private static final class Tool implements AutoCloseable {
        private final Process process;
        private final BufferedWriter out;
        private final BufferedReader in;
        private int id;

        Tool(List<String> command) throws IOException {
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
