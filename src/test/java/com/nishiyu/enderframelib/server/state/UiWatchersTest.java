package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.UiPlacement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** ページの出来事が、起きた順に 1 度ずつ、tick の終わりに届くか（EF12-2）。 */
class UiWatchersTest {

    private final List<String> heard = new ArrayList<>();
    /** 知らせを受けて走らせること。 */
    private Runnable reaction = () -> {};
    private boolean allowed = true;

    private final UiWatcher watcher = new UiWatcher() {
        @Override public Runnable opened(UIStateImpl page, ServerPlayer player) { return then("opened " + page.name()); }

        @Override public Runnable closed(UIStateImpl page, ServerPlayer player) { return then("closed " + page.name() + " " + page.get("n")); }

        @Override public Runnable changed(UIStateImpl page, Set<String> keys) { return then("changed " + new TreeSet<>(keys)); }

        @Override public boolean allows(UIStateImpl page, ServerPlayer player, String action, CompoundTag payload) { return allowed; }

        private Runnable then(String what) {
            return () -> {
                heard.add(what);
                reaction.run();
            };
        }
    };

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice"), bob = TestServerPlayerHelper.createMockPlayer("Bob");

    @BeforeEach
    void watch() { UiWatchers.add(watcher); }

    @AfterEach
    void stop() {
        UiWatchers.remove(watcher);
        UIStateManager.clearAll();
    }

    private List<String> tick() {
        heard.clear();
        UIStateManager.tickAll();
        return List.copyOf(heard);
    }

    private static UIStateImpl page(String id) {
        UIStateImpl page = UIStateManager.getOrCreatePage(id);
        page.loadHtml("<p>{{n}}</p>");
        return page;
    }

    @Test
    @DisplayName("見始めは人ごとに 1 度、見終わりは最後の値と一緒に届き、値の変化は tick ごとにまとまる")
    void everyEventIsHeardOnce() {
        UIStateImpl page = page("watched");
        page.set("n", 1);
        page.show(alice, UiPlacement.SCREEN);
        assertTrue(heard.isEmpty(), "ページを変えている途中に届いた");
        assertEquals(List.of("opened watched", "changed [n]"), tick());

        page.show(alice, UiPlacement.SCREEN); // 同じ人にもう一度見せても、見始めではない
        page.show(bob, UiPlacement.SURFACE); // ワールドの画面を見始めた人
        page.set("n", 2);
        page.set("n", 3);
        page.set("m", 1);
        assertEquals(List.of("opened watched", "changed [m, n]"), tick());

        page.hideFrom(bob);
        page.hideFrom(bob);
        page.close();
        page.close();
        assertEquals(List.of("closed watched 3", "closed watched 3"), tick());
        assertEquals(List.of(), tick());
    }

    @Test
    @DisplayName("見終わりの知らせの中では、最後の値を読める")
    void theLastValuesAreReadableWhileClosing() {
        List<Object> last = new ArrayList<>();
        UiWatcher reader = new UiWatcher() {
            @Override public Runnable opened(UIStateImpl page, ServerPlayer player) { return null; }

            @Override
            public Runnable closed(UIStateImpl page, ServerPlayer player) {
                last.add(page.get("n"));
                return null;
            }

            @Override public Runnable changed(UIStateImpl page, Set<String> keys) { return null; }

            @Override public boolean allows(UIStateImpl page, ServerPlayer player, String action, CompoundTag payload) { return true; }
        };
        UiWatchers.add(reader);
        try {
            UIStateImpl page = page("last");
            page.set("n", 7);
            page.show(alice, UiPlacement.SCREEN);
            page.close();
            assertEquals(List.of(7), last);
        } finally {
            UiWatchers.remove(reader);
        }
    }

    @Test
    @DisplayName("その人だけの所へ別のページを開くと、前のページを見終わり、次のページを見始める")
    void anotherPageInTheSamePlaceIsAnotherPage() {
        UIStateImpl page = page("own");
        page.show(alice, UiPlacement.SCREEN);
        tick();
        page.startOver();
        page.loadHtml("<b>next</b>");
        page.show(alice, UiPlacement.SCREEN);
        assertEquals(List.of("closed own null", "opened own"), tick()); // このページに n は無い
    }

    @Test
    @DisplayName("受け手が値を変えても tick は終わり、続きは次の tick に届く。1 つの失敗は残りを止めない")
    void aReactionIsHeardInTheNextTick() {
        UIStateImpl page = page("loop");
        int[] n = {0};
        reaction = () -> {
            page.set("n", ++n[0]);
            throw new IllegalStateException("a listener that fails");
        };
        page.set("a", 1);
        page.show(alice, UiPlacement.SCREEN);
        assertEquals(List.of("opened loop", "changed [a]"), tick());
        assertEquals(List.of("changed [n]"), tick());
        assertEquals(List.of("changed [n]"), tick());
    }

    @Test
    @DisplayName("1 つでも断れば操作を渡さない。停止の後に、前のワールドの知らせは残らない")
    void oneRefusalIsEnoughAndNothingOutlivesTheServer() {
        UIStateImpl page = page("ask");
        assertTrue(UiWatchers.allow(page, alice, "go", new CompoundTag()));
        allowed = false;
        assertFalse(UiWatchers.allow(page, alice, "go", new CompoundTag()));
        page.show(alice, UiPlacement.SCREEN);
        UIStateManager.clearAll();
        assertEquals(List.of(), tick());
    }
}
