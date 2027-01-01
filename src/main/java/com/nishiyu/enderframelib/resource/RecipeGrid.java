package com.nishiyu.enderframelib.resource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** レシピの材料を置く升目（EF14-1）。空いている升は空の文字。 */
record RecipeGrid(int width, int height, List<String> places) {
    private static final int SIDE = 3;

    /** 作業台（3×3。もっと大きいレシピは、その大きさ）。形のあるレシピ（横 {@code width}）は左上へ寄せ、形の無いレシピ（0）は左上から詰める。 */
    static RecipeGrid crafting(List<String> inputs, int width) {
        int across = Math.max(SIDE, width), each = width > 0 ? width : across, rows = (inputs.size() + each - 1) / each;
        List<String> places = new ArrayList<>(Collections.nCopies(across * Math.max(SIDE, rows), ""));
        for (int i = 0; i < inputs.size(); i++) places.set(i / each * across + i % each, inputs.get(i));
        return new RecipeGrid(across, places.size() / across, places);
    }

    /** ほかの台は、横 1 列。 */
    static RecipeGrid row(List<String> inputs) { return new RecipeGrid(inputs.size(), 1, inputs); }
}
