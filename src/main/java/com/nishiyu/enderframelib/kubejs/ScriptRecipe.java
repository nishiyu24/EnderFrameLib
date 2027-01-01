package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.RecipeText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/** スクリプトへ渡すレシピ（{@link RecipeText}）。スクリプトが {@code recipe.grid} と書けるように、表にする。 */
final class ScriptRecipe {
    private ScriptRecipe() {}

    /** {@code level} が無い（ワールドが無い）か、レシピが無ければ null。 */
    static @Nullable Map<String, Object> of(@Nullable Level level, ResourceLocation id) {
        RecipeText recipe = level != null ? RecipeText.of(level, id) : null;
        if (recipe == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", recipe.id().toString());
        out.put("type", recipe.type());
        out.put("width", recipe.width());
        out.put("height", recipe.height());
        out.put("grid", recipe.grid());
        out.put("inputs", recipe.inputs());
        out.put("shapeless", recipe.shapeless());
        out.put("result", recipe.result());
        out.put("station", recipe.station());
        out.put("time", recipe.time());
        out.put("experience", recipe.experience());
        return out;
    }
}
