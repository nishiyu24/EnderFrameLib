package com.nishiyu.enderframelib.devtest.jei;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.gui.AbstractEnderContainerScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * レシピビューア JEI との連携の見本（M6f-7H-7。開発の起動だけ。JEI は {@code -PefJei} を付けた起動にだけ載る）。MOD の全ての
 * コンテナ画面（{@code AbstractEnderContainerScreen} を継ぐもの）に、頁の除外領域・ポインターの下の品物（{@link WebScreenContainerHandler}）と
 * ゴーストの品物の的（{@link WebScreenGhostHandler}）を結ぶ。JEI が無ければこのクラスは読まれない（JEI が {@link JeiPlugin} を探して作る）。
 *
 * <p>配布する MOD は JEI に依存しない。連携を配布物に入れるかは決めていない（計画書 PUBLIC_API_DESIGN の 7H-7 の記録）。</p>
 */
@JeiPlugin
public final class DevTestJeiPlugin implements IModPlugin {
    static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest_web_screens");

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"}) // 型引数を持つ画面の型は Class<AbstractEnderContainerScreen<?>> で書けない
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGenericGuiContainerHandler(AbstractEnderContainerScreen.class, new WebScreenContainerHandler());
        registration.addGhostIngredientHandler((Class) AbstractEnderContainerScreen.class, (IGhostIngredientHandler) new WebScreenGhostHandler());
    }
}
