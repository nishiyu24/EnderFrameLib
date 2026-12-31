package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.client.Surfaces;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.function.Function;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * アイテムの面に映すセッションの探し方と条件（EF8-4）。公開の口 {@link Surfaces} から足し、外すと元へ戻る。
 * 試験の JVM ではアイテムを作れない（レジストリ）ので、空のアイテムで順だけを見る。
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
}
