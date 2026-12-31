package com.nishiyu.enderframelib.devtools.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** わざと壊したページの間違いが、ファイルと行つきで全て分かり、チャットに知らせが出る（EF13-2）。 */
class ProblemWatchTest {
    private static final String ID = "devtools_problems", FILE = "mymod:ui/shop.html";
    private static final String BROKEN = """
            <link rel=stylesheet href="shop.css">
            <link rel=stylesheet href="gone.css">
            <style>
            p { colr: red }
            </style>
            <p id=p style="width: 3xp">a</p>
            <img src="mymod:gone.png">
            """;

    private final Map<String, String> files = new HashMap<>();
    private final List<Component> told = new ArrayList<>();
    private final ProblemWatch watch = new ProblemWatch(told::add, Runnable::run);

    @BeforeEach
    void start() { McResourceText.client(name -> SourcedText.own(files.get(name), name)); }

    @AfterEach
    void stop() {
        ClientWebManager.clearSession(ID);
        McResourceText.client(null);
    }

    private SessionContext open(String html) {
        files.put(FILE, html);
        ClientWebManager.initOrBindSession(ID, null, ResourceLocation.parse(FILE), 200, 100, true);
        SessionContext session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        return session;
    }

    private void look(SessionContext session) {
        watch.look();
        SessionTesting.step(session);
        watch.look();
        SessionTesting.step(session);
        watch.look();
    }

    private List<String> found() {
        return watch.problems(OpenPage.find(ID).orElseThrow()).stream().map(p -> p.kind() + " " + p.file() + ":" + p.line() + " " + p.subject()).sorted().toList();
    }

    @Test
    @DisplayName("無いファイル・無い画像・捨てられた CSS・受け手の失敗が、書いてある所と一緒に全て出る")
    void everyMistakeOfABrokenPageIsFound() {
        files.put("mymod:ui/shop.css", "a { top: 0 }\nb:hovr { top: 0 }");
        SessionContext session = open(BROKEN);
        session.files().images(ID).missing("mymod:gone.png");
        session.post(() -> {
            session.element("p").addEventListener("click", e -> { throw new IllegalStateException("sold out"); });
            session.element("p").dispatchEvent(session.dom().getDefaultView().newEvent("click"));
        });
        look(session);
        List<String> found = found();
        assertEquals(List.of("CSS mymod:ui/shop.css:2 b:hovr", "CSS mymod:ui/shop.html:4 colr: red", "CSS mymod:ui/shop.html:6 width: 3xp",
                "FILE mymod:ui/shop.html:2 gone.css", "IMAGE mymod:ui/shop.html:7 mymod:gone.png"), found.stream().filter(p -> !p.startsWith("CODE")).toList());
        assertTrue(found.stream().anyMatch(p -> p.startsWith("CODE ")), found.toString());
        assertEquals(1, told.size(), "同じ間違いは、1 度だけ知らせる");
        List<Component> lines = new ArrayList<>();
        watch.list(lines::add);
        SessionTesting.step(session);
        assertEquals(7, lines.size(), lines.toString());
    }

    @Test
    @DisplayName("直して読み直すと、間違いは消える。正しいページでは何も言わない")
    void aMistakeGoesAwayWhenItIsFixed() {
        look(open("<p style='colr:red'>a</p>"));
        assertEquals(1, told.size());
        look(open("<p style='color:red'>a</p>"));
        assertEquals(List.of(), found());
        assertEquals(1, told.size());
    }

    @Test
    @DisplayName("ページのファイルかテンプレートが無いことも分かる")
    void aPageThatDoesNotExistIsAMistake() {
        ClientWebManager.initOrBindSession(ID, null, ResourceLocation.parse("mymod:ui/nowhere.html"), 200, 100, true);
        SessionContext session = ClientWebManager.getSession(ID);
        look(session);
        assertEquals(List.of("PAGE null:0 mymod:ui/nowhere.html"), found());
        assertEquals(1, told.size());
        look(open("<p>a</p>"));
        assertEquals(List.of(), found());
        session.missingTemplate("mymod:gone");
        assertEquals(List.of("PAGE null:0 mymod:gone"), found());
    }

    @Test
    @DisplayName("次々に違う失敗をするページが、チャットを埋めない")
    void aPageThatKeepsFailingDoesNotFillTheChat() {
        SessionContext session = open("<p>a</p>");
        look(session);
        for (int i = 0; i < 50; i++) {
            session.problems().add(ProblemKind.SCRIPT, "", "error " + i);
            watch.look();
        }
        assertEquals(ProblemWatch.MOST_TOLD, told.size());
    }

    @Test
    @DisplayName("全ての種類の間違いに、両方の言語の文がある")
    void everyKindHasATextInBothLanguages() throws IOException {
        List<PageProblem> all = new ArrayList<>();
        for (ProblemKind kind : ProblemKind.values()) {
            for (String detail : kind == ProblemKind.CSS ? List.of("DECLARATION", "SELECTOR", "NESTED", "AT_RULE", "BROKEN") : List.of("", "why")) {
                for (String subject : List.of("", "it")) all.add(new PageProblem(kind, subject, detail, "a.html", 3, 2));
            }
        }
        List<String> keys = new ArrayList<>();
        for (PageProblem p : all) for (Component part : ProblemLines.line(p).getSiblings()) if (part.getContents() instanceof TranslatableContents text) keys.add(text.getKey());
        assertEquals(all.size(), keys.size());
        for (String lang : List.of("en_us", "ja_jp")) {
            String texts = Files.readString(Path.of("src/devtools/resources/assets/enderframelib_devtools/lang/" + lang + ".json"));
            assertEquals(List.of(), keys.stream().distinct().filter(key -> !texts.contains("\"" + key + "\"")).toList(), lang);
        }
    }

    @Test
    @DisplayName("Minecraft より先に作っても、/ef dev problems の一覧は出る（26.x は、MOD の起動の間 Minecraft が無い）")
    void listsWhenMadeBeforeMinecraft() {
        List<Component> lines = new ArrayList<>();
        ProblemWatch.inChat().list(lines::add);
        assertEquals(1, lines.size(), "ページが無ければ、無いと言う 1 行");
    }
}
