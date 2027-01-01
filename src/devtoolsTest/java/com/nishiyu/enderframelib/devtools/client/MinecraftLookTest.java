package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.Picture;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.McResources;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.DOMRect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * vanilla と stone の部品は、Minecraft の画面と同じ画素の並び（EF15-2）。下の色は 1.21.1 の画面を画素で測った値で、絵は持たない。本物の面にはざらつきが
 * あるので、面の色は一番多い色とだけ比べる。
 */
class MinecraftLookTest {
    private static final String PAGE = """
            <html><head><link rel="stylesheet" href="enderframelib:%s.css"><style>body { position: relative; } body > * { position: absolute; margin: 0; box-sizing: border-box; }</style></head><body>
            <div id="panel" class="mc-panel" style="left: 0; top: 0; width: calc(100 * var(--pixel)); height: calc(60 * var(--pixel))"></div>
            <div id="window" class="mc-window" style="left: 0; top: calc(64 * var(--pixel)); width: calc(100 * var(--pixel)); height: calc(40 * var(--pixel))"></div>
            <button id="button" class="mc-btn" style="left: calc(110 * var(--pixel)); top: 0">MMMM</button>
            <input id="input" class="mc-input" style="left: calc(110 * var(--pixel)); top: calc(24 * var(--pixel))">
            <div id="slot" class="mc-slot" style="left: calc(110 * var(--pixel)); top: calc(48 * var(--pixel))"></div>
            <input id="check" type="checkbox" checked style="left: calc(134 * var(--pixel)); top: calc(48 * var(--pixel))">
            </body></html>""";

    private SessionContext session;
    private Picture picture;
    private int pixel;

    private void show(String theme, int width, int height) {
        McResourceText.client(name -> McResources.theme(name) != null ? SourcedText.own(McResources.theme(name), name) : null);
        session = ClientWebManager.getOrCreateSession("minecraft-look");
        session.loadLocalHtml(PAGE.formatted(theme), width, height);
        for (int i = 1; i < 4; i++) SessionTesting.step(session, i * 400);
        pixel = width > 400 ? 2 : 1;
        picture = new PageHands(session, new PageClock.Live(session), true).picture(1);
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession("minecraft-look");
        McResourceText.client(null);
    }

    private double[] box(String id) {
        DOMRect r = SessionTesting.read(session, () -> session.element(id).getBoundingClientRect());
        return new double[] {r.getX() / pixel, r.getY() / pixel, r.getWidth() / pixel, r.getHeight() / pixel};
    }

    /** {@code id} の中の、GUI の画素 ({@code x}, {@code y}) からの色。負の数は、右と下の端から数える。 */
    private String color(String id, int x, int y) {
        double[] box = box(id);
        int px = (int) ((box[0] + (x < 0 ? box[2] + x : x)) * pixel), py = (int) ((box[1] + (y < 0 ? box[3] + y : y)) * pixel);
        return "%06x".formatted(picture.pixels()[py * picture.width() + px] & 0xffffff);
    }

    private String row(String id, int y, int... xs) { return Arrays.stream(xs).mapToObj(x -> color(id, x, y)).collect(Collectors.joining(" ")); }

    @Test
    @DisplayName("窓いっぱいのページでは GUI の 1 画素が 2px、幅 400px までのページ（コンテナ画面）では 1px。どちらでも Minecraft と同じ寸法になる")
    void sizesAreThoseOfMinecraft() {
        for (String theme : List.of("vanilla", "stone")) for (int width : new int[] {1280, 176}) {
            show(theme, width, width * 9 / 16);
            assertEquals(20, box("button")[3], theme + width + " ボタンの高さ");
            assertEquals(20, box("input")[3], theme + width + " 入力欄の高さ");
            assertEquals(List.of(18.0, 18.0), List.of(box("slot")[2], box("slot")[3]), theme + width + " スロット");
            assertEquals(List.of(17.0, 17.0), List.of(box("check")[2], box("check")[3]), theme + width + " チェック");
            assertEquals(9 * pixel + "px", SessionTesting.read(session, () -> session.dom().getDefaultView().getComputedStyle(session.element("button")).getPropertyValue("font-size")), "書体の 1em は 9 画素");
            close();
        }
    }

