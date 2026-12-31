package com.nishiyu.enderframelib.client.media;

import static com.nishiyu.enderframelib.client.media.PageImages.Answer.RECOUNT;
import static com.nishiyu.enderframelib.client.media.PageImages.Answer.REFUSE;
import static com.nishiyu.enderframelib.client.media.PageImages.Answer.USE;
import static com.nishiyu.enderframelib.client.media.PageImages.Answer.WAIT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 1 つのページが使う外部の画像の合計の上限（EF4-5）の数え方。 */
class PageImagesTest {
    private final PageImages images = new PageImages(100);

    @Test
    @DisplayName("同じ画像は何度引いても 1 度だけ数え、上限を超える画像だけを断る")
    void onlyWhatDoesNotFitIsRefused() {
        for (int i = 0; i < 5; i++) assertEquals(USE, images.ask("a", 60));
        assertEquals(REFUSE, images.ask("b", 41));
        assertTrue(images.refused("b") && images.full());
        assertEquals(USE, images.ask("c", 40));
        assertEquals(100, images.total());
        assertEquals(REFUSE, images.ask("b", 41), "ページが変わらなければ、答えも変わらない");
    }

    @Test
    @DisplayName("ページの画像が入れ替わっていれば、断る前に、今使っているものだけを 1 度数え直す")
    void aSwappedPageIsCountedAgainOnce() {
        images.ask("a", 60);
        images.ask("b", 40);
        images.swapped();
        assertEquals(RECOUNT, images.ask("c", 60));
        assertEquals(WAIT, images.ask("c", 60), "数え直しは 1 度だけ頼む");
        assertTrue(images.waits("c") && !images.refused("c"), "まだ決めていない");
        assertEquals(USE, images.ask("b", 40), "使っている画像は、数え直す間も使える");
        images.recounted();
        assertEquals(USE, images.ask("c", 60), "a はもう引かれない");
        assertEquals(100, images.total());
        assertFalse(images.waits("c"));
        assertEquals(REFUSE, images.ask("d", 1), "入れ替わっていないので、数え直さない");
    }

    @Test
    @DisplayName("全て使っているページでは、数え直しても、前からある画像を残して新しい画像を断る")
    void imagesInUseKeepTheirPlace() {
        images.ask("a", 60);
        images.ask("b", 40);
        images.swapped();
        assertEquals(RECOUNT, images.ask("c", 30));
        for (String s : new String[]{"c", "b", "a"}) images.ask(s, s.equals("a") ? 60 : s.equals("b") ? 40 : 30);
        images.recounted();
        assertEquals(REFUSE, images.ask("c", 30));
        assertEquals(30L, images.kept("c"), "大きさは覚えている（取り直さない）");
        assertEquals(USE, images.ask("a", 60));
    }

    @Test
    @DisplayName("ページから消えた画像の覚えは、数え直すと消える。文書が替われば全て忘れる")
    void namesDoNotPileUp() {
        images.ask("a", 100);
        for (int i = 0; i < 50; i++) images.ask("gone" + i, 10);
        images.swapped();
        images.ask("new", 10);
        images.recounted();
        assertEquals(null, images.kept("gone7"));
        assertEquals(10L, images.kept("new"));
        images.clear();
        assertEquals(0, images.total());
        assertEquals(USE, images.ask("new", 10));
    }
}
