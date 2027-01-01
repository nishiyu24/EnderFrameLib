package com.nishiyu.enderframelib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.tooltip.TipPage.Content;
import com.nishiyu.enderframelib.client.tooltip.TipPage.Target;
import com.nishiyu.enderframelib.client.tooltip.TipWait.Show;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * ツールチップのページ 1 つの入れ物（EF8-7）: アイテムを替えた後、そのアイテムの絵が出来るまでは出さない。出すときは、いつも今のアイテムの絵。絵は、確定した
 * フレームの箱の大きさで見分ける。
 */
class TipPageTest {
    private static final PageSize SIZE = PageSize.of(200, 100, 1f);
    private static final ClientTemplate PAGE = page("""
            <style>body { margin: 0; padding: 5px; font: 8px/10px sans-serif } #box { width: calc({{percent}} * 1px); height: 20px }</style>
            <div id="box" style="width: {{percent}}px"><b id="name"></b><div id="lines"></div></div>
            """);

    /** 手で回す論理のスレッドの仕事。ゲームと同じく、頼んだフレームより後に動く。 */
    private final ArrayDeque<Runnable> logic = new ArrayDeque<>();
    private Executor was;
    private TipPage page;
    private double now;

    @BeforeEach
    void open() {
        was = ClientLogicThreads.executor();
        ClientLogicThreads.use(logic::add);
        page = new TipPage("tip-page-test", SIZE);
    }


    @AfterEach
    void close() {
        ClientWebManager.clearSession("tip-page-test");
        drain();
        ClientLogicThreads.use(was);
    }

    private void drain() { while (!logic.isEmpty()) logic.poll().run(); }

    private static ClientTemplate page(String html) { return new ClientTemplate("test:tip", com.nishiyu.enderframelib.resource.SourcedText.own(html), null); }

    private static Content percent(int percent) { return new Content(PAGE, Map.of("percent", String.valueOf(percent)), List.of()); }

    private static Target at(int slot, String item) { return new Target(slot, item, "", 0, 0); }

    /** 前のフレームで頼んだ論理の仕事と、論理の 1 フレームを済ませる。 */
    private void step() {
        drain();
        SessionTesting.step(page.session());
        drain();
    }

    private Show look(Content content, Target at) { return page.look(content, at, SIZE, now += 16); }

    /** 1 フレーム: 論理の側を済ませてから、ツールチップを出す。 */
    private Show frame(Content content, Target at) {
        step();
        return look(content, at);
    }

    private void until(Content content, Target at) {
        for (int i = 0; i < 6; i++) if (frame(content, at) == Show.PAGE) return;
        throw new AssertionError("6 フレーム待ってもページが出ない");
    }

    @Test
    void theBoxOfTheFirstElementIsTheTooltip() {
        assertEquals(Show.NOTHING, frame(percent(40), at(0, "pickaxe")));
        until(percent(40), at(0, "pickaxe"));
        assertEquals(40, page.width(), "body の余白は、ツールチップの大きさに入れない");
        assertEquals(20, page.height());
    }

    @Test
    void anotherItemNeverShowsTheOldPicture() {
        until(percent(40), at(0, "pickaxe"));
        for (int i = 0; i < 24; i++) {
            int percent = i % 2 == 0 ? 90 : 40;
            Target at = at(i % 2 == 0 ? 1 : 0, i % 2 == 0 ? "sword" : "pickaxe");
            // 替えたフレームは論理の側より先に来る
            Show show = look(percent(percent), at);
            for (int n = 0; show != Show.PAGE; n++) {
                assertEquals(Show.NOTHING, show);
                assertTrue(n < 3, "3 フレームで出る");
                show = frame(percent(percent), at);
            }
            assertEquals(percent, page.width(), "出すなら、今のアイテムの絵");
        }
    }

