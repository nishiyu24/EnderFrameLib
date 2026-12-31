package com.nishiyu.enderframelib.devtest.jei;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.devtest.compat.CompatCheck;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

/**
 * JEI との連携（{@code client.jei}）を実機で確かめるための口（開発の起動だけ。JEI は {@code -PefJei} を付けた起動にだけ載る）: 動いている JEI を
 * スクリプトへ渡し、MOD の作者が自分でも登録した形（{@link AuthorHandlers}）を作る。JEI が無ければこのクラスは読まれない。
 */
@JeiPlugin
public final class DevTestJeiPlugin implements IModPlugin {
    /** 動いている JEI（無ければ null）。 */
    public static volatile IJeiRuntime runtime;
    /** サンプルの画面に、MOD の作者が自分で書いた連携も出す（ドロップ先は {@code filter-2} の所、アイテムは {@code lookup} の所のエメラルド）。 */
    public static volatile boolean author;
    /** 作者のドロップ先が受けたアイテム。 */
    public static volatile Object dropped;
    static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest");

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        AuthorHandlers.register(registration);
    }

    /** 実機の確認（{@link CompatCheck}）に、レシピの画面を開く口を渡す。 */
    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        CompatCheck.recipes = () -> jei.getRecipesGui().show(jei.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, new ItemStack(Items.DIAMOND_PICKAXE)));
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        CompatCheck.recipes = null;
    }
}
