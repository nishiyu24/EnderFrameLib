package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * ページの無い面（まだ描いていない・ページを使わない・閉じた）への入力は、空のページを作らない（EF3-13）。ページを作るのは、面を描く側（{@code ensureSynced}）と、
 * 開く側だけ。ページを 1 つ作ると描画のスレッドが止まる（初めての 1 つで 0.5 秒ほど）。
 */
class InputWithoutPageTest {
    private static final String SESSION = "input_test:no_page";

    @AfterEach
    void close() { ClientWebManager.clearSession(SESSION); }

    @TestFactory
    @DisplayName("どの入力も、ページを作らず、使わなかったと答える")
    Stream<DynamicTest> noInputMakesAPage() {
        return Stream.of(
                input("照準の移動", () -> { ClientScreenInteractionManager.handleHover(SESSION, 5, 5); return false; }),
                input("押す", () -> ClientScreenInteractionManager.handleClick(SESSION, 5, 5, 0)),
                input("押したままの移動", () -> ClientScreenInteractionManager.handleDrag(SESSION, 5, 5)),
                input("離す", () -> { ClientScreenInteractionManager.handleRelease(SESSION, 5, 5, 0); return false; }),
                input("ホイール", () -> ClientScreenInteractionManager.handleScroll(SESSION, 5, 5, 0, -1)),
                input("面を離れる", () -> { ClientScreenInteractionManager.handleLeave(SESSION); return false; }));
    }

    private static DynamicTest input(String name, java.util.function.BooleanSupplier send) {
        return DynamicTest.dynamicTest(name, () -> {
            ClientWebManager.clearSession(SESSION);
            assertFalse(send.getAsBoolean());
            assertNull(ClientWebManager.getSession(SESSION));
        });
    }
}
