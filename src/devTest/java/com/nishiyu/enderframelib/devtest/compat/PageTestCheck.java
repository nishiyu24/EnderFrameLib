package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;

/**
 * ワールドにいる間に {@code /ef dev test} でページの試験を動かす（{@code -Dcompat.check=pagetest}。EF13-4）。ページは {@code devtest_tested.html}。起動の引数で
 * 動かす形は、サンプルの MOD（{@code examples/tiny-quarry} の {@code runPageTests}）が見せる。
 */
final class PageTestCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Path OURS = MC.gameDirectory.toPath().resolve("enderframelib"), TEST = OURS.resolve("tests/devtest_tested.json"),
            KNOWN = OURS.resolve("tests/devtest_tested/bought.png"), DIFF = OURS.resolve("test-results/devtest_tested/bought.diff.png");

    private PageTestCheck() {}

    static void run() throws Exception {
        Files.createDirectories(KNOWN.getParent());
        Files.deleteIfExists(KNOWN);
        try (Stream<Path> others = Files.list(TEST.getParent())) {
            say(others.allMatch(f -> f.getFileName().toString().startsWith("devtest_tested")), "ほかの試験は無い");
        }
        Files.writeString(TEST, """
                {"page": "enderframelib:devtest_tested", "size": [300, 260], "scale": 2, "values": {"gold": 120}, "steps": [
                  {"type": "Alex", "into": "#name"}, {"expect": "#said", "text": "Alex"},
                  {"click": "#buy"}, {"sent": "buy", "value": "sword"},
                  {"set": {"gold": 20}}, {"expect": "#gold", "text": "20"}, {"shot": "bought"}
                ]}
                """);
        String first = test("0 ");
        say(first.contains("bought: no accepted picture yet") && !first.contains("step "), "操作は全て通り、絵だけが無い: %s", first);
        PagesCheck.answer("ef dev test accept", "1");
        say(until(() -> Files.exists(KNOWN), 5_000), "撮った絵を認める");
        String again = test("1 ");
        say(again.matches("(?s).*: 1 (?:/|of) 1 .*") && !again.contains("bought"), "もう一度動かすと、同じ絵: %s", again);
        BufferedImage known = ImageIO.read(KNOWN.toFile());
        say(known.getWidth() == 600 && known.getHeight() == 520, "2 倍で撮れる: %d × %d", known.getWidth(), known.getHeight());
        known.setRGB(10, 500, known.getRGB(10, 500) ^ 0xFFFFFF);
        ImageIO.write(known, "png", KNOWN.toFile());
        String changed = test("0 ");
        say(changed.contains("bought: 1 pixels differ, in 1 x 1 at (10, 500)") && Files.exists(DIFF), "1 画素違えば落ちる: %s", changed);
        say(on(() -> MC.screen == null), "試験のページは、画面に出ない");
    }

    /** 全ての試験を動かし、終わりの行（{@code 1 / 1 件} の、合格の数 {@code good} の後）が出たチャットを返す。 */
    private static String test(String good) {
        PagesCheck.answer("ef dev test", ": " + good);
        until(() -> PagesCheck.chat().matches("(?s).*: " + good + "(?:/|of) 1 .*"), 30_000);
        return PagesCheck.chat();
    }
}
