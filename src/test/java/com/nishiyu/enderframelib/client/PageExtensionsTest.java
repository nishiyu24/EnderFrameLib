package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.command.NoCommands;
import io.github.bulixengine.extension.ElementBehavior;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** ほかの MOD がページに足す拡張（EF8-4）: これから開くページに付き、外した後のページには付かず、1 つの失敗でほかのページを止めない。 */
class PageExtensionsTest {
    private static final String PAGE = "page_extensions_test", OTHER = "page_extensions_other";

    @AfterEach
    void close() {
        ClientWebManager.clearSession(PAGE);
        ClientWebManager.clearSession(OTHER);
    }

    private static String greeting(String id) {
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.loadLocalHtml("<p id='p' data-greet='hello'></p>", 200, 100);
        SessionTesting.step(session);
        return SessionTesting.read(session, () -> session.element("p").getTextContent());
    }

    /** 属性 {@code data-greet} の値を、要素の文字にする。 */
    private static Extension greet() {
        return ctx -> ctx.behaviors().register("data-greet", element -> new Greeting(element));
    }

    private record Greeting(Element element) implements ElementBehavior {
        @Override
        public void connected() {
            element.setTextContent(element.getAttribute("data-greet"));
        }
    }

    @Test
    void pagesOpenedWhileItIsAddedGetTheExtension() {
        EnderFrameClientAPI api = new EnderFrameClientAPIImpl(NoCommands.none());
        Function<String, Extension> broken = id -> { throw new IllegalStateException("boom"); };
        Function<String, Extension> mine = id -> id.equals(PAGE) ? greet() : null;
        api.addPageExtension(broken);
        api.addPageExtension(mine);
        try {
            assertEquals("hello", greeting(PAGE), "ほかの MOD の拡張が失敗しても付く");
            assertEquals("", greeting(OTHER), "null を返したページには付かない");
        } finally {
            api.removePageExtension(broken);
            api.removePageExtension(mine);
        }
        ClientWebManager.clearSession(PAGE);
        assertEquals("", greeting(PAGE), "外した後に開いたページには付かない");
    }
}
