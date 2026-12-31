package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.PageNotices.Notice;
import com.nishiyu.enderframelib.client.media.Refusal;
import com.nishiyu.enderframelib.client.media.RefusalReason;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ページの画像・動画・テンプレートが出ない理由の知らせ（EF5-3）。ページはサーバーが決めるので、何度も出させない。 */
class PageNoticesTest {
    private static final double GAP = PageNotices.GAP_MS;
    private final PageNotices notices = new PageNotices();

    private static Refusal site(String name) { return new Refusal(RefusalReason.SITE, name); }

    @Test
    @DisplayName("1 つの画面につき 1 度。同じ理由のサイトは、数にまとめる")
    void aPageIsNoticedOnce() {
        assertNull(notices.look("a", List.of(), null, 0));
        var three = List.of(site("one.test"), new Refusal(RefusalReason.YOUTUBE, "youtube.com"), site("two.test"));
        assertEquals(new Notice("site", "one.test", 1), notices.look("a", three, null, 0));
        assertNull(notices.look("a", List.of(site("late.test")), null, 9 * GAP), "同じ画面の、後から足した画像");
        assertEquals(new Notice("youtube", "youtube.com", 0), notices.look("b", three, null, 9 * GAP), "別の画面なら、まだ知らせていない理由だけ");
    }

    @Test
    @DisplayName("名前を替えた画面とサイトをいくら出しても、1 つのワールドで 3 度まで。間も空ける")
    void aServerCannotFloodThePlayer() {
        int shown = 0;
        double last = -GAP;
        for (int i = 0; i < 10_000; i++) {
            double now = i * 50;
            if (notices.look("page" + i, List.of(site("s" + i + ".test")), null, now) == null) continue;
            assertTrue(now - last >= GAP, "前の知らせが残っている");
            last = now;
            shown++;
        }
        assertEquals(PageNotices.PER_WORLD, shown);
        assertTrue(notices.allowable().size() <= 32, "設定の画面に並べる数");
        notices.leaveWorld();
        assertNotNull(notices.look("page0", List.of(site("next.test")), null, 1e9), "次のワールド");
    }

    @Test
    @DisplayName("知らせた理由は、入り直しても、もう知らせない（切ったままにすると決めた人に毎回出さない）")
    void theSameReasonIsToldOnlyOnce() {
        assertNotNull(notices.look("a", List.of(site("one.test")), null, 0));
        notices.leaveWorld();
        assertNull(notices.look("a", List.of(site("one.test")), null, 9 * GAP));
        notices.allowanceChanged();
        assertEquals(List.of(), notices.allowable());
        assertNull(notices.look("a", List.of(site("one.test")), null, 18 * GAP));
        assertEquals(List.of(site("one.test")), notices.allowable(), "まだ止めているので、設定の画面には並ぶ");
    }

    @Test
    @DisplayName("間が空くまで待たされた画面も、後で知らせる")
    void aPageThatHadToWaitIsNoticedLater() {
        assertNotNull(notices.look("a", List.of(site("one.test")), null, 0));
        assertNull(notices.look("b", List.of(site("two.test")), null, GAP - 1));
        assertEquals(new Notice("site", "two.test", 0), notices.look("b", List.of(site("two.test")), null, GAP));
    }

    @Test
    @DisplayName("テンプレートの名前は、サーバーが決めた文字のまま出さない")
    void namesFromTheServerAreMadePlain() {
        assertEquals(new Notice("template", "mymod:machine/panel", 0), notices.look("a", List.of(), "mymod:machine/panel", 0));
        Notice odd = notices.look("b", List.of(), "§kx\n<b>" + "y".repeat(500), GAP);
        assertTrue(odd.what().matches("…y{60}"), odd.what());
        assertEquals("?kx??b?", notices.look("c", List.of(), "§kx\n<b>", 2 * GAP).what());
    }

    @Test
    @DisplayName("どの理由にも、2 つの言語の文がある")
    void everyReasonHasItsText() throws Exception {
        for (String language : List.of("en_us", "ja_jp")) {
            String texts;
            try (var in = PageNotices.class.getResourceAsStream("/assets/enderframelib/lang/" + language + ".json")) { texts = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
            for (RefusalReason why : RefusalReason.values()) {
                String key = "\"enderframelib.notice." + why.name().toLowerCase(java.util.Locale.ROOT);
                assertTrue(texts.contains(key + "\":") && texts.contains(key + ".text\":"), language + " " + why);
            }
        }
    }

    @Test
    @DisplayName("yt-dlp の失敗は知らせるが、許して直るものではないので設定の画面には並べない")
    void aYtDlpFailureIsNotListed() {
        assertEquals(new Notice("youtube_failed", "youtube.com", 0), notices.look("a", List.of(new Refusal(RefusalReason.YOUTUBE_FAILED, "youtube.com")), null, 0));
        assertEquals(new Notice("youtube_old", "youtube.com", 0), notices.look("b", List.of(new Refusal(RefusalReason.YOUTUBE_OLD, "youtube.com")), null, GAP));
        assertEquals(List.of(), notices.allowable());
    }
}