    /** 耐久値が減り続けるツールを指していても、ツールチップは消えない（遅れてよい）。 */
    @Test
    void theSameItemStaysWhileItsValuesChange() {
        until(percent(100), at(0, "pickaxe"));
        for (int percent = 99; percent > 60; percent--) {
            assertEquals(Show.PAGE, look(percent(percent), at(0, "pickaxe")));
            assertEquals(Show.PAGE, frame(percent(percent), at(0, "pickaxe")));
            assertEquals(percent, page.width(), "次のフレームには追い付く");
        }
    }

    /** 値の同じアイテムへ移っても、ページは変わらないので、新しいフレームを待たない。 */
    @Test
    void anItemWithTheSameValuesIsShownAtOnce() {
        until(percent(40), at(0, "pickaxe"));
        step();
        assertEquals(Show.PAGE, look(percent(40), at(1, "pickaxe")));
    }

    /** ページが使わない値だけが違っても、絵の変わらないフレームを待ち続けない。 */
    @Test
    void valuesThatThePageDoesNotUseDoNotHoldItBack() {
        until(percent(40), at(0, "pickaxe"));
        Content other = new Content(PAGE, Map.of("percent", "40", "count", "7"), List.of());
        assertEquals(Show.NOTHING, look(other, at(1, "sword")));
        until(other, at(1, "sword"));
        assertEquals(40, page.width());
    }

    /** 値を入れた直後（まだ組んでいない）に、同じ値の別のアイテムへ移る。 */
    @Test
    void valuesThatAreNotInThePictureYetDoNotCount() {
        until(percent(40), at(0, "pickaxe"));
        look(percent(90), at(0, "pickaxe"));
        assertEquals(Show.NOTHING, look(percent(90), at(1, "sword")));
        until(percent(90), at(1, "sword"));
        assertEquals(90, page.width());
    }

    /** 枠の無い一覧（JEI など）では、同じ種類でも、中身の違うアイテムへ移ったら前の絵を出さない。 */
    @Test
    void outsideOfSlotsTheItemAndTheMouseTellTheTarget() {
        until(percent(40), new Target(null, "pickaxe", "new", 10, 10));
        assertEquals(Show.NOTHING, look(percent(90), new Target(null, "pickaxe", "damage 700", 30, 10)));
        until(percent(90), new Target(null, "pickaxe", "damage 700", 30, 10));
        assertEquals(Show.PAGE, look(percent(89), new Target(null, "pickaxe", "damage 701", 30, 10)), "マウスが動いていなければ、同じアイテムの値が変わっただけ");
    }

    /** 種類の違うページは、同じ入れ物に読み込む。前のページの絵も、前のページだけの値も残さない。 */
    @Test
    void anotherPageIsReadIntoTheSameSession() {
        until(percent(40), at(0, "pickaxe"));
        ClientTemplate second = page("<div style='width: 33px; height: 44px'>{{percent}}{{own}}</div>");
        Content content = new Content(second, Map.of("own", "x"), List.of());
        Show show = look(content, at(1, "sword"));
        for (int i = 0; i < 6 && show != Show.PAGE; i++) show = frame(content, at(1, "sword"));
        assertEquals(Show.PAGE, show);
        assertEquals(33, page.width());
        assertEquals("x", read(() -> page.session().dom().getBody().getTextContent().strip()), "前のページの percent は消えている");
        until(percent(40), at(0, "pickaxe"));
        assertEquals(40, page.width());
    }

    /** 窓を小さくした直後は、前の大きさで折り返した絵を出さない。 */
    @Test
    void aFrameOfAnotherSizeIsNotShown() {
        until(percent(40), at(0, "pickaxe"));
        PageSize small = PageSize.of(120, 90, 1f);
        assertEquals(Show.NOTHING, page.look(percent(40), at(0, "pickaxe"), small, now += 16));
        step();
        assertEquals(Show.PAGE, page.look(percent(40), at(0, "pickaxe"), small, now += 16));
    }

