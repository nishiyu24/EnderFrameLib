package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** 変わったファイルを、それを使う開いているページに出す（EF6-1）。 */
class PageRefreshTest {
    private static final String ID = "page_refresh";
    private static final String LINK = "<link rel=stylesheet href='mymod:a.css'>";
    private final Map<String, String> files = new HashMap<>();

    @BeforeEach
    void start() {
        ClientTemplateManager.clearCache();
        McResourceText.client(name -> com.nishiyu.enderframelib.resource.SourcedText.own(files.get(name)));
        files.put("mymod:a.css", "#p{width:10px}");
    }

    @AfterEach
    void stop() {
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
        McResourceText.client(null);
    }

    private static SessionContext session() {
        SessionContext s = ClientWebManager.getSession(ID);
        SessionTesting.step(s);
        return s;
    }

    private static Element element(String id) {
        SessionContext s = session();
        return SessionTesting.read(s, () -> s.element(id));
    }

    private static double width() {
        SessionContext s = session();
        return SessionTesting.read(s, () -> s.element("p").getBoundingClientRect().getWidth());
    }

    /** サーバーが面に貼ったテンプレート（画面が無い）。 */
    private void template(String html) {
        files.put("mymod:enderframe_ui/panel.html", html);
        CompoundTag values = new CompoundTag();
        values.putInt("n", 7);
        FromServer.openSurface("mymod:panel", ID, values, 200, 100);
        session();
    }

    @Test
    @DisplayName("CSS だけが変わったら、打った文字と Java が変えた所を残して、CSS だけを替える")
    void aChangedStylesheetKeepsThePage() {
        ClientWebManager.initOrBindSession(ID, LINK + "<div id=p></div><input id=f>", null, 200, 100, false);
        assertEquals(10, width());
        Element before = element("p");
        ClientWebManager.getSession(ID).post(() -> ((HTMLInputElement) ClientWebManager.getSession(ID).element("f")).setValue("typed"));

        files.put("mymod:a.css", "#p{width:30px}");
        PageRefresh.refresh(null);
        assertEquals(30, width());
        assertSame(before, element("p"));
        assertEquals("typed", ((HTMLInputElement) element("f")).getValue());
    }

    @Test
    @DisplayName("サーバーのページも、<link> の先のクライアントの CSS だけを替える")
    void aServerPageFollowsTheStylesheetsOfTheClient() {
        FromServer.send(PageContent.html(LINK + "<div id=p></div>", "", null), ID, new CompoundTag(), UiPlacement.SURFACE, 200, 100);
        assertEquals(10, width());
        Element before = element("p");
        files.put("mymod:a.css", "#p{width:30px}");
        PageRefresh.refresh(null);
        assertEquals(30, width());
        assertSame(before, element("p"));
    }

    @Test
    @DisplayName("テンプレートの HTML が変わったら読み直し、サーバーの値を当て直す。変わらなければ触らない")
    void aChangedTemplateIsReadAgain() {
        template(LINK + "<div id=p>old</div>");
        Element before = element("p");
        PageRefresh.refresh(null);
        assertSame(before, element("p"), "何も変わっていない");

        files.put("mymod:enderframe_ui/panel.html", LINK + "<div id=p>new</div><i id=n data-bind=n></i>");
        PageRefresh.refresh(null);
        assertEquals("new", element("p").getTextContent());
        assertEquals("7", element("n").getTextContent());
        Element after = element("p");
        PageRefresh.refresh(null);
        assertSame(after, element("p"), "1 つの変化で、読み直すのは 1 度");
    }

    @Test
    @DisplayName("画面の一部に置いたページも読み直し、動作を登録し直す")
    void aChangedPageOnAPartOfAScreenIsReadAgain() {
        files.put("mymod:part.html", "<div id=p>old</div>");
        int[] registered = {0};
        List<GuiEventListener> children = new ArrayList<>();
        Screen screen = new Screen(Component.literal("other")) {
            @Override public List<? extends GuiEventListener> children() { return children; }
        };
        EnderPageWidget part = new EnderPageWidget(screen, ID, 0, 0, 200, 100, ResourceLocation.parse("mymod:part.html")) {
            @Override protected void registerWebActions() { registered[0]++; }
        };
        children.add(part);
        ((PagePart) part.part()).beforeDraw();
        assertEquals("old", element("p").getTextContent());

        files.put("mymod:part.html", "<div id=p>new</div>");
        PageRefresh.refresh(screen);
        assertEquals("new", element("p").getTextContent());
        assertEquals(2, registered[0]);
    }

    @Test
    @DisplayName("読めなくなったファイルでは、今のページのまま。また読めたら替わる")
    void aMissingFileKeepsThePage() {
        template("<div id=p>old</div>");
        String name = "mymod:enderframe_ui/panel.html";
        files.put(name, "");
        PageRefresh.refresh(null);
        files.remove(name);
        PageRefresh.refresh(null);
        assertEquals("old", element("p").getTextContent());
        files.put(name, "<div id=p>back</div>");
        PageRefresh.refresh(null);
        assertEquals("back", element("p").getTextContent());
    }

    @Test
    @DisplayName("@import の先が変わったら、ページごと読み直す")
    void anImportedStylesheetReadsThePageAgain() {
        files.put("mymod:a.css", "@import 'mymod:b.css';");
        files.put("mymod:b.css", "#p{width:10px}");
        template(LINK + "<div id=p></div>");
        assertEquals(10, width());
        Element before = element("p");
        files.put("mymod:b.css", "#p{width:30px}");
        PageRefresh.refresh(null);
        assertEquals(30, width());
        assertNotSame(before, element("p"));
    }

    @Test
    @DisplayName("画面のページは、画面が読み直す（操作とリスナーをつなぎ直せる）。隠れている画面は、戻ったときに読む")
    void aScreenReadsItsOwnPage() {
        files.put("mymod:ui/map.html", "<div id=p>old</div>");
        AtomicInteger wired = new AtomicInteger();
        AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal("x"), ID, 200, 100) {
            { setHtmlResource(ResourceLocation.parse("mymod:ui/map.html")); }

            @Override protected void registerWebActions() { wired.incrementAndGet(); }
        };
        screen.support().load(false);
        assertEquals("old", element("p").getTextContent());

        files.put("mymod:ui/map.html", "<div id=p>new</div>");
        PageRefresh.refresh(screen);
        assertEquals("new", element("p").getTextContent());
        assertEquals(2, wired.get());

        files.put("mymod:ui/map.html", "<div id=p>newer</div>");
        PageRefresh.refresh(null);
        assertEquals("new", element("p").getTextContent());
        screen.support().load(false); // 戻った画面の init
        assertEquals("newer", element("p").getTextContent());
    }
}
