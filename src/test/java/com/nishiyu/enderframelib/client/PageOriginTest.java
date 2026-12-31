package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.client.script.RhinoPages;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import io.github.bulixengine.web.Element;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページがどこから来たか（EF10-4）: ページを開く全ての入口と、後から中身を替える全ての入口で、サーバーのページを手元のページと取り違えない。 */
class PageOriginTest {
    private static final String ID = "page_origin", FILE = "mymod:ui/map.html", CSS = "mymod:map.css", TEMPLATE = "mymod:panel",
            TEMPLATE_FILE = "mymod:enderframe_ui/panel.html";
    /** 受け手を付けるスクリプト。手元のページである間だけ、押すと印が付く（EF12-3）。 */
    private static final String PAGE = "<p id=p>own</p><script>document.getElementById('p').addEventListener('click', e => { e.target.title = 'ran'; })</script>";

    /** 読める資源パックのファイル。 */
    private final Map<String, SourcedText> files = new HashMap<>();

    @BeforeEach
    void start(@TempDir Path folder) {
        PageScripting.use(new PageScripting(new RhinoPages(), new PageStorage(folder)));
        ServerLink.use(packet -> { });
        ClientTemplateManager.clearCache();
        ClientTemplateManager.clearSources();
        ClientTemplateManager.addSource(files::get);
        McResourceText.client(files::get);
        files.put(FILE, SourcedText.own(PAGE));
        files.put(TEMPLATE_FILE, SourcedText.own(PAGE));
    }

    @AfterEach
    void stop() {
        ServerLink.use(null);
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
        ClientTemplateManager.clearSources();
        McResourceText.client(null);
        PageScripting.use(null);
    }

    private static SourcedText fromServer(String text) { return new SourcedText(text, PageOrigin.SERVER, null); }

    private static PageOrigin origin() {
        SessionContext session = ClientWebManager.getSession(ID);
        assertNotNull(session);
        SessionTesting.step(session);
        SessionTesting.step(session); // 読み込んだ文書が入り、その CSS も読んだ後
        PageOrigin origin = session.origin();
        Element p = session.element("p");
        if (p != null) {
            p.removeAttribute("title");
            p.dispatchEvent(SessionTesting.clickEvent(session.dom()));
            assertEquals(origin == PageOrigin.OWN, "ran".equals(p.getAttribute("title")), "スクリプトが動くのは、手元のページだけ");
        }
        return origin;
    }

    private static void openFile(boolean again) { ClientWebManager.initOrBindSession(ID, null, ResourceLocation.parse(FILE), 200, 100, again); }

    private static void openString(String html) { ClientWebManager.initOrBindSession(ID, html, null, 200, 100, false); }

    private static void openTemplate(UiPlacement placement) { FromServer.send(PageContent.template(TEMPLATE), ID, new CompoundTag(), placement, 200, 100); }

    // ------------------------------------------------------------------ 開く

