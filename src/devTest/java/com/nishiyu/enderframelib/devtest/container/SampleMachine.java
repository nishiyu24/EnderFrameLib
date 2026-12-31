package com.nishiyu.enderframelib.devtest.container;

import com.mojang.brigadier.Command;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの状態（{@link UIState}）とテンプレートで動く機械のサンプル（EF2-1。開発の起動だけにあり、配布 JAR に入らない）。命令
 * {@code /efdev machine} で開く。開いている間、サーバーが {@code count} を 0.5 秒ごとに増やし、ページのボタンが {@code pressed} を増やすので、
 * JEI のレシピなど別の画面から戻った後も値とボタンが生きているかを見られる。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
public final class SampleMachine {
    public static final String TEMPLATE = EnderFrameLib.MODID + ":devtest_machine";
    /** 1 つだけの機械（全員で分け合う）。 */
    public static final String INSTANCE = "devtest_machine";
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest_machine");
    private static final MenuType<Menu> MENU = new MenuType<>((id, inventory) -> new Menu(id, null), FeatureFlags.VANILLA_SET);

    private SampleMachine() {}

    /** 機械の状態（サーバー）。 */
    public static UIState state() {
        return EnderFrameAPI.get().stateOf(TEMPLATE, INSTANCE);
    }

    public static void open(ServerPlayer player) {
        UIState state = state();
        state.onAction("press", (by, data) -> state.set("pressed", state.getInt("pressed", 0) + 1));
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new Menu(id, state), Component.literal("EnderFrame machine sample")));
        EnderFrameAPI.get().open(player, Ui.template(TEMPLATE).instance(INSTANCE));
    }

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdev").then(Commands.literal("machine").executes(ctx -> {
            open(ctx.getSource().getPlayerOrException());
            return Command.SINGLE_SUCCESS;
        })));
    }

    @EventBusSubscriber(modid = EnderFrameLib.MODID)
    static final class Registration {
        private Registration() {}

        @SubscribeEvent
        static void onRegister(RegisterEvent event) {
            event.register(Registries.MENU, helper -> helper.register(ID, MENU));
        }
    }

    @EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
    static final class Client {
        private Client() {}

        @SubscribeEvent
        static void onRegisterScreens(RegisterMenuScreensEvent event) {
            event.<Menu, MachineScreen>register(MENU, MachineScreen::new);
        }
    }

    /** 枠の無いメニュー。サーバーでは開いている間だけ機械を動かす。 */
    static final class Menu extends AbstractContainerMenu {
        private final @Nullable UIState state;
        private int ticks;

        Menu(int id, @Nullable UIState state) {
            super(MENU, id);
            this.state = state;
        }

        @Override
        public void broadcastChanges() {
            super.broadcastChanges();
            if (state != null && ++ticks % 10 == 0) state.set("count", state.getInt("count", 0) + 1);
        }

        @Override
        public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(@NotNull Player player) {
            return true;
        }
    }

    /** 機械の画面。 */
    public static final class MachineScreen extends AbstractEnderContainerScreen<Menu> {
        /** {@code count} の見張りが動いたスレッド（実機のスクリプトが見る。EF8-5）。 */
        public final Set<String> watchedOn = ConcurrentHashMap.newKeySet();

        MachineScreen(Menu menu, Inventory inventory, Component title) {
            super(menu, inventory, title, TEMPLATE, INSTANCE, 176, 150);
        }

        @Override
        protected void registerWebActions() {
            state().watch("count", value -> watchedOn.add(Thread.currentThread().getName()));
        }
    }
}
