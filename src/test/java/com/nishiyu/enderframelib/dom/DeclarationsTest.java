package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD の宣言（M6f-7D でエンジンの内部の {@code DeclarativeBindings}・{@code Bindings} から MOD の {@code dom} パッケージへ移した）を公開の
 * DOM で確かめる: 宣言の読み取り、仮想リスト、HUD の雛形、テンプレート変数（2 回目以降の値。穴②）。
 */
class DeclarationsTest {

    private static View view(String body) {
        View v = BulixEngine.html("<html><body>" + body + "</body></html>").size(400, 200).manualTime().build();
        v.frame(0, true);
        return v;
    }

    @Test
    void scanFindsEachDeclarationAndReadsTheChannelFromAncestors() {
        try (View v = view("<div id='root' data-channel='stats'>"
                + "<div id='hud1' data-hud data-hud-display='block' data-hud-require-nbt='tag1, tag2'><b>{{name}}</b></div>"
                + "<div id='tracker1' data-tracker data-tracker-radius='15.5' data-tracker-y-offset='1.2' data-tracker-type='player'>"
                + "<span data-bind='hp'>x</span></div>"
                + "<span id='hp' data-bind='hp'>0</span>"
                + "<span id='own' data-channel-mana='magic' data-bind='title:mana'></span>"
                + "<div id='list1' data-list='items'><template><i>{{id}}</i></template></div>"
                + "</div><span id='state' data-bind='status'>-</span>")) {
            List<String> events = new ArrayList<>();
            Declarations.scan(v.window().getDocument().getDocumentElement(), new DeclarationSink() {
                @Override public void bindData(Element el, String channel, String path, String targetAttr) {
                    events.add("data:" + el.getId() + ":" + channel + ":" + path + ":" + targetAttr);
                }

                @Override public void bindVirtualList(Element el, String channel, HTMLTemplateElement template, int itemW, int itemH) {
                    events.add("vlist:" + el.getId() + ":" + channel + ":" + itemW + "x" + itemH);
                }

                @Override public void bindHud(Element el, String origDisplay, List<String> requireNbt) {
                    events.add("hud:" + el.getId() + ":" + origDisplay + ":" + requireNbt);
                }

                @Override public void bindTracker(Element el, double radius, double yOffset, String targetType, List<String> requireNbt) {
                    events.add("tracker:" + el.getId() + ":" + radius + ":" + yOffset + ":" + targetType);
                }
            });
            assertEquals(List.of("hud:hud1:block:[tag1, tag2]", "tracker:tracker1:15.5:1.2:player", "data:hp:stats:hp:text",
                    "data:own:magic:mana:title", "vlist:list1:stats:36x36"), events,
                    "祖先の data-channel を読む・キー別のチャンネルが先・追跡表示の雛形の中は読まない・チャンネルの無い data-bind（画面の状態）は読まない");
        }
    }

    @Test
    void virtualListRendersTheVisibleRowsBetweenSpacers() {
        try (View v = view("<div id='t' data-container-width='400' data-visible-rows='5'><template><div>{{name}} - {{count}}</div></template></div>")) {
            Element target = v.window().getDocument().getElementById("t");
            HTMLTemplateElement template = (HTMLTemplateElement) target.getFirstElementChild();
            VirtualList.render(target, template, List.of(Map.of("name", "Apple", "count", "5"), Map.of("name", "Banana", "count", "12")), 100, 20);
            assertEquals("20", target.getAttribute("data-scroll-h"), "4 つで 1 行 × 20px");
            assertEquals(5, target.getChildElementCount(), "雛形・上の空き・2 行・下の空き");
            assertTrue(target.getFirstElementChild() instanceof HTMLTemplateElement, "雛形は残す");
            Element first = target.getFirstElementChild().getNextElementSibling().getNextElementSibling();
            assertEquals("Apple - 5", first.getTextContent());
            assertEquals("Banana - 12", first.getNextElementSibling().getTextContent());
            assertTrue(template.getContent().getFirstElementChild().getTextContent().contains("{{name}}"), "雛形は書き換えない");
        }
    }

    @Test
    void hudTemplateResolvesDataHidesByConditionAndExpandsJsonLists() {
        try (View v = view("<div id='root'><p id='show' data-show='visible' style='color:red'>Hello {{target}} {{@hp}}</p>"
                + "<div id='list' data-list='{{items}}'><span>Val: {{_value}}</span></div></div>")) {
            Element root = v.window().getDocument().getElementById("root");
            HudTemplate template = new HudTemplate(TemplateText.NO_I18N,
                    json -> json.contains("item1") ? List.of(Map.of("_value", "item1"), Map.of("_value", "item2")) : null);
            template.apply(root, Map.of("visible", "false", "target", "World", "items", "['item1','item2']"), Map.of("@hp", "18"));
            Element show = v.window().getDocument().getElementById("show");
            assertEquals("none", show.getStyle().getPropertyValue("display"), "data-show が偽なら隠す");
            assertFalse(show.hasAttribute("data-show"));
            assertEquals("Hello World 18", show.getTextContent());
            Element list = v.window().getDocument().getElementById("list");
            assertEquals(2, list.getChildElementCount());
            assertEquals("Val: item1", list.getFirstElementChild().getTextContent());
            assertEquals("Val: item2", list.getLastElementChild().getTextContent());
        }
    }

    @Test
    void templateVariablesCanChangeMoreThanOnce() {
        try (View v = view("<p id='p' title='HP {{@hp}}'>{{@fps}} FPS</p><template><i>{{@fps}}</i></template>")) {
            Document doc = v.window().getDocument();
            TemplateVariables vars = new TemplateVariables(TemplateText.NO_I18N);
            vars.collect(doc);
            assertEquals(java.util.Set.of("@fps", "@hp"), vars.keys(), "雛形の中は数えない");
            assertTrue(vars.apply(Map.of("@fps", "60", "@hp", "20"), key -> null));
            assertEquals("60 FPS", doc.getElementById("p").getTextContent());
            assertFalse(vars.apply(Map.of("@fps", "60", "@hp", "20", "@other", "x"), key -> null), "使う鍵が同じなら書かない");
            assertTrue(vars.apply(Map.of("@fps", "30", "@hp", "19"), key -> null), "2 回目も元の文から解く（穴②）");
            assertEquals("30 FPS", doc.getElementById("p").getTextContent());
            assertEquals("HP 19", doc.getElementById("p").getAttribute("title"));
        }
    }

    @Test
    void takesOnlyTheTextThatWasLeftAsWritten() {
        try (View v = view("<p>page</p>")) {
            Document doc = v.window().getDocument();
            Element a = doc.createElement("i"), b = doc.createElement("i");
            a.setTextContent("{{i18n:k}}");
            b.setTextContent("{{i18n:k}} {{x}}");
            doc.getBody().appendChild(a);
            doc.getBody().appendChild(b);
            TemplateVariables vars = new TemplateVariables((k, args) -> "word");
            vars.collect(a);
            vars.collect(b);
            assertTrue(vars.takeTranslation(Map.of("@lang", "en_us")));
            ((io.github.bulixengine.web.Text) b.getFirstChild()).setData("word {{i18n:typed}}"); // エンジンが、打った値を入れた
            vars.adopt();
            assertTrue(vars.apply(Map.of("@lang", "en_us"), key -> null));
            assertEquals("word", a.getTextContent());
            assertEquals("word {{i18n:typed}}", b.getTextContent());
            assertFalse(vars.takeTranslation(Map.of("@lang", "en_us")), "同じ言語では、もう頼まない");
        }
    }
}
