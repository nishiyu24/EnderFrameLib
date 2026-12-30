package com.nishiyu.enderframelib.client.template;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * フェーズ H2: ClientTemplateManager の単体テスト。
 * テンプレートの登録、取得、DOM展開、クライアント所有権モデルの適用を検証。
 */
public class ClientTemplateManagerTest {

    @BeforeEach
    @AfterEach
    void cleanUp() {
        ClientTemplateManager.clearCache();
        ClientTemplateManager.clearSources();
    }

    @Test
    @DisplayName("登録した取得元から、候補の順（enderframe_ui/ が先）で HTML を解決する")
    void testSourceResolution() {
        java.util.List<String> asked = new java.util.ArrayList<>();
        ClientTemplateManager.addSource(id -> {
            asked.add(id);
            return id.equals("mymod:enderframe_ui/panel.html") ? SourcedText.own("<div id=\"from-source\">x</div>") : null;
        });
        ClientTemplate t = ClientTemplateManager.getTemplate("mymod:panel");
        assertNotNull(t);
        assertTrue(t.html().contains("from-source"));
        assertEquals(java.util.List.of("mymod:enderframe_ui/panel.html"), asked);
    }

    @Test
    @DisplayName("取得元が例外を投げても次の候補へ進み、見つからなければ null")
    void testFailingSourceIsSkipped() {
        ClientTemplateManager.addSource(id -> { throw new IllegalStateException("boom"); });
        assertNull(ClientTemplateManager.getTemplate("mymod:missing_one"));
    }

    /** EF8-4: ほかの MOD が Java から渡すテンプレート。資源パックで差し替えられるように、ファイルが先。 */
    @Test
    @DisplayName("Java の取得元はファイルが無いときだけ聞かれ、外すと答えたテンプレートも消える")
    void aModCanProvideTemplatesFromCode() {
        var api = new com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl(NoCommands.none());
        java.util.function.Function<String, String> broken = id -> { throw new IllegalStateException("boom"); };
        java.util.function.Function<String, String> source = id -> id.startsWith("mymod:") ? "<p>code " + id + "</p>" : null;
        ClientTemplateManager.addSource(id -> id.equals("mymod:enderframe_ui/file.html") ? SourcedText.own("<p>file</p>") : null);
        api.addTemplateSource(broken);
        api.addTemplateSource(source);
        try {
            assertEquals("<p>code mymod:made</p>", ClientTemplateManager.getTemplate("mymod:made").html(), "ほかの MOD の取得元が失敗しても、次へ進む");
            assertEquals("<p>file</p>", ClientTemplateManager.getTemplate("mymod:file").html());
            assertNull(ClientTemplateManager.getTemplate("other:made"));
        } finally {
            api.removeTemplateSource(broken);
            api.removeTemplateSource(source);
        }
        assertNull(ClientTemplateManager.getTemplate("mymod:made"));
    }

    @Test
    @DisplayName("名前空間なしは enderframelib 名前空間として扱う")
    void testDefaultNamespace() {
        java.util.List<String> asked = new java.util.ArrayList<>();
        ClientTemplateManager.addSource(id -> { asked.add(id); return null; });
        ClientTemplateManager.getTemplate("lonely");
        assertEquals("enderframelib:enderframe_ui/lonely.html", asked.get(0));
    }

    @Test
    @DisplayName("テンプレートの登録と取得、パース結果の保持を検証")
    void testRegisterAndGetTemplate() {
        String html = """
                <html>
                <head>
                    <style>
                        .progress-bar { width: 100px; background-color: #333; }
                    </style>
                </head>
                <body>
                    <div id="machine">
                        <span id="title">Crusher</span>
                        <div id="bar" class="progress-bar"></div>
                    </div>
                </body>
                </html>
                """;

        ClientTemplate template = ClientTemplateManager.registerTemplate("mymod:crusher", html);
        assertNotNull(template);
        assertEquals("mymod:crusher", template.templateId());
        assertTrue(ClientTemplateManager.hasTemplate("mymod:crusher"));
        assertEquals(1, ClientTemplateManager.cachedCount());

        // getTemplate から同一キャッシュエントリが取得できること
        ClientTemplate fetched = ClientTemplateManager.getTemplate("mymod:crusher");
        assertSame(template, fetched);

        // 解析はしない（文書はセッションのビューが読み込むときに作る。M6f-7E）。HTML はそのまま持つ
        assertEquals(html, template.html());
    }

    @Test
    @DisplayName("テンプレートから開いた文書はセッションごとに別の木で、所有者はクライアント（M6f-7D・7E）")
    void testTemplateDocumentsAreIndependentPerSession() {
        String html = "<div id='root'><span id='txt'>Initial</span></div>";
        ClientTemplate template = ClientTemplateManager.registerTemplate("mymod:test", html);
        SessionContext a = ClientWebManager.getOrCreateSession("template-a");
        SessionContext b = ClientWebManager.getOrCreateSession("template-b");
        try {
            a.loadTemplate(template, 200, 100);
            b.loadTemplate(template, 200, 100);
            SessionTesting.step(a);
            SessionTesting.step(b);
            Element txtA = a.element("txt");
            Element txtB = b.element("txt");
            assertNotNull(txtA);
            assertNotNull(txtB);
            assertNotSame(txtA, txtB);

            // a の文書を変えても b には波及しない
            SessionTesting.read(a, () -> { txtA.setTextContent("Modified"); return null; });
            assertEquals("Modified", txtA.getTextContent());
            assertEquals("Initial", txtB.getTextContent());
        } finally {
            ClientWebManager.clearSession("template-a");
            ClientWebManager.clearSession("template-b");
        }
    }

    @Test
    @DisplayName("存在しないテンプレートの適切なハンドリングを検証")
    void testNotFoundTemplate() {
        ClientTemplate template = ClientTemplateManager.getTemplate("nonexistent:dummy_template_xyz");
        assertNull(template);
    }

    @Test
    @DisplayName("キャッシュクリアと個別削除の検証")
    void testCacheClearAndRemove() {
        ClientTemplateManager.registerTemplate("mymod:t1", "<div>1</div>");
        ClientTemplateManager.registerTemplate("mymod:t2", "<div>2</div>");
        assertEquals(2, ClientTemplateManager.cachedCount());

        ClientTemplateManager.removeTemplate("mymod:t1");
        assertFalse(ClientTemplateManager.hasTemplate("mymod:t1"));
        assertTrue(ClientTemplateManager.hasTemplate("mymod:t2"));
        assertEquals(1, ClientTemplateManager.cachedCount());

        ClientTemplateManager.clearCache();
        assertEquals(0, ClientTemplateManager.cachedCount());
    }
}
