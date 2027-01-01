package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.nishiyu.enderframelib.resource.ItemChoices;
import com.nishiyu.enderframelib.client.renderer.McPictures.Page;
import com.nishiyu.enderframelib.client.renderer.McPictures.Picture;
import io.github.bulixengine.extension.SurfaceImage;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minecraft が描く画像 {@link McPictures}: まとめて描く・分け合う・描き直す（EF2-12・EF3-7）。 */
class McPicturesTest {

    /** 描いた枚数と、1 枚ごとの絵の数を控える。中身のレンダラーは呼ばない（呼ぶと Minecraft が要る）。 */
    private static final class Painter implements McPictures.Painter {
        final List<Integer> sheets = new ArrayList<>();
        Object resources = new Object();
        String skin = "steve";
        boolean render;
        double now;
        /** 描くと投げるアイテムがあれば、その 1 辺の画素（頭とアイテムで違う）。 */
        int broken;

        @Override public boolean onRenderThread() { return render; }

        @Override
        public List<int[]> sheet(List<Picture> pictures) {
            sheets.add(pictures.size());
            if (pictures.stream().anyMatch(p -> p.side() == broken)) throw new IllegalStateException("broken picture");
            return pictures.stream().map(p -> new int[p.side() * p.side()]).toList();
        }

        @Override public double now() { return now; }

        @Override public Object resources() { return resources; }

        @Override public ResourceLocation skin(String player) { return ResourceLocation.withDefaultNamespace("skins/" + skin); }
    }

    private final Painter painter = new Painter();
    private final McPictures pictures = new McPictures(painter, 1 << 20);

    private static List<String> items(int from, int count) {
        return IntStream.range(from, from + count).mapToObj(i -> "item:test:i" + i).toList();
    }

    /** 論理の側が先に全て聞く。 */
    private void ask(Page page, List<String> names) {
        painter.render = false;
        for (String name : names) assertNotNull(page.drawn(name), "描くまでは仮の画素");
    }

    private List<SurfaceImage> draw(Page page, List<String> names) {
        painter.render = true;
        return names.stream().map(page::drawn).toList();
    }

    @Test
    @DisplayName("54 個を初めて出すページは、1 枚にまとめて 1 度だけ読み戻す")
    void theFirstFrameReadsBackOnce() {
        Page page = pictures.open();
        ask(page, items(0, 54));
        List<SurfaceImage> drawn = draw(page, items(0, 54));
        assertEquals(List.of(54), painter.sheets);
        assertEquals(54, drawn.stream().map(SurfaceImage::argb).distinct().count(), "絵ごとに自分の画素");
        SurfaceImage one = drawn.getFirst();
        assertEquals(List.of(64, 64, 16f, 16f), List.of(one.width(), one.height(), one.cssWidth(), one.cssHeight()));
        draw(page, items(0, 54));
        assertEquals(1, painter.sheets.size(), "次のフレームは描かない");
        painter.render = false;
        assertSame(one.argb(), page.drawn("item:test:i0").argb(), "論理の側も、描いた画素を読む");
    }

    @Test
    @DisplayName("同じアイテムを出す別のページと、開き直したページは、描かずに分け合う")
    void anotherPageUsesTheSamePictures() {
        Page first = pictures.open(), second = pictures.open();
        ask(first, items(0, 20));
        SurfaceImage one = draw(first, items(0, 20)).getFirst();
        ask(second, items(0, 20));
        assertSame(one.argb(), draw(second, items(0, 20)).getFirst().argb());
        assertEquals(1, painter.sheets.size());
    }

    @Test
    @DisplayName("アイテムの多いページは、見えている所から先に、限った数ずつ描く")
    void aLongListIsDrawnFromWhereItIsSeen() {
        Page page = pictures.open();
        List<String> all = items(0, McPictures.SHEET * 3);
        ask(page, all);
        draw(page, items(200, 60)); // 途中までスクロールした所
        assertEquals(List.of(McPictures.SHEET), painter.sheets);
        painter.render = false;
        assertEquals(64, page.drawn("item:test:i" + (200 + McPictures.SHEET - 1)).width(), "続きも一緒に描いた");
        assertEquals(1, page.drawn("item:test:i0").width(), "見えていない前の所は、まだ");
    }

