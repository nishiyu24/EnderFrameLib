package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 1 つの字に、訳（{@code {{i18n:…}}}）・ゲームの変数（{@code {{@…}}}）・ページの値（{@code {{…}}}）が混ざるページ（EF13-16 で見つけた）。 */
class MixedTextTest {
    private static final String ID = "mixed_text";
    private final Language was = Language.getInstance();
    private SessionContext session;

    @AfterEach
    void close() {
        Language.inject(was);
        ClientWebManager.clearSession(ID);
    }

    private static void speak(Map<String, String> words) {
        Language.inject(new Language() {
            @Override public String getOrDefault(String key, String or) { return words.getOrDefault(key, or); }

            @Override public boolean has(String key) { return words.containsKey(key); }

            @Override public boolean isDefaultRightToLeft() { return false; }

            @Override public FormattedCharSequence getVisualOrder(FormattedText text) { return sink -> true; }

            @Override public Map<String, String> getLanguageData() { return words; }
        });
    }

    /** 字と {@code title} の両方に {@code text} を書いたページ。値 {@code gold} は、開く前から 1。 */
    private void open(String text) { open(text, 1); }

    private void open(String text, Object gold) {
        speak(Map.of("gold", "Gold", "of", "%s coins"));
        session = ClientWebManager.getOrCreateSession(ID);
        load(text);
        session.stateStore().set("gold", gold);
        SessionTesting.step(session);
    }

    private void load(String text) { session.post(() -> session.loadLocalHtml("<p id=s title='" + text + "'>" + text + "</p><div id=more></div>", 300, 200)); }

    private void variables(String name, String language) {
        session.post(() -> session.bindings().applyVariablesNow(Map.of("@name", name, "@lang", language)));
        SessionTesting.step(session);
    }

    private void gold(int value) {
        session.stateStore().set("gold", value);
        SessionTesting.step(session);
    }

    private void shows(String expected) {
        assertEquals(expected, SessionTesting.read(session, () -> session.element("s").getTextContent()));
        assertEquals(expected, SessionTesting.read(session, () -> session.element("s").getAttribute("title")), "属性");
    }

    @Test
    @DisplayName("訳と値を 1 つの字に混ぜても、値が生の字句に戻らない。言語を替えると、値を残して訳し直す")
    void translationWithAValue() {
        open("{{i18n:gold}}: {{gold}}");
        variables("Alex", "en_us");
        shows("Gold: 1");
        gold(2);
        shows("Gold: 2");
        speak(Map.of("gold", "KIN"));
        variables("Alex", "ja_jp");
        shows("KIN: 2");
    }

    @Test
    @DisplayName("訳に入れる値も、言語を替えても残る")
    void translationOfAValue() {
        open("{{i18n:of, gold}}");
        variables("Alex", "en_us");
        shows("1 coins");
        speak(Map.of("of", "KIN %s"));
        variables("Alex", "ja_jp");
        shows("KIN 1");
        gold(5);
        shows("KIN 5");
    }

    @Test
    @DisplayName("ゲームの変数と値を混ぜると、どちらが変わっても、両方が出る")
    void variableWithAValue() {
        open("{{@name}} {{i18n:gold}} {{gold}} {{never}}");
        variables("Alex", "en_us");
        shows("Alex Gold 1 {{never}}");
        gold(2);
        shows("Alex Gold 2 {{never}}");
        variables("Steve", "en_us");
        shows("Steve Gold 2 {{never}}");
        session.stateStore().remove("gold");
        SessionTesting.step(session);
        shows("Steve Gold  {{never}}");
    }

    @Test
    @DisplayName("人が打った値に字句が書いてあっても、訳さず、次の値も出る")
    void aValueIsNotATemplate() {
        open("{{i18n:gold}}: {{gold}}", "{{i18n:of}} {{@name}}");
        variables("Alex", "en_us");
        shows("Gold: {{i18n:of}} {{@name}}");
        load("{{i18n:gold}}: {{gold}}"); // 値のあるページを読み直す
        variables("Alex", "en_us");
        shows("Gold: {{i18n:of}} {{@name}}");
        gold(3);
        speak(Map.of("gold", "KIN"));
        variables("Steve", "ja_jp");
        shows("KIN: 3");
    }

    @Test
    @DisplayName("後から足した字の訳も出る。HTML で足しても、字だけを入れても")
    void translationOfAddedText() {
        open("{{gold}}");
        variables("Alex", "en_us");
        session.post(() -> {
            var added = session.dom().createElement("b");
            added.setTextContent("{{i18n:gold}}: {{gold}}");
            session.element("more").appendChild(added);
            added = session.dom().createElement("i");
            session.element("more").appendChild(added);
            added.setInnerHTML(", {{i18n:gold}} {{gold}}");
        });
        SessionTesting.step(session);
        variables("Alex", "en_us");
        assertEquals("Gold: 1, Gold 1", SessionTesting.read(session, () -> session.element("more").getTextContent()));
        gold(3);
        assertEquals("Gold: 3, Gold 3", SessionTesting.read(session, () -> session.element("more").getTextContent()));
    }
}