    @Test
    void aPageWithoutAnElementGivesWayToMinecraft() {
        Content empty = new Content(page("just text"), Map.of(), List.of());
        Show show = Show.NOTHING;
        for (int i = 0; i < 40; i++) {
            Content changing = new Content(empty.template(), Map.of("tick", String.valueOf(i)), List.of());
            show = frame(changing, at(i % 2, i % 2 == 0 ? "pickaxe" : "sword"));
            assertFalse(show == Show.PAGE);
        }
        assertEquals(Show.MINECRAFT, show, "値とアイテムが替わり続けても、500 ms で戻す");
        until(percent(40), at(0, "pickaxe"));
    }

    /** Minecraft とほかの MOD の行は、色と飾りごとページに入る。 */
    @Test
    void theLinesKeepTheirStyle() {
        List<FormattedText> rows = List.of(
                Component.literal("Old Pick").withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC),
                Component.empty(),
                Component.literal("Power ").withStyle(ChatFormatting.GRAY).append(Component.literal("IV").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)),
                Component.literal(" 7 <b>Attack</b>").withStyle(ChatFormatting.UNDERLINE, ChatFormatting.STRIKETHROUGH));
        List<TipText> lines = rows.stream().map(TipText::of).toList();
        Map<String, Object> values = TipContent.values("minecraft:diamond_pickaxe", "minecraft:diamond_pickaxe[minecraft:damage=5]", 3, lines, Map.of("percent", 50, "count", "many", "rows", List.of(Map.of("a", 1))));
        assertEquals("minecraft:diamond_pickaxe[minecraft:damage=5]", values.get("item"));
        assertEquals("minecraft:diamond_pickaxe", values.get("id"));
        assertEquals("Old Pick", values.get("name"));
        assertEquals("#55ffff", values.get("color"));
        assertEquals("50", values.get("percent"));
        assertEquals("many", values.get("count"), "作り手の値が勝つ");
        assertEquals(List.of(Map.of("a", "1")), values.get("rows"));

        until(new Content(PAGE, values, lines), at(0, "pickaxe"));
        assertEquals("<span style=\"color: #55ffff; font-style: italic;\">Old Pick</span>", inside("name"));
        assertEquals("<div><br></div><div><span style=\"color: #aaaaaa;\">Power </span><span style=\"color: #ff5555; font-weight: bold;\">IV</span></div>"
                + "<div><span style=\"text-decoration: underline line-through;\">&nbsp;7 &lt;b&gt;Attack&lt;/b&gt;</span></div>", inside("lines"));

        // 読み直したページ（資源の再読込・開いたまま直したファイル）にも、行を入れ直す
        page.session().post(() -> page.session().loadLocalHtml(PAGE.page(), null, 200, 100));
        step();
        assertEquals("", read(() -> page.session().dom().getElementById("name").getInnerHTML()));
        until(new Content(PAGE, values, lines), at(0, "pickaxe"));
        assertTrue(inside("name").contains("Old Pick"));
    }

    private String inside(String id) { return read(() -> page.session().dom().getElementById(id).getInnerHTML()); }

    private String read(Supplier<String> logic) {
        String[] out = new String[1];
        page.session().post(() -> out[0] = logic.get());
        drain();
        return out[0];
    }

    /** ページを描く準備ができない PC（EF1-19）: 例外を出さず、待たせもせずに、Minecraft のツールチップのままにする。 */
    @Test
    void aPageThatCannotBeDrawnLeavesMinecraftsTooltip() {
        SessionTesting.breakTheGpu();
        try {
            page = new TipPage("tip-page-no-gpu", SIZE);
            for (int i = 0; i < 6; i++) assertEquals(Show.MINECRAFT, frame(percent(40), at(0, "pickaxe")), "フレーム " + i);
        } finally {
            SessionTesting.noHostWindow();
            ClientWebManager.clearSession("tip-page-no-gpu");
        }
    }
}
