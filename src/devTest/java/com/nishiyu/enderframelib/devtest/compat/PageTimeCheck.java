package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.away;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.button;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.f12;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.has;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.opened;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.shut;
import static com.nishiyu.enderframelib.devtest.compat.PanelCheck.text;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.time.PageStage;
import com.nishiyu.enderframelib.devtools.time.PageTimes;
import com.nishiyu.enderframelib.devtools.time.PageWork;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/**
 * 「計測」のタブの、ページの分（{@code pagetime}。EF13-5）: わざと遅くしたページ（大きい画像・遅いスクリプト・要素の多いページ）で、遅い段が一番長く出ること、段の
 * 合計が全体と同じこと、離れるとページを測らないことを、本物の画面で見る。スクリプトは、Rhino がある起動（{@code -PefKubejs}）だけ。
 */
final class PageTimeCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Path PAGES = MC.gameDirectory.toPath().resolve("enderframelib/pages");

    /** フォルダーのページの {@code .js} は読まないので、ページの中に書く。 */
    private static final String SCRIPT = "var end = Date.now() + 150; while (Date.now() < end) {}\nfunction step() { document.getElementById('h').style.color = 'rgb(' + (Date.now() % 255) + ',200,200)'; requestAnimationFrame(step); }\nrequestAnimationFrame(step);";

    private PageTimeCheck() {}

    static void run() throws IOException {
        Files.createDirectories(PAGES);
        BufferedImage large = new BufferedImage(3000, 3000, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 3000; y++) for (int x = 0; x < 3000; x++) large.setRGB(x, y, 0xFF000000 | x * 31 ^ y * 17);
        Map<String, String> pages = new TreeMap<>();
        pages.put("file", "<h1>Large image</h1><img src=devtest_slow.png width=120 height=120>");
        pages.put("many", "<style>.a .b:nth-child(3n+1) > span{color:#9cf}</style>" + "<div class=a><p class=b style='margin:0'><span>some text to lay out</span></p></div>".repeat(1500));
        if (ModList.get().isLoaded("rhino")) pages.put("script", "<h1 id=h>Slow script</h1><script>" + SCRIPT + "</script>");
        try {
            ImageIO.write(large, "png", PAGES.resolve("devtest_slow.png").toFile());
            for (var each : pages.entrySet()) Files.writeString(PAGES.resolve("devtest_slow_" + each.getKey() + ".html"), "<body style='margin:0;background:#203040;color:white;font:14px sans-serif'>" + each.getValue());
            slow("file", Set.of(PageStage.FILE), "devtest_slow.png");
            slow("many", Set.of(PageStage.HTML, PageStage.STYLE, PageStage.LAYOUT, PageStage.PICTURE, PageStage.DRAW), "");
            if (pages.containsKey("script")) slow("script", Set.of(PageStage.SCRIPT), "devtest_slow_script");
            overhead();
        } finally {
            shut();
            for (String each : List.of("devtest_slow.png", "devtest_slow_file.html", "devtest_slow_many.html", "devtest_slow_script.html")) Files.deleteIfExists(PAGES.resolve(each));
        }
    }

    private static SessionContext open(String which) {
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("pages:devtest_slow_" + which).instance("devtest:slow_" + which)));
        until(() -> on(() -> MC.screen instanceof EnderScreen at && ClientWebManager.getSession(at.getWebSessionId()) != null && ClientWebManager.getSession(at.getWebSessionId()).frame().hasScene()), 10_000);
        sleep(300);
        return on(() -> ClientWebManager.getSession(((EnderScreen) MC.screen).getWebSessionId()));
    }

    private static void slow(String which, Set<PageStage> expected, String name) {
        SessionContext page = open(which);
        say(!page.work().on(), "%s: タブを出すまで、ページは測らない", which);
        f12();
        opened();
        button("tab:time");
        button("time:page");
        say(until(() -> has("#page_numbers") && page.work().on(), 3000), "%s: 「このページ」に切り替わる", which);
        button("time:reload");
        say(until(() -> has(".band") && !text("#page_numbers").contains("––"), 8000), "%s: 読み直すと、帯が出る: %s", which, text("#page_numbers"));
        sleep(2300);
        away();
        shot("pagetime-" + which);
        String longest = PanelCheck.read(p -> String.valueOf(p.stateStore().values().get("longest")), "");
        say(expected.stream().anyMatch(stage -> longest.equals(Component.translatable("enderframelib_devtools.time.page." + stage.key()).getString())), "%s: 一番長い段は %s", which, longest);
        if (!name.isEmpty()) {
            PanelCheck.press("#times_rows .row:nth-child(" + rowOf(longest) + ") .fold");
            say(until(() -> text("#times_rows").contains(name), 3000), "%s: 段を開くと、名前が出る: %s", which, text("#times_rows"));
            away();
            shot("pagetime-" + which + "-names");
            if (which.equals("script")) say(text("#page_numbers").matches("(?s).*GPU[0-9.]+ ms.*") && text("#times_rows").contains("GPU"), "%s: 動き続けるページの、GPU の時間が出る: %s", which, text("#page_numbers"));
        }
        shut();
        say(until(() -> !page.work().on(), 2000), "%s: パネルを閉じると、測らない", which);
    }

    /** 段 {@code name} の行の番号（1 から。上の余白の 1 つを足す）。 */
    private static int rowOf(String name) {
        return PanelCheck.read(p -> {
            int at = 0;
            for (var each : p.dom().querySelectorAll("#times_rows > div")) {
                at++;
                if (each.getTextContent().contains(name)) return at;
            }
            return 2;
        }, 2);
    }

    /** 動き続けるページで、段の合計と全体の差と、測る間のフレームの長さ。 */
    private static void overhead() {
        SessionContext page = open("many");
        double without = PanelCheck.pace();
        PageWork work = on(() -> new PageWork(page));
        try {
            double with = PanelCheck.pace();
            on(work::take);
            page.work().asked();
            page.post(page::readAgain);
            sleep(1500);
            PageTimes times = on(work::take);
            PageTimes.Opening opening = times.opening();
            double sum = opening == null ? 0 : opening.stages().stream().mapToDouble(PageTimes.Stage::ms).sum();
            say(opening != null && opening.shown() && Math.abs(sum - opening.ms()) < 0.01, "段の合計 %.3f ms は、全体 %.3f ms と同じ", sum, opening == null ? 0 : opening.ms());
            note("測らないと 1 フレーム %.2f ms、測ると %.2f ms。%s", without, with, opening == null ? "" : String.format(Locale.ROOT, "切れの数 %d", opening.spans().size()));
        } finally {
            doing(work::stop);
            PanelCheck.closeAll();
        }
    }
}
