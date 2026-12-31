package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 掛かった規則の、書いてある所（EF13-2）。 */
class RulePlacesTest {
    private static final String ID = "devtools_places";

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    @Test
    @DisplayName("規則の中の規則の後ろにある宣言も、外の規則のもの")
    void declarationsAfterANestedRuleBelongToTheOuterRule() {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> session.loadLocalHtml("<style>.p {\n top: 0;\n .q { left: 0 }\n bottom: 2px }\n.p { bottom: 3px }</style><p class=p id=p>a</p>", 400, 300));
        SessionTesting.step(session);
        List<String> places = SessionTesting.read(session, () -> {
            PageCheck check = new PageCheck(session);
            return ElementFacts.of(session.view(), session.dom().getElementById("p"), null, null).report().rules().stream()
                    .filter(rule -> rule.origin() == MatchedRule.Origin.AUTHOR).map(check::place).toList();
        });
        assertEquals(List.of("HTML:1", "HTML:1", "HTML:5"), places, "エンジンは、後ろの宣言を別の規則として答える");
    }
}
