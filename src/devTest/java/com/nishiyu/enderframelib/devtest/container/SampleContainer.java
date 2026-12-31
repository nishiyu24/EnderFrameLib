package com.nishiyu.enderframelib.devtest.container;

import com.mojang.brigadier.Command;
import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * コンテナとゴーストのアイテムのサンプル（M6f-7H-7。開発の起動だけにあり、配布 JAR に入らない。{@code build.gradle} の {@code devTest}）。
 * 命令 {@code /efdev container} で、ページ（{@code assets/enderframelib/devtest/container_sample.html}）で枠を並べたコンテナの画面
 * （{@link SampleContainerScreen}。MOD の {@code AbstractEnderContainerScreen}）を開く。
 *
 * <p>確かめること: アイテムの描画・クリックとドラッグと Shift＋クリックでの移動（サーバーのログ {@code [efl_sample] box …}）・
 * レシピビューア（JEI。{@code -PefJei} で開発の起動に載る）からのゴーストのアイテムの落とし込みと重ね描き・ページのアイテムの上での
 * レシピの表示（R/U）・ページの入力欄への IME の入力。手順は {@code docs/TEST_SPEC_CONTAINER_IME.html}。</p>
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
public final class SampleContainer {
    /** メニューの種類の名前。 */
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest_container");
    /** メニューの種類（登録は下の {@link Registration}）。 */
    public static final MenuType<SampleMenu> MENU = new MenuType<>(SampleMenu::new, FeatureFlags.VANILLA_SET);

    private SampleContainer() {}

    /** 試験用の命令 {@code /efdev container}（開発の起動だけ）。 */
    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdev").then(Commands.literal("container").executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            open(player);
            return Command.SINGLE_SUCCESS;
        })));
    }

    /** {@code player} にサンプルの画面を開く。 */
    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> SampleMenu.server(id, inventory), Component.literal("EnderFrame container sample")));
    }

    /** メニューの種類を登録する（MOD のバス。NeoForge が出来事の種類からバスを選ぶ）。 */
    @EventBusSubscriber(modid = EnderFrameLib.MODID)
    static final class Registration {
        private Registration() {}

        @SubscribeEvent
        static void onRegister(RegisterEvent event) {
            event.register(Registries.MENU, helper -> helper.register(ID, MENU));
        }
    }
}
