package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** ページのエラーの覚え方（EF13-2）。 */
class PageProblemsTest {
    private final PageProblems problems = new PageProblems();

    private static RuntimeException thrown(String message, StackTraceElement... trace) {
        RuntimeException e = new IllegalStateException(message);
        e.setStackTrace(trace);
        return e;
    }

    private static StackTraceElement at(String type, String file, int line) { return new StackTraceElement(type, "run", file, line); }

    @Test
    void theSameProblemIsOneProblemWithACount() {
        assertTrue(problems.add(ProblemKind.FILE, "shop.css", ""));
        assertFalse(problems.add(ProblemKind.FILE, "shop.css", ""));
        assertTrue(problems.add(ProblemKind.IMAGE, "shop.css", ""), "種類が違えば別");
        assertFalse(problems.add(ProblemKind.IMAGE, "shop.css", ""), "絵は、描くたびに探すので数えない");
        assertEquals(List.of(new PageProblem(ProblemKind.FILE, "shop.css", "", null, 0, 2), new PageProblem(ProblemKind.IMAGE, "shop.css", "", null, 0, 1)), problems.list());
        problems.clear();
        assertEquals(List.of(), problems.list());
        assertTrue(problems.add(ProblemKind.FILE, "shop.css", ""), "読み直したページでまた起きたら、また初めて");
    }

    /** 失敗した所が Minecraft やこの MOD の中でも、作る人のコードの行を指す。 */
    @Test
    void aFailurePointsAtTheCodeOfTheOneWhoMadeThePage() {
        problems.failed("click", thrown("no", at("java.util.Objects", "Objects.java", 1), at("com.nishiyu.enderframelib.api.Ui", "Ui.java", 20), at("com.shop.ShopScreen", "ShopScreen.java", 42), at("io.github.bulixengine.host.View", "View.java", 9)));
        assertEquals(new PageProblem(ProblemKind.CODE, "click", "java.lang.IllegalStateException: no", "ShopScreen.java", 42, 1), problems.list().getFirst());
        problems.clear();
        problems.failed("", thrown("no", at("net.minecraft.Util", "Util.java", 7), at("java.lang.Thread", "Thread.java", 1)));
        assertEquals("Util.java", problems.list().getFirst().file());
        problems.clear();
        problems.failed("", thrown("no"));
        assertNull(problems.list().getFirst().file());
    }

    @Test
    void endlesslyDifferentFailuresDoNotGrowForever() {
        for (int i = 0; i < 1000; i++) problems.add(ProblemKind.SCRIPT, "", "error " + i);
        assertEquals(PageProblems.MOST, problems.list().size());
        assertFalse(problems.add(ProblemKind.SCRIPT, "", "error 5"));
        assertEquals(2, problems.list().get(5).count(), "覚えている物は、数え続ける");
    }

    /** 不具合の報告にコピーされる文に、例外の文（URL や入力の値が入りうる）を入れない。 */
    @Test
    void theLastFailureNamesOnlyTheTypeAndThePlace() {
        assertEquals("", problems.lastFailure());
        problems.failed("click", thrown("https://example.com/?token=secret", at("com.shop.ShopScreen", "ShopScreen.java", 42)));
        assertEquals("IllegalStateException at ShopScreen.java:42", problems.lastFailure());
        problems.clear();
        assertEquals("IllegalStateException at ShopScreen.java:42", problems.lastFailure());
    }
}