    @Test
    @DisplayName("まだ何も読んでいないページと、サーバーを待つページは、サーバーのページ")
    void anEmptyPageIsNotOwn() {
        assertEquals(PageOrigin.SERVER, ClientWebManager.getOrCreateSession(ID).origin());
        openString(null);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("画面のファイル: 手元のパックのファイルなら手元、同じ名前でもサーバーのパックのファイルならサーバー")
    void aScreenFile() {
        openFile(false);
        assertEquals(PageOrigin.OWN, origin());
        ClientWebManager.clearSession(ID);
        files.put(FILE, fromServer(PAGE));
        openFile(false);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("Java が渡した HTML（画面・クライアントの API の画面と HUD）は、どこから来たか分からないのでサーバーの扱い")
    void aStringFromJava() {
        openString(PAGE);
        assertEquals(PageOrigin.SERVER, origin());
        ClientWebManager.clearSession(ID);
        new EnderFrameClientAPIImpl(NoCommands.none()).open(Ui.html(PAGE).session(ID));
        assertEquals(PageOrigin.SERVER, origin());
        ClientWebManager.clearSession(ID);
        new EnderFrameClientAPIImpl(NoCommands.none()).hud(Ui.html(PAGE).session(ID));
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("サーバーが開いたテンプレート（画面・HUD・ワールドの面）は、読んだファイルで決まる")
    void aTemplateTheServerOpened() {
        for (UiPlacement placement : UiPlacement.values()) {
            files.put(TEMPLATE_FILE, SourcedText.own(PAGE));
            ClientTemplateManager.clearCache();
            openTemplate(placement);
            assertEquals(PageOrigin.OWN, origin(), placement.name());
            ClientWebManager.clearSession(ID);
            files.put(TEMPLATE_FILE, fromServer(PAGE));
            ClientTemplateManager.clearCache();
            openTemplate(placement);
            assertEquals(PageOrigin.SERVER, origin(), placement.name());
            ClientWebManager.clearSession(ID);
        }
    }

    @Test
    @DisplayName("ほかの MOD が Java から渡すテンプレートは、サーバーの扱い")
    void aTemplateFromCode() {
        files.clear();
        Function<String, String> source = id -> PAGE;
        new EnderFrameClientAPIImpl(NoCommands.none()).addTemplateSource(source);
        try {
            openTemplate(UiPlacement.SCREEN);
            assertEquals(PageOrigin.SERVER, origin());
        } finally {
            new EnderFrameClientAPIImpl(NoCommands.none()).removeTemplateSource(source);
        }
    }

    @Test
    @DisplayName("サーバーが送った HTML は、手元のファイルと同じ中身でもサーバーのページ")
    void aPageTheServerSent() {
        for (UiPlacement placement : UiPlacement.values()) {
            FromServer.send(PageContent.html(PAGE, "", null), ID, new CompoundTag(), placement, 200, 100);
            assertEquals(PageOrigin.SERVER, origin(), placement.name());
            ClientWebManager.clearSession(ID);
        }
    }

    // ------------------------------------------------------------------ 後から替える

    @Test
    @DisplayName("手元のページに、サーバーが HTML を送ると、サーバーのページになる。手元のファイルを読み直せば戻る")
    void theServerReplacesAnOwnPage() {
        openFile(false);
        assertEquals(PageOrigin.OWN, origin());
        FromServer.page(ID, "<p id=p>server</p>", 200, 100);
        assertEquals(PageOrigin.SERVER, origin());
        openFile(false); // 結び直すだけでは、サーバーのページのまま
        assertEquals(PageOrigin.SERVER, origin());
        openFile(true);
        assertEquals(PageOrigin.OWN, origin());

        openTemplate(UiPlacement.CONTENT);
        assertEquals(PageOrigin.OWN, origin());
        FromServer.page(ID, PAGE, 200, 100);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("サーバーのページを映しているセッションに画面を結んでも、サーバーのページのまま")
    void bindingAScreenKeepsTheOrigin() {
        FromServer.page(ID, PAGE, 200, 100);
        openFile(false);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("値が届いても、出どころは変わらない（値の名前が何でも）")
    void valuesDoNotChangeTheOrigin() {
        CompoundTag values = new CompoundTag();
        for (String key : new String[] {"origin", "kind", "html", "p"}) values.putString(key, "OWN");
        openTemplate(UiPlacement.CONTENT);
        FromServer.change(ID, values);
        assertEquals(PageOrigin.OWN, origin());
        FromServer.page(ID, PAGE, 200, 100);
        FromServer.change(ID, values);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("サーバーがパックを配ると、開いているページは読み直した中身の出どころになり、パックが外れると戻る")
    void aServerPackArrivesAndLeaves() {
        openTemplate(UiPlacement.CONTENT);
        assertEquals(PageOrigin.OWN, origin());
        files.put(TEMPLATE_FILE, fromServer("<p id=p>pack</p>"));
        PageRefresh.refresh(null);
        assertEquals(PageOrigin.SERVER, origin());
        files.put(TEMPLATE_FILE, SourcedText.own(PAGE));
        PageRefresh.refresh(null);
        assertEquals(PageOrigin.OWN, origin());
    }

    @Test
    @DisplayName("中身が同じでも、サーバーのパックから読んだテンプレートで開き直せば、サーバーのページ")
    void theSameTextFromAServerPack() {
        openTemplate(UiPlacement.CONTENT);
        assertEquals(PageOrigin.OWN, origin());
        files.put(TEMPLATE_FILE, fromServer(PAGE));
        ClientTemplateManager.clearCache();
        openTemplate(UiPlacement.CONTENT);
        assertEquals(PageOrigin.SERVER, origin());
        openFile(true);
        assertEquals(PageOrigin.OWN, origin());
        files.put(FILE, fromServer(PAGE));
        openFile(false);
        assertEquals(PageOrigin.SERVER, origin());
    }

    @Test
    @DisplayName("手元のページが、サーバーのパックの CSS を 1 つでも読むと、サーバーのページ。無い CSS では変わらない")
    void aMixedPageIsAServerPage() {
        files.put(FILE, SourcedText.own("<link rel=stylesheet href='" + CSS + "'><link rel=stylesheet href='mymod:none.css'>" + PAGE));
        files.put(CSS, SourcedText.own("p{color:red}"));
        openFile(false);
        assertEquals(PageOrigin.OWN, origin());
        files.put(CSS, fromServer("p{color:blue}"));
        PageRefresh.refresh(null); // ページはそのままで、CSS だけを読み直す
        assertEquals(PageOrigin.SERVER, origin());
        ClientWebManager.clearSession(ID);
        openFile(false);
        assertEquals(PageOrigin.SERVER, origin());
    }

    // ------------------------------------------------------------------ 入口が増えたとき

    /** ここに出ない所で文書を入れると、出どころが決まらない。{@code TrackerBoards} は、ページの一部をコピーした絵で、ページではない。 */
    @Test
    @DisplayName("ビューに文書を入れるのは、出どころを決めるセッションだけ")
    void onlyTheSessionLoadsDocuments() throws IOException {
        Pattern load = Pattern.compile("\\bview(?:\\(\\))?\\s*\\.load\\(");
        Map<String, Long> found = new TreeMap<>();
        for (String root : new String[] {"src/main/java", "src/mc"}) {
            try (Stream<Path> all = Files.walk(Path.of(root))) {
                for (Path file : all.filter(f -> f.toString().endsWith(".java")).toList()) {
                    long n = load.matcher(Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "")).results().count();
                    if (n > 0) found.merge(file.getFileName().toString(), n, Long::sum);
                }
            }
        }
        assertEquals(Map.of("SessionContext.java", 1L, "TrackerBoards.java", 1L), found);
    }
}
