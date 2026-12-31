package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.loader.Registration;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** 起動の間に 1 度だけする登録の、クライアントだけの分。 */
public final class ClientRegistration {
    /** ブロックのレンダラーを足す口。 */
    public interface BlockRenderers {
        <T extends BlockEntity> void add(BlockEntityType<? extends T> type, BlockEntityRendererProvider<T> renderer);
    }

    private final IEventBus bus;

    public ClientRegistration(Registration mod) { bus = mod.bus(); }

    /** この MOD の起動の知らせ（{@code loader} の中だけで使う）。 */
    IEventBus bus() { return bus; }

    /** 遊んでいる間に使うキー。初めは割り当てない（ほかの MOD とキーを取り合わない）。 */
    public KeyMapping unboundKey(String name) {
        return registered(new KeyMapping(name, KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.enderframelib"));
    }

    /** 画面の上でも使うキー。{@code code} は初めの割り当て（{@code InputConstants.KEY_…}）で、プレイヤーが替えられる。 */
    public KeyMapping key(String name, int code) {
        return registered(new KeyMapping(name, KeyConflictContext.UNIVERSAL, InputConstants.Type.KEYSYM, code, "key.categories.enderframelib"));
    }

    private KeyMapping registered(KeyMapping key) {
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(key));
        return key;
    }

    /** 資源パックを読んだ・読み直した後。 */
    public void resourcesLoaded(ResourceLocation id, Runnable run) {
        ResourceManagerReloadListener listener = resources -> run.run();
        bus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(listener));
    }

    /** Minecraft が音の装置を開いた・開き直した後（起動・F3+T・出力先が替わったとき。描画のスレッド）。 */
    public void soundDeviceOpened(Runnable run) { bus.addListener((SoundEngineLoadEvent event) -> run.run()); }

    /** Minecraft がブロックのレンダラーを集める。 */
    public void blockRenderers(Consumer<BlockRenderers> fill) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> fill.accept(event::registerBlockEntityRenderer));
    }

    /** メニューの型 {@code type} の画面。 */
    public <M extends AbstractContainerMenu, S extends AbstractContainerScreen<M>> void menuScreen(MenuType<M> type, MenuScreens.ScreenConstructor<M, S> screen) {
        bus.addListener((RegisterMenuScreensEvent event) -> event.register(type, screen));
    }

    /** ツールチップの中身 {@code type} を描く部品。 */
    public <T extends TooltipComponent> void tooltipPart(Class<T> type, Function<? super T, ? extends ClientTooltipComponent> part) {
        bus.addListener((RegisterClientTooltipComponentFactoriesEvent event) -> event.register(type, part));
    }

    /**
     * MOD の一覧から開く、設定の画面。どの MOD の分でもよい。
     *
     * @param open 前の画面を受け、設定の画面を返す
     * @throws IllegalArgumentException その ID の MOD が無い
     */
    public static void settingsScreen(String modId, UnaryOperator<Screen> open) {
        ModList.get().getModContainerById(modId).orElseThrow(() -> new IllegalArgumentException("There is no mod with the id '" + modId + "'"))
                .registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> open.apply(parent));
    }
}
