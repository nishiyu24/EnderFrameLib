package com.nishiyu.enderframelib.loader;

import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** 起動の間に 1 度だけする登録（クライアントとサーバーの両方の分。クライアントだけの分は {@code loader.client.ClientRegistration}）。 */
public final class Registration {
    private final IEventBus bus;
    private final ModContainer mod;

    public Registration(IEventBus bus, ModContainer mod) {
        this.bus = bus;
        this.mod = mod;
    }

    /** この MOD の起動の知らせ（{@code loader} の中だけで使う）。 */
    public IEventBus bus() { return bus; }

    /** {@code registry} に足すもの。{@code fill} は、Minecraft がそれを受け付ける間に 1 度呼ばれ、ID と物を渡す。 */
    public <T> void entries(ResourceKey<? extends Registry<T>> registry, Consumer<BiConsumer<ResourceLocation, T>> fill) {
        bus.addListener(RegisterEvent.class, event -> event.register(registry, helper -> fill.accept(helper::register)));
    }

    /** コマンドの引数の型（クライアントも同じ型を持つ）。 */
    public <A extends ArgumentType<?>> void argumentType(ResourceLocation id, Class<A> type, ArgumentTypeInfo<A, ?> info) {
        entries(Registries.COMMAND_ARGUMENT_TYPE, add -> add.accept(id, ArgumentTypeInfos.registerByClass(type, info)));
    }

    /** メニューの型。 */
    public void menuType(ResourceLocation id, MenuType<?> type) { entries(Registries.MENU, add -> add.accept(id, type)); }

    /** クリエイティブタブ。 */
    public void creativeTab(ResourceLocation id, Component title, Supplier<ItemStack> icon, CreativeModeTab.DisplayItemsGenerator items) {
        entries(Registries.CREATIVE_MODE_TAB, add -> add.accept(id, CreativeModeTab.builder().title(title).icon(icon).displayItems(items).build()));
    }

    /** パケットの受け手。 */
    public void channels(Consumer<Channels> fill) {
        bus.addListener((RegisterPayloadHandlersEvent event) ->
                fill.accept(new Channels(event, mod.getModId(), mod.getModInfo().getVersion().toString())));
    }

    /**
     * サーバーの設定ファイル。
     *
     * @param read     値が替わった（読んだ・書き直された・サーバーが止まって既定に戻った）
     * @param reloaded サーバーが動いている間にファイルが書き直された（{@code read} の後。どのスレッドから呼ばれるかは決まっていない）
     */
    public void serverSettings(SettingsFile file, Consumer<SettingsFile.Values> read, Runnable reloaded) {
        mod.registerConfig(ModConfig.Type.SERVER, file.spec(), file.name()); // 名前を任せると、26.3 では別の名前になり、運営が書いた値を読まない
        bus.addListener(ModConfigEvent.class, event -> {
            if (event.getConfig().getSpec() != file.spec()) return;
            ILoadedConfig loaded = event.getConfig().getLoadedConfig();
            read.accept(new SettingsFile.Values(loaded != null ? loaded.config() : null));
            if (event instanceof ModConfigEvent.Reloading) reloaded.run();
        });
    }
}