    @Test
    @DisplayName("同じ資源の間は覚えた絵を返し、読み直した後は 1 度だけ、まとめて描き直す")
    void itemsAreRepaintedAfterAReload() {
        Page page = pictures.open();
        ask(page, items(0, 9));
        SurfaceImage before = draw(page, items(0, 9)).getFirst();
        pictures.clear(); // 資源パックを読み直した。ページは画像を聞き直す
        ask(page, items(0, 9));
        painter.resources = new Object();
        SurfaceImage after = draw(page, items(0, 9)).getFirst();
        assertNotSame(before.argb(), after.argb());
        assertEquals(List.of(9, 9), painter.sheets);
        painter.resources = new Object(); // 聞き直す前に替わっていても、古い絵は出さない
        assertNotSame(after.argb(), draw(page, items(0, 1)).getFirst().argb());
    }

    @Test
    @DisplayName("候補の順に替わる絵は、初めに全ての候補を 1 枚に描き、替わるときは読み戻さない。どの絵も同じ瞬間に替わる（EF14-1）")
    void choicesTakeTurnsTogether() {
        Page page = pictures.open(), other = pictures.open();
        List<String> planks = items(0, 12), coals = items(20, 2);
        String many = "item:" + String.join("|", planks.stream().map(name -> name.substring(5)).toList()), two = "item:test:i20|test:i21";
        for (String name : List.of(many, two)) assertEquals(16f, page.item(name).cssWidth(), "描くまでは仮の画素");
        painter.render = true;
        int[] first = page.item(many).argb(), coal = page.item(two).argb();
        assertEquals(List.of(14), painter.sheets, "全ての候補を 1 度で");
        painter.now = ItemChoices.TURN_MS - 1;
        assertSame(first, page.item(many).argb());
        assertSame(coal, page.item(two).argb());
        for (int turn = 1; turn <= 24; turn++) {
            painter.now = turn * ItemChoices.TURN_MS;
            assertSame(page.drawn(planks.get(turn % 12)).argb(), page.item(many).argb(), "番 " + turn);
            assertSame(page.drawn(coals.get(turn % 2)).argb(), other.item(two).argb(), "別のページも同じ番");
        }
        assertEquals(1, painter.sheets.size(), "替わるときは、もう描いてある");
    }

    @Test
    @DisplayName("候補のとても多い絵は、少しずつ先に描く。候補が無ければ、絵は無い")
    void aHugeTagIsDrawnInParts() {
        Page page = pictures.open();
        String huge = "item:" + String.join("|", items(0, 100).stream().map(name -> name.substring(5)).toList());
        painter.render = true;
        for (int turn = 0; turn < 100; turn++) {
            painter.now = turn * ItemChoices.TURN_MS;
            assertNotNull(page.item(huge));
        }
        assertEquals(List.of(32, 32, 32, 4), painter.sheets);
        assertNull(page.item("item:|"));
    }

    @Test
    @DisplayName("頭は、皮膚が届いたら描き直す")
    void aHeadFollowsTheSkin() {
        Page page = pictures.open();
        ask(page, List.of("player:Alex"));
        SurfaceImage before = draw(page, List.of("player:Alex")).getFirst();
        assertEquals(List.of(32, 8f), List.of(before.width(), before.cssWidth()));
        painter.skin = "alex";
        SurfaceImage after = draw(page, List.of("player:Alex")).getFirst();
        assertNotSame(before.argb(), after.argb());
        painter.render = false;
        assertSame(after.argb(), page.drawn("player:Alex").argb());
    }

    @Test
    @DisplayName("描けない絵が混じっても、ほかの絵は出る")
    void oneBrokenPictureDoesNotTakeTheOthers() {
        Page page = pictures.open();
        ask(page, List.of("item:test:a", "player:Alex", "item:test:b"));
        painter.broken = 32;
        List<SurfaceImage> drawn = draw(page, List.of("item:test:a", "item:test:b"));
        assertEquals(List.of(64, 64), drawn.stream().map(SurfaceImage::width).toList());
        int tried = painter.sheets.size();
        assertNull(page.drawn("player:Alex"));
        assertNull(page.drawn("player:Alex"));
        assertEquals(tried, painter.sheets.size(), "描けなかった絵を、描くたびに試さない");
    }
}
