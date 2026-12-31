package com.nishiyu.enderframelib.devtest.container;

import com.mojang.brigadier.Command;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 機械のサンプル（EF11-3。開発の起動だけにあり、配布 JAR に入らない）。メニューの型も画面の型も登録も書かず、ページ（{@code devtest_crusher.html}）と
 * {@link PageMenu} だけで作る。命令 {@code /efdev crusher} で開く。石炭で動き、丸石を砂利にする。誰が開いても同じ 1 つの機械。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
public final class SampleCrusher {
    public static final SampleCrusher ONE = new SampleCrusher();
    /** 1 つ砕くのに要る tick。 */
    private static final int TIME = 40;

    public final SimpleContainer items = new SimpleContainer(3);
    private int fuel, progress, crushed;

    private SampleCrusher() {}

    public @Nullable UIState open(ServerPlayer player) {
        UIState page = EnderFrameAPI.get().open(player, Ui.template(EnderFrameLib.MODID + ":devtest_crusher").instance("devtest_crusher"), PageMenu.create()
                .slot(items, 0, slot -> slot.accepts(Ingredient.of(Items.COAL, Items.CHARCOAL)))
                .slot(items, 1, slot -> slot.accepts(Ingredient.of(Items.COBBLESTONE)))
                .slot(items, 2, slot -> slot.takeOnly())
                .value("progress", () -> progress * 100 / TIME)
                .value("crushed", () -> crushed));
        return page == null ? null : page.onAction("reset", (by, data) -> crushed = 0);
    }

    private void tick() {
        ItemStack out = items.getItem(2);
        boolean ready = !items.getItem(1).isEmpty() && out.getCount() < 64;
        if (fuel == 0 && ready && !items.getItem(0).isEmpty()) {
            items.removeItem(0, 1);
            fuel = 8 * TIME;
        }
        if (fuel > 0) fuel--;
        progress = ready && fuel > 0 ? progress + 1 : 0;
        if (progress < TIME) return;
        progress = 0;
        crushed++;
        items.removeItem(1, 1);
        items.setItem(2, new ItemStack(Items.GRAVEL, out.getCount() + 1));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) { ONE.tick(); }

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdev").then(Commands.literal("crusher").executes(ctx -> {
            ONE.open(ctx.getSource().getPlayerOrException());
            return Command.SINGLE_SUCCESS;
        })));
    }
}