    @Test
    @DisplayName("ボタン・入力欄・スロットの縁の色の並びは、Minecraft と同じ")
    void widgetsHaveTheSameEdges() {
        show("vanilla", 1280, 720);
        assertEquals("000000 000000 000000 000000", row("button", 0, 0, 1, -2, -1));
        assertEquals("000000 aaaaaa aaaaaa 6f6f6f 000000", row("button", 1, 0, 1, -3, -2, -1));
        assertEquals("000000 aaaaaa 6f6f6f 6f6f6f 565656 000000", row("button", 2, 0, 1, 2, -3, -2, -1));
        assertEquals("000000 6f6f6f 565656 565656 565656 000000", row("button", -3, 0, 1, 2, -3, -2, -1));
        assertEquals("000000 6f6f6f 565656 565656 565656 000000", row("button", -2, 0, 1, 2, -3, -2, -1));
        assertEquals("a0a0a0 000000 000000 a0a0a0", row("input", 1, 0, 1, -2, -1));
        assertEquals("373737 373737 373737", row("slot", 0, 0, 1, -3));
        assertEquals("373737 8b8b8b 8b8b8b ffffff", row("slot", 8, 0, 1, -2, -1));
        assertEquals("ffffff ffffff ffffff", row("slot", -1, 2, -3, -1));
        assertEquals("000000 2c2c2c ffffff cacaca 2c2c2c ffffff ffffff 868686 000000", row("check", 8, 0, 1, 3, 4, 8, 9, 10, 11, 16), "印は、20 画素の絵を 17 画素に縮めた形");
    }

    @Test
    @DisplayName("持ち物の画面の枠: 角を 2 段欠いた黒い線、左と上の白、右と下の灰色、左上と右下の継ぎ足し")
    void containerHasTheSameFrame() {
        show("vanilla", 1280, 720);
        String behind = color("panel", 0, 0);
        assertEquals(behind, color("panel", 1, 0), "角は欠けている");
        assertEquals("000000 000000", row("panel", 0, 2, -3));
        assertEquals(behind + " 000000 ffffff ffffff c6c6c6 000000", row("panel", 1, 0, 1, 2, -4, -3, -2));
        assertEquals("000000 ffffff ffffff ffffff c6c6c6 555555 555555 000000", row("panel", 3, 0, 1, 2, 3, 4, -3, -2, -1));
        assertEquals("000000 ffffff ffffff c6c6c6 c6c6c6 555555 555555 000000", row("panel", 20, 0, 1, 2, 3, 4, -3, -2, -1));
        assertEquals("000000 ffffff ffffff c6c6c6 555555 555555 555555 000000", row("panel", -4, 0, 1, 2, 3, -4, -3, -2, -1));
        assertEquals("000000 c6c6c6 555555 555555 000000", row("panel", -2, 1, 2, 3, -3, -2));
        assertEquals("000000 000000", row("panel", -1, 2, -3));
    }

    @Test
    @DisplayName("1.21 の確かめの窓の枠: 左と上の明るい線、3 画素の灰色、黒い縁の中身")
    void popupHasTheSameFrame() {
        show("stone", 1280, 720);
        assertEquals(List.of("000000", "c6c6c6", "555555", "555555", "555555", "000000", "303030"), IntStream.range(0, 7).mapToObj(x -> color("window", x, 20)).toList());
        assertEquals(List.of("000000", "222222", "555555", "555555", "555555", "000000", "303030"), IntStream.range(1, 8).mapToObj(x -> color("window", -x, 20)).toList());
        assertEquals(List.of("000000", "c6c6c6", "555555", "555555", "555555", "000000", "303030"), IntStream.range(0, 7).mapToObj(y -> color("window", 50, y)).toList());
    }
}
