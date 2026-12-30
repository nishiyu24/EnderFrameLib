package com.nishiyu.enderframelib.client.jei;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.gui.PageParts;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * レシピビューア JEI との連携（EF6-5）。頁を出す画面の全てに効き、使う MOD は何も書かなくてよい: 頁の範囲を JEI の一覧が避け、頁の品物から
 * レシピを引け、一覧の品物を頁へ落とせ、頁の欄に打つ字を JEI に取られない。
 *
 * <p>このパッケージは JEI がある起動でだけ読まれる（JEI が {@link JeiPlugin} を探して作る）ので、ほかのパッケージから名指さない
 * （{@code ModJarPackagingTest} が配布 JAR で見張る）。JEI の API は、支える最も古い版（{@code jei_api_version}）でコンパイルする。</p>
 *
 * <p>MOD の作者が自分の画面のために JEI へ登録したものが先: 頁の品物は最後に聞かれる口で答え（{@link PageIngredients}）、ゴーストの的は
 * 重なるものを出さない（{@link PageGhostTargets}）。範囲は、JEI が全ての登録を合わせて避ける。</p>
 */
@JeiPlugin
public final class JeiIntegration implements IModPlugin {
    private static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "pages");

    private final PageGhostTargets ghosts = new PageGhostTargets();
    private @Nullable Consumer<ScreenEvent.KeyPressed.Pre> keys;

    @Override
    public @NotNull ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"}) // 型引数を持つ画面の型は Class<AbstractEnderContainerScreen<?>> で書けない
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGenericGuiContainerHandler(AbstractEnderContainerScreen.class, new PageAreas());
        registration.addGlobalGuiHandler(new PageIngredients());
        registration.addGhostIngredientHandler((Class) AbstractEnderContainerScreen.class, (IGhostIngredientHandler) ghosts);
    }

    @Override
    public void onRuntimeAvailable(@NotNull IJeiRuntime jei) {
        onRuntimeUnavailable();
        ghosts.screens(jei.getScreenHelper());
        keys = event -> keyPressed(jei, event);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ScreenEvent.KeyPressed.Pre.class, keys);
    }

    @Override
    public void onRuntimeUnavailable() {
        ghosts.screens(null);
        if (keys != null) NeoForge.EVENT_BUS.unregister(keys);
        keys = null;
    }

    /** 頁を出す画面のキーを、JEI より先に見る。 */
    static void keyPressed(IJeiRuntime jei, ScreenEvent.KeyPressed.Pre event) {
        Screen screen = event.getScreen();
        EnderScreen page = screen instanceof EnderScreen whole ? whole : PageParts.focused(screen);
        if (page != null && page.support().editing()) {
            if (page != screen && event.getKeyCode() == InputConstants.KEY_ESCAPE) return; // 部品の頁の Esc は PageParts が先に受ける
            // JEI は Minecraft の欄（EditBox）しか欄と見ないので、品物の上にポインターがあると、頁の欄に打った「r」でレシピを開く。
            // キーを先に頁へ渡す。JEI の検索の欄を編集している間は、JEI に任せる
            if (jei.getIngredientListOverlay().hasKeyboardFocus()) return;
            screen.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
            event.setCanceled(true);
        } else if (!(screen instanceof AbstractContainerScreen<?>)) {
            ScreenSupport under = under(screen);
            if (under != null && lookUp(jei, under, InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) event.setCanceled(true);
        }
    }

    /** ポインターの下の頁（無ければ null）。 */
    private static @Nullable ScreenSupport under(Screen screen) {
        if (screen instanceof EnderScreen whole) return whole.support();
        for (EnderPageWidget part : PageParts.on(screen)) {
            double[] mouse = part.support().mouse();
            if (mouse[0] >= 0 && mouse[1] >= 0 && mouse[0] < part.getWidth() && mouse[1] < part.getHeight()) return part.support();
        }
        return null;
    }

    /**
     * コンテナの無い画面（サーバーが開いた頁など）で、ポインターの下の品物からレシピを開く。JEI のキーは、JEI が横に一覧を出す画面でしか
     * 効かず、頁をその仲間に入れると、どの頁の横にも一覧が出る。
     */
    private static boolean lookUp(IJeiRuntime jei, ScreenSupport page, InputConstants.Key key) {
        List<RecipeIngredientRole> roles = jei.getKeyMappings().getShowRecipe().isActiveAndMatches(key) ? List.of(RecipeIngredientRole.OUTPUT)
                : jei.getKeyMappings().getShowUses().isActiveAndMatches(key) ? List.of(RecipeIngredientRole.INPUT, RecipeIngredientRole.CATALYST) : List.of();
        if (roles.isEmpty()) return false;
        double[] mouse = page.mouse();
        Object found = page.ingredientAt(mouse[0], mouse[1]);
        List<IFocus<?>> focuses = new ArrayList<>();
        for (RecipeIngredientRole role : roles) {
            if (found instanceof ItemStack stack && !stack.isEmpty()) focuses.add(jei.getJeiHelpers().getFocusFactory().createFocus(role, VanillaTypes.ITEM_STACK, stack));
            if (found instanceof FluidStack fluid && !fluid.isEmpty()) focuses.add(jei.getJeiHelpers().getFocusFactory().createFocus(role, NeoForgeTypes.FLUID_STACK, fluid));
        }
        if (focuses.isEmpty()) return false;
        jei.getRecipesGui().show(focuses);
        return true;
    }

    /** JEI の一覧を置かない所（頁の {@code aside}・{@code dialog[open]}・{@code data-jei-exclude} ほか）。 */
    static final class PageAreas implements IGuiContainerHandler<AbstractEnderContainerScreen<?>> {
        @Override
        public @NotNull List<Rect2i> getGuiExtraAreas(@NotNull AbstractEnderContainerScreen<?> screen) {
            return screen.getWebExclusionZones();
        }
    }
}
