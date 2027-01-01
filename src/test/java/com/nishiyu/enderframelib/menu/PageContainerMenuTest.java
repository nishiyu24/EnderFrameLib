package com.nishiyu.enderframelib.menu;

import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** アイテムの枠のあるページのメニューが、ほかの MOD の関数の失敗で、サーバーの tick を止めないこと（EF1-18）。アイテムの動きは {@code PageMenuGameTest}。 */
class PageContainerMenuTest {
    private final ServerPlayer player = TestServerPlayerHelper.createMockPlayer("Alice");
    private final Map<String, Object> values = new HashMap<>();

    private PageContainerMenu open(String id, PageMenu menu) {
        return PageContainerMenu.onServer(1, new Inventory(player), menu.withoutInventory(), new MenuPage() {
            @Override public String id() { return id; }
            @Override public boolean zoomable() { return false; }
            @Override public void value(String key, @Nullable Object value) { values.put(key, value); }
            @Override public boolean isValidFor(ServerPlayer by) { return true; }
            @Override public void closed(ServerPlayer by) {}
        }, 100, 100);
    }

    @Test
    @DisplayName("validWhile が例外を投げたら、真でないので閉じる。ほかのメニューは開いたまま。記録はメニューごとに 1 度だけ（EF1-18）")
    void aConditionThatFailsClosesItsMenuOnly() {
        PageContainerMenu broken = open("mymod:broken", PageMenu.create().validWhile(by -> { throw new IllegalStateException("broken condition"); }));
        PageContainerMenu unlinked = open("mymod:unlinked", PageMenu.create().validWhile(by -> { throw new NoSuchMethodError("built for another version"); }));
        PageContainerMenu good = open("mymod:good", PageMenu.create().validWhile(by -> true));
        List<String> logged = LoggedLines.during(() -> {
            for (int tick = 0; tick < 3; tick++) {
                assertFalse(broken.stillValid(player));
                assertFalse(unlinked.stillValid(player));
                assertTrue(good.stillValid(player));
            }
        });
        assertEquals(2, logged.size(), () -> "メニューごとに 1 度だけ: " + logged);
        assertTrue(logged.getFirst().contains("mymod:broken"), () -> "どのページのものかが分かる: " + logged);
    }

    @Test
    @DisplayName("別の版のために組んだ MOD の値が、つながらない（LinkageError）ときも、ほかの値は読む（EF1-18）")
    void aValueThatCannotBeLinkedDoesNotStopTheOthers() {
        PageMenu menu = PageMenu.create().value("broken", () -> { throw new NoSuchMethodError("built for another version"); }).value("progress", () -> 3);
        List<String> logged = LoggedLines.during(() -> open("mymod:values", menu).broadcastChanges());
        assertEquals(Map.of("progress", 3), values);
        assertEquals(1, logged.size(), () -> "1 度だけ: " + logged);
    }
}
