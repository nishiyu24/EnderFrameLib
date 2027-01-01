package com.nishiyu.enderframelib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** アイテムのツールチップへ、どのページを出すか（EF8-7）。試験の JVM ではアイテムを作れない（レジストリ）ので、アイテムを見ない条件で登録する。 */
class ItemTooltipsTest {
    private final ItemTooltips tooltips = new ItemTooltips();

    private List<String> shown() { return tooltips.fitting(null).stream().map(TooltipPage::templateId).toList(); }

    @Test
    void allPagesWithinAreShownInTheirOrder() {
        tooltips.show("a", stack -> true, TooltipPage.within("t:a"));
        tooltips.show("no", stack -> false, TooltipPage.within("t:no"));
        tooltips.show("b", stack -> true, TooltipPage.within("t:b"));
        assertEquals(List.of("t:a", "t:b"), shown());
        tooltips.remove("a");
        assertEquals(List.of("t:b"), shown());
    }

    @Test
    void theLastWholePageWinsAndReplacesTheOthers() {
        tooltips.show("a", stack -> true, TooltipPage.whole("t:a"));
        tooltips.show("b", stack -> true, TooltipPage.whole("t:b"));
        tooltips.show("c", stack -> true, TooltipPage.within("t:c"));
        assertEquals(List.of("t:b"), shown());
        tooltips.show("a", stack -> true, TooltipPage.whole("t:new"));
        assertEquals(List.of("t:new"), shown(), "同じ id は置き換え、後に登録したものになる");
        tooltips.show("a", stack -> false, TooltipPage.whole("t:new"));
        assertEquals(List.of("t:b"), shown());
        tooltips.remove("a");
        tooltips.remove("b");
        assertEquals(List.of("t:c"), shown());
    }

    @Test
    @DisplayName("条件が例外を投げたページは、そのアイテムに出さない。ほかのページは出し、記録は 1 度だけ（EF1-18）")
    void aConditionThatFailsShowsNoPage() {
        Predicate<ItemStack> broken = stack -> { throw new IllegalStateException("broken condition"); };
        tooltips.show("broken", broken, TooltipPage.whole("t:broken"));
        tooltips.show("unlinked", stack -> { throw new NoSuchMethodError("built for another version"); }, TooltipPage.within("t:unlinked"));
        tooltips.show("good", stack -> true, TooltipPage.within("t:good"));
        List<String> logged = LoggedLines.during(() -> {
            for (int frame = 0; frame < 60; frame++) assertEquals(List.of("t:good"), shown());
        });
        assertEquals(2, logged.size(), () -> "条件ごとに 1 度だけ: " + logged);
        assertTrue(logged.getFirst().contains(broken.getClass().getName()), () -> "どの MOD のものかが分かる: " + logged);
    }

    @Test
    @DisplayName("値を作れなかったページは足さない（Minecraft のツールチップのまま）。ほかのページは足し、記録は 1 度だけ（EF1-18）")
    void aPageWhoseValuesFailIsNotAdded() {
        Object unprintable = new Object() {
            @Override public String toString() { throw new IllegalStateException("broken value"); }
        };
        TooltipPage broken = TooltipPage.within("t:broken").withValues(stack -> { throw new IllegalStateException("broken values"); });
        List<TooltipPage> fitting = List.of(broken, TooltipPage.within("t:unprintable").withValues(stack -> Map.of("a", unprintable)),
                TooltipPage.within("t:good").withValues(stack -> Map.of("a", 1)));
        List<String> logged = LoggedLines.during(() -> {
            for (int frame = 0; frame < 60; frame++) {
                // 試験の JVM には無いアイテムの登録簿を除いて、TipContent#of と同じ
                List<TipContent> made = ItemTooltips.contents(fitting, page -> new TipContent(page, null, TipContent.values("a:b", "a:b", 1, List.of(), page.values().apply(null)), List.of()));
                assertEquals(List.of("t:good"), made.stream().map(content -> content.page().templateId()).toList());
                assertEquals("1", made.getFirst().values().get("a"));
            }
        });
        assertEquals(2, logged.size(), () -> "ページごとに 1 度だけ: " + logged);
        assertTrue(logged.getFirst().contains("t:broken"), () -> "どのページのものかが分かる: " + logged);
    }
}
