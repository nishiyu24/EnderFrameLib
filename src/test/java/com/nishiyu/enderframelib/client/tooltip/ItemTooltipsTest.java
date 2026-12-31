package com.nishiyu.enderframelib.client.tooltip;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.api.client.TooltipPage;
import java.util.List;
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
}
