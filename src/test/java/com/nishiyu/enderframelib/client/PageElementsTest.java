package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 1 つのページの要素の数の上限（EF4-5）。 */
class PageElementsTest {
    private static final String ID = "page_elements:page";
    private static final int LIMIT = 200;
    private int swaps;
    private final PageElements elements = new PageElements(ID, LIMIT, () -> swaps++);
    private SessionContext session;

    @BeforeEach
    void open() { load("<div id=log></div>"); }

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private void load(String html) {
        ClientWebManager.clearSession(ID);
        ClientWebManager.initOrBindSession(ID, html, null, 200, 100, false);
        session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        inPage(elements::attach);
    }

    /** ページの仕事 1 つ。済むと、変化が見張りに届く。 */
    private void inPage(Consumer<Document> task) { session.post(() -> task.accept(session.dom())); }

    private int real() { return SessionTesting.read(session, () -> session.dom().querySelectorAll("*").getLength()); }

    private int rows() { return SessionTesting.read(session, () -> session.dom().querySelectorAll("#log > p").getLength()); }

    private void append(int from, int count) {
        inPage(d -> {
            for (int i = from; i < from + count; i++) {
                Element row = d.createElement("p");
                row.setAttribute("id", "row" + i);
                d.getElementById("log").append(row);
                row.append(d.createElement("b")); // 足した後に中身を足すと、2 度数えうる
            }
        });
    }

    private boolean has(int row) { return SessionTesting.read(session, () -> session.dom().getElementById("row" + row) != null); }

    @Test
    @DisplayName("足し続けても上限で止まり、前からある要素は残る")
    void aPageThatKeepsAddingStopsAtTheLimit() {
        for (int i = 0; i < 500; i++) append(i, 1);
        assertTrue(elements.full());
        assertTrue(real() <= LIMIT && real() >= LIMIT - 5, "" + real());
        assertTrue(has(0) && has(50) && !has(499));
    }

    @Test
    @DisplayName("上限に届かないページでは、何も外さない")
    void aPageUnderTheLimitIsLeftAlone() {
        for (int i = 0; i < 90; i++) append(i, 1);
        assertEquals(90, rows());
        for (int i = 90; i < 2000; i++) { // 古い行を自分で消しながら足す
            int at = i;
            append(at, 1);
            inPage(d -> d.getElementById("row" + (at - 90)).remove());
            assertEquals(90, rows(), "row " + at);
        }
        assertFalse(elements.full());
    }

    @Test
    @DisplayName("上限に届いた後も、古いものを消せばまた足せる")
    void removingOldElementsMakesRoom() {
        for (int i = 0; i < 200; i++) append(i, 1);
        assertFalse(has(199));
        inPage(d -> d.getElementById("log").replaceChildren());
        append(1000, 40);
        assertEquals(40, rows());
    }

    @Test
    @DisplayName("1 度に大きな部分木を入れても、入る分は残して後ろを外す")
    void theEndOfABigInsertIsCut() {
        inPage(d -> {
            Element box = d.createElement("section");
            box.setInnerHTML("<p id=first><b></b></p>" + "<p><b></b></p>".repeat(300) + "<p id=last></p>");
            d.getElementById("log").append(box);
        });
        assertEquals(LIMIT, real());
        assertTrue(SessionTesting.read(session, () -> session.dom().getElementById("first") != null && session.dom().getElementById("last") == null));
    }

    @Test
    @DisplayName("読み込んだときから上限より大きいページは、そのまま出し、それ以上は増やさない")
    void aPageThatStartsBiggerKeepsWhatItHas() {
        load("<div id=log>" + "<p></p>".repeat(400) + "</div>");
        int start = real();
        append(0, 50);
        assertEquals(start, real());
        assertEquals(400, rows());
    }

    @Test
    @DisplayName("要素が外れたときと画像が替わったときだけ、画像の入れ替わりを知らせる")
    void swapsAreReported() {
        inPage(d -> d.getElementById("log").setInnerHTML("<img src='mymod:a.png'>"));
        int before = swaps;
        append(0, 3);
        inPage(d -> d.getElementById("log").setAttribute("title", "x"));
        assertEquals(before, swaps);
        inPage(d -> d.querySelector("img").setAttribute("src", "mymod:b.png"));
        assertEquals(before + 1, swaps);
        inPage(d -> d.querySelector("img").remove());
        assertEquals(before + 2, swaps);
    }

    @Test
    @DisplayName("セッションのページは 10 万個で止まる。サーバーのページは、届いた分をそのまま認める")
    void aSessionHasTheRealLimit() {
        String mine = "page_elements:mine", server = "page_elements:server";
        // 1,000 個ずつの組。1 つの親に 10 万個を並べると、エンジンが子を 1 つ移すたびに番号を振り直し、数十秒掛かる
        String many = ("<p>" + "<br>".repeat(999) + "</p>").repeat(PageElements.LIMIT / 1000 + 1);
        ClientWebManager.initOrBindSession(mine, "<div id=log></div>", null, 200, 100, false);
        FromServer.page(server, many, 200, 100);
        try {
            SessionContext local = ClientWebManager.getSession(mine);
            SessionTesting.step(local);
            local.post(() -> local.dom().getElementById("log").setInnerHTML(many));
            assertEquals(PageElements.LIMIT, (int) SessionTesting.read(local, () -> local.dom().querySelectorAll("*").getLength()));
            assertTrue(local.elements().full());
            SessionContext s = ClientWebManager.getSession(server);
            assertEquals(PageElements.LIMIT + 1000, (int) SessionTesting.read(s, () -> s.dom().querySelectorAll("p, br").getLength()));
            assertFalse(s.elements().full());
        } finally {
            ClientWebManager.clearSession(mine);
            ClientWebManager.clearSession(server);
        }
    }
}
