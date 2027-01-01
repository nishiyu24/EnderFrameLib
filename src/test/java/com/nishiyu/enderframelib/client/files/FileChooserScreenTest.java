package com.nishiyu.enderframelib.client.files;

import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ファイルを選ぶ画面（EF15-1）。ディスクを読む仕事は、ここで順に進める。 */
class FileChooserScreenTest {
    private static final int W = 640, H = 360;

    @TempDir Path home;
    private final Deque<Runnable> disk = new ArrayDeque<>();
    private final List<ChosenFile> chosen = new ArrayList<>();
    private int back;
    private FileChooserScreen screen;
    private SessionContext page;

    @BeforeEach
    void files() throws IOException {
        Files.createDirectory(home.resolve("plans"));
        Files.writeString(home.resolve("plans").resolve("house.json"), "{\"a\":1}");
        Files.writeString(home.resolve("big.json"), "x".repeat(3000));
        Files.writeString(home.resolve("{{title}} &amp; b.json"), "{}");
    }

    private void open(FileChoice choice) {
        screen = new FileChooserScreen(choice, home, home, disk::add, Runnable::run, () -> back++, file -> {
            assertEquals(1, back, "前の画面へ戻ってから届く");
            chosen.add(file);
        });
        screen.width = W;
        screen.height = H;
        screen.support().fit(W, H);
        screen.support().load(false);
        page = ClientWebManager.getSession(screen.getWebSessionId());
        settle();
    }

    @AfterEach
    void close() { ClientWebManager.clearSession(screen.getWebSessionId()); }

    private void settle() {
        SessionTesting.step(page);
        while (!disk.isEmpty()) disk.poll().run();
        SessionTesting.step(page);
    }

    private List<Element> rows() {
        return SessionTesting.read(page, () -> {
            NodeList found = page.dom().querySelectorAll("[data-for=entries] button");
            List<Element> rows = new ArrayList<>();
            for (int i = 0; i < found.getLength(); i++) rows.add((Element) found.item(i));
            return rows;
        });
    }

    private List<String> names() { return SessionTesting.read(page, () -> rows().stream().map(r -> r.querySelector(".name").getTextContent()).toList()); }

    private void click(Element el) {
        DOMRect r = SessionTesting.read(page, el::getBoundingClientRect);
        page.input().press(r.getX() + 4, r.getY() + 4, 0);
        page.input().release(r.getX() + 4, r.getY() + 4, 0);
        settle();
    }

    private String text(String selector) { return SessionTesting.read(page, () -> page.dom().querySelector(selector).getTextContent()); }

    private void key(int key) {
        screen.keyPressed(key, 0, 0);
        screen.keyReleased(key, 0, 0);
        settle();
    }

    @Test
    @DisplayName("フォルダーへ入り、ファイルを選ぶと、前の画面へ戻ってから名前と中身だけが届く")
    void choosesAFile() {
        open(FileChoice.of("json").withTitle(Component.literal("Import")));
        assertEquals("Import", text("h1"));
        assertEquals("plans/", names().getFirst());
        click(rows().getFirst());
        assertEquals(List.of("house.json"), names());
        assertEquals(home.resolve("plans").toString(), text("#folder"));
        click(rows().getFirst());
        assertEquals(1, back);
        assertEquals(1, chosen.size());
        assertEquals("house.json", chosen.getFirst().name());
        assertEquals("{\"a\":1}", chosen.getFirst().text());
    }

    @Test
    @DisplayName("キーボードだけで選べる。1 つ上へ戻れ、やめると何も届かない")
    void theKeyboardIsEnough() {
        open(FileChoice.of("json"));
        key(GLFW.GLFW_KEY_ENTER);
        assertEquals(List.of("house.json"), names(), "初めの行にフォーカスがある");
        SessionTesting.read(page, () -> {
            page.element("up").focus();
            return null;
        });
        key(GLFW.GLFW_KEY_ENTER);
        assertEquals("plans/", names().getFirst());
        screen.onClose();
        assertEquals(1, back);
        assertEquals(List.of(), chosen);
    }

    @Test
    @DisplayName("大きすぎるファイルは選べず、理由が出る。無くなったフォルダーとファイルでも止まらない")
    void saysWhyItCannotBeChosen() throws IOException {
        open(FileChoice.of("json").withMostBytes(2000));
        click(rows().get(names().indexOf("big.json")));
        assertTrue(text("#problem").contains("enderframelib.file.large") || text("#problem").contains("2 KB"), text("#problem"));
        assertEquals(0, back);
        Files.delete(home.resolve("plans").resolve("house.json"));
        Files.delete(home.resolve("plans"));
        click(rows().getFirst());
        assertFalse(text("#problem").isBlank());
        assertEquals(3, names().size(), "前の一覧のまま");
    }

    @Test
    @DisplayName("一覧が替わった後に届いた前の行のクリックと、閉じた後に読み終えたファイルは、何も選ばない")
    void lateAnswersChooseNothing() {
        open(FileChoice.of("json"));
        Element folder = rows().getFirst(); // 次の一覧の同じ行は、ファイル
        String old = SessionTesting.read(page, () -> folder.getAttribute("onclick"));
        click(folder);
        SessionTesting.read(page, () -> {
            rows().getFirst().setAttribute("onclick", old);
            return null;
        });
        click(rows().getFirst());
        assertEquals(List.of(), chosen);
        Element house = rows().getFirst();
        SessionTesting.read(page, () -> {
            house.setAttribute("onclick", "open:2-0");
            return null;
        });
        DOMRect r = SessionTesting.read(page, house::getBoundingClientRect);
        page.input().press(r.getX() + 4, r.getY() + 4, 0);
        page.input().release(r.getX() + 4, r.getY() + 4, 0);
        assertEquals(1, disk.size());
        screen.onClose();
        disk.poll().run();
        assertEquals(List.of(), chosen);
        assertEquals(1, back);
    }

    @Test
    @DisplayName("ファイルの名前は、HTML としても、ページの値としても読まない")
    void namesAreOnlyText() {
        open(FileChoice.of("json").withTitle(Component.literal("Import")));
        assertTrue(names().contains("{{title}} &amp; b.json"), names().toString());
    }

    @Test
    @DisplayName("頼めるのは、手元のファイルのページだけ。サーバーと、Java の書いた HTML は断り、ページのエラーに出す")
    void onlyOwnPagesMayAsk() {
        open(FileChoice.of());
        SessionContext asking = ClientWebManager.getOrCreateSession("file_chooser_asks");
        try {
            asking.loadLocalHtml("<p>from Java</p>", W, H);
            SessionTesting.step(asking);
            assertFalse(FileChooser.allowed(asking));
            assertEquals(1, asking.problems().list().size());
            asking.loadLocalHtml(SourcedText.own("<p>from a file</p>", "mymod:enderframe_ui/a.html"), null, W, H);
            SessionTesting.step(asking);
            assertEquals(PageOrigin.OWN, asking.origin());
            assertTrue(FileChooser.allowed(asking));
            asking.loadLocalHtml(new SourcedText("<p>from a server</p>", PageOrigin.SERVER, "mymod:enderframe_ui/a.html"), null, W, H);
            SessionTesting.step(asking);
            assertFalse(FileChooser.allowed(asking));
        } finally {
            ClientWebManager.clearSession("file_chooser_asks");
        }
    }
}
