package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.api.client.Surfaces;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * アイテムの面に映すセッションの探し方と条件（EF8-4・EF1-17）。公開の口 {@link Surfaces} から足し、外すと元へ戻る。
 * 試験の JVM ではアイテムを作れない（レジストリ）ので、アイテムは空のもので、アイテムのデータは {@code custom_data} の中身だけで見る。
 */
class ItemSessionsTest {
    private static final ItemStack STACK = ItemStack.EMPTY;

    @Test
    void theFirstFinderThatKnowsTheItemAnswers() {
        // 以前は欄が 1 つで、後から差し替えた MOD が前の MOD のアイテムを映らなくした
        Function<ItemStack, String> unknown = stack -> null, first = stack -> "mod_a:1", second = stack -> "mod_b:1";
        Surfaces.addItemSessionFinder(unknown);
        Surfaces.addItemSessionFinder(first);
        Surfaces.addItemSessionFinder(second);
        try {
            assertEquals("mod_a:1", ItemSessions.sessionOf(STACK), "知らない探し方は飛ばし、足した順に聞く");
            Surfaces.removeItemSessionFinder(first);
            assertEquals("mod_b:1", ItemSessions.sessionOf(STACK), "1 つを外しても、ほかの MOD のものは残る");
        } finally {
            Surfaces.removeItemSessionFinder(unknown);
            Surfaces.removeItemSessionFinder(first);
            Surfaces.removeItemSessionFinder(second);
        }
    }

    @Test
    void anItemIsShownWhileEveryConditionHolds() {
        Predicate<ItemStack> yes = stack -> true, no = stack -> false;
        Surfaces.addItemCondition(yes);
        Surfaces.addItemCondition(no);
        try {
            assertFalse(ItemSessions.conditionsHold(STACK));
            Surfaces.removeItemCondition(no);
            assertTrue(ItemSessions.conditionsHold(STACK));
        } finally {
            Surfaces.removeItemCondition(yes);
            Surfaces.removeItemCondition(no);
        }
    }

    /** {@code custom_data} に {@code write} が書いたアイテムが映すページ。 */
    private static String shownBy(Consumer<CompoundTag> write) {
        CompoundTag data = new CompoundTag();
        write.accept(data);
        return ItemSessions.sessionIn(data);
    }

    @Test
    @DisplayName("アイテムのデータから読むのは SessionId だけ。どんな形のデータでも例外にならない（EF1-17）")
    void onlyTheSessionIdIsReadFromTheData() {
        assertEquals("mymod:page", shownBy(tag -> tag.putString("SessionId", "mymod:page")));
        assertNull(shownBy(tag -> {
            tag.putString("IPAddress", "x");
            tag.putString("NetworkId", "y"); // UUID の形でない
        }));
        assertNull(shownBy(tag -> tag.putString("IPAddress", "10.0.0.5")), "手引きに無い鍵で、ページを決めない");
        assertNull(shownBy(tag -> tag.putInt("SessionId", 1)), "文字列でない");
        assertNull(shownBy(tag -> tag.putString("SessionId", "")));
        assertNull(shownBy(tag -> {}));
    }

    @Test
    @DisplayName("探し方が例外を投げても、そのアイテムを知らないものとして次に聞き、記録は 1 度だけ（EF1-17）")
    void aFinderThatFailsDoesNotKnowTheItem() {
        Function<ItemStack, String> broken = stack -> { throw new IllegalStateException("broken finder"); };
        Function<ItemStack, String> unlinked = stack -> { throw new NoSuchMethodError("built for another version"); };
        Function<ItemStack, String> good = stack -> "mod_b:1";
        Surfaces.addItemSessionFinder(broken);
        Surfaces.addItemSessionFinder(unlinked);
        try {
            List<String> logged = LoggedLines.during(() -> {
                for (int frame = 0; frame < 60; frame++) assertNull(ItemSessions.sessionOf(STACK));
                Surfaces.addItemSessionFinder(good);
                assertEquals("mod_b:1", ItemSessions.sessionOf(STACK), "ほかの MOD の探し方には聞く");
            });
            assertEquals(2, logged.size(), "探し方ごとに 1 度だけ: " + logged);
            assertTrue(logged.getFirst().contains(broken.getClass().getName()), "どの MOD のものかが分かる: " + logged);
        } finally {
            Surfaces.removeItemSessionFinder(broken);
            Surfaces.removeItemSessionFinder(unlinked);
            Surfaces.removeItemSessionFinder(good);
        }
        assertNull(ItemSessions.sessionOf(STACK), "外せる");
    }

    @Test
    @DisplayName("条件が例外を投げたら、真でないので映さない。記録は 1 度だけ（EF1-17）")
    void aConditionThatFailsDoesNotHold() {
        Predicate<ItemStack> broken = stack -> { throw new IllegalStateException("broken condition"); };
        Surfaces.addItemCondition(broken);
        try {
            List<String> logged = LoggedLines.during(() -> {
                for (int frame = 0; frame < 60; frame++) assertFalse(ItemSessions.conditionsHold(STACK));
            });
            assertEquals(1, logged.size(), () -> "1 度だけ: " + logged);
            assertTrue(logged.getFirst().contains(broken.getClass().getName()), "どの MOD のものかが分かる: " + logged);
        } finally {
            Surfaces.removeItemCondition(broken);
        }
        assertTrue(ItemSessions.conditionsHold(STACK), "外せる");
    }
}
