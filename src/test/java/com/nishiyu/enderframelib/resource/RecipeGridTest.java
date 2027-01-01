package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** レシピの材料を升目に置く（EF14-1）。本物のレシピは {@code RecipeTextGameTest}。 */
class RecipeGridTest {
    private static List<String> row(RecipeGrid grid) { return grid.places().stream().map(place -> place.isEmpty() ? "." : place).toList(); }

    private static List<String> letters(String text) { return Stream.of(text.split("")).map(c -> c.equals("-") ? "" : c).toList(); }

    @Test
    @DisplayName("作業台は 3×3。形のあるレシピは左上へ寄せ、形の無いレシピは左上から詰める")
    void craftingIsThreeByThree() {
        assertEquals(List.of("a", "b", ".", "c", "d", ".", ".", ".", "."), row(RecipeGrid.crafting(letters("abcd"), 2)));
        assertEquals(List.of("a", ".", ".", "b", ".", ".", "c", ".", "."), row(RecipeGrid.crafting(letters("abc"), 1)));
        assertEquals(List.of("a", ".", "b", "c", "d", "e", ".", ".", "."), row(RecipeGrid.crafting(letters("a-bcde"), 3)));
        assertEquals(List.of("a", "b", "c", "d", ".", ".", ".", ".", "."), row(RecipeGrid.crafting(letters("abcd"), 0)));
    }

    @Test
    @DisplayName("3×3 より大きい作業台のレシピと、ほかの台の 1 列")
    void otherSizes() {
        RecipeGrid wide = RecipeGrid.crafting(letters("abcdefgh"), 4);
        assertEquals(List.of(4, 3, 12), List.of(wide.width(), wide.height(), wide.places().size()));
        assertEquals("e", wide.places().get(4));
        RecipeGrid smithing = RecipeGrid.row(letters("abc"));
        assertEquals(List.of(3, 1, List.of("a", "b", "c")), List.of(smithing.width(), smithing.height(), smithing.places()));
    }
}
