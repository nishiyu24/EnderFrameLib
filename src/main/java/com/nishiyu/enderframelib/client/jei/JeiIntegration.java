package com.nishiyu.enderframelib.client.jei;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.client.boot.ClientSupportImpl;
import com.nishiyu.enderframelib.client.gui.ViewerAnswers;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import com.nishiyu.enderframelib.loader.jei.JeiFluid;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * レシピビューア JEI との連携（EF6-5）。ページを出す画面の全てに効き、使う MOD は何も書かなくてよい: ページの範囲を JEI の一覧が避け、ページのアイテムから
 * レシピを引け、一覧のアイテムをページへ落とせる（ページの欄に打つ字は {@link com.nishiyu.enderframelib.client.gui.PageTyping}）。
 *
 * <p>このパッケージは JEI がある起動でだけ読まれる（JEI が {@link JeiPlugin} を探して作る）ので、ほかのパッケージから名指さない
 * （{@code ModJarPackagingTest} が配布 JAR で見張る）。JEI の API は、支える最も古い版（{@code jei_api_version}）でコンパイルする。</p>
 *
 * <p>MOD の作者が自分の画面のために JEI へ登録したものが先: ページのアイテムは最後に聞かれる口で答え（{@link PageIngredients}）、ゴーストのドロップ先は
 * 重なるものを出さない（{@link PageGhostTargets}）。範囲は、JEI が全ての登録を合わせて避ける。</p>
 */
@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "pages");

    private final PageGhostTargets ghosts = new PageGhostTargets();
    private @Nullable Runnable stopKeys;

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"}) // 型引数を持つ画面の型は Class<AbstractEnderContainerScreen<?>> で書けない
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGlobalGuiHandler(new PageIngredients());
        registration.addGhostIngredientHandler((Class) AbstractEnderContainerScreen.class, (IGhostIngredientHandler) ghosts);
    }

    @Override
    public void onRuntimeAvailable(@NotNull IJeiRuntime jei) {
        onRuntimeUnavailable();
        ghosts.screens(jei.getScreenHelper());
        stopKeys = new ClientEvents().screenKeyFirst(press -> !(press.screen() instanceof AbstractContainerScreen<?>) && lookUp(jei, press));
        ClientSupportImpl.viewers().set("jei", stack -> jei.getRecipesGui().show(jei.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack)));
    }

    @Override
    public void onRuntimeUnavailable() {
        ghosts.screens(null);
        if (stopKeys != null) stopKeys.run();
        stopKeys = null;
        ClientSupportImpl.viewers().remove("jei");
    }

    /**
     * コンテナの無い画面（サーバーが開いたページなど）で、ポインターの下のアイテムからレシピを開く。JEI のキーは、JEI が横に一覧を出す画面でしか
     * 効かず、ページをその仲間に入れると、どのページの横にも一覧が出る。
     */
    static boolean lookUp(IJeiRuntime jei, KeyPress press) {
        InputConstants.Key key = press.key();
        List<RecipeIngredientRole> roles = jei.getKeyMappings().getShowRecipe().isActiveAndMatches(key) ? List.of(RecipeIngredientRole.OUTPUT)
                : jei.getKeyMappings().getShowUses().isActiveAndMatches(key) ? List.of(RecipeIngredientRole.INPUT, RecipeIngredientRole.CATALYST) : List.of();
        if (roles.isEmpty()) return false;
        Object found = ViewerAnswers.underMouse(press.screen());
        List<IFocus<?>> focuses = new ArrayList<>();
        for (RecipeIngredientRole role : roles) {
            if (found instanceof ItemStack stack) focuses.add(jei.getJeiHelpers().getFocusFactory().createFocus(role, VanillaTypes.ITEM_STACK, stack));
            if (found instanceof FluidAmount fluid) focuses.add(focus(jei, role, JeiFluid.of(fluid)));
        }
        if (focuses.isEmpty()) return false;
        jei.getRecipesGui().show(focuses);
        return true;
    }

    private static <F> IFocus<F> focus(IJeiRuntime jei, RecipeIngredientRole role, JeiFluid<F> fluid) {
        return jei.getJeiHelpers().getFocusFactory().createFocus(role, fluid.type(), fluid.fluid());
    }
}
