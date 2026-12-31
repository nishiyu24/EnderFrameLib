package com.nishiyu.enderframelib.loader.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * ゲームの間に起きることの、クライアントの側の知らせ。全て Minecraft のスレッドで呼ぶ。状態を持たないので、要る所で作ってよい。
 *
 * <p>真偽を返す受け手は、真なら「こちらで受けた」: Minecraft とほかの MOD は、それを受けない。</p>
 */
public final class ClientEvents {
    /** 画面の上でマウスのボタンを離した。座標は GUI の単位。 */
    public interface MouseButton {
        void accept(Screen screen, double x, double y, int button);
    }

    /** ワールドで、掘る（{@code attack}）か使う（{@code use}）が始まる。 */
    public interface Interaction {
        boolean take(boolean attack, boolean use);
    }

    public interface Wheel {
        boolean take(double dx, double dy);
    }

    /** これから描くツールチップ。座標は GUI の単位。 */
    public record Tooltip(GuiGraphics graphics, List<ClientTooltipComponent> parts, int x, int y, int screenWidth, int screenHeight, ClientTooltipPositioner positioner) {}

    private final IEventBus bus;

    /** 今のゲームの知らせ。 */
    public ClientEvents() { this(NeoForge.EVENT_BUS); }

    public ClientEvents(IEventBus bus) { this.bus = bus; }

    // ------------------------------------------------------------------ 時間

    public void tickStart(Runnable run) { bus.addListener((ClientTickEvent.Pre e) -> run.run()); }

    public void tickEnd(Runnable run) { bus.addListener((ClientTickEvent.Post e) -> run.run()); }

    /** tick の終わりごとに、{@code done} が真を返すまで。 */
    public void tickEndUntil(BooleanSupplier done) { until(ClientTickEvent.Post.class, done); }

    public void frameStart(Runnable run) { bus.addListener((RenderFrameEvent.Pre e) -> run.run()); }

    /** フレームの始まりの、{@link #frameStart} の受け手より先。 */
    public void frameStartFirst(Runnable run) { bus.addListener(EventPriority.HIGH, (RenderFrameEvent.Pre e) -> run.run()); }

    public void frameEnd(Runnable run) { bus.addListener((RenderFrameEvent.Post e) -> run.run()); }

    /** フレームの終わりごとに、{@code done} が真を返すまで。 */
    public void frameEndUntil(BooleanSupplier done) { until(RenderFrameEvent.Post.class, done); }

    private <E extends Event> void until(Class<E> type, BooleanSupplier done) {
        bus.addListener(type, new Consumer<>() {
            @Override
            public void accept(E event) {
                if (done.getAsBoolean()) bus.unregister(this);
            }
        });
    }

    // ------------------------------------------------------------------ 接続と終了

    /** ワールド（サーバー）に入った。 */
    public void joined(Runnable run) { bus.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> run.run()); }

    /** ワールド（サーバー）を離れる。 */
    public void left(Runnable run) { bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> run.run()); }

    /** ゲームが終わる。描画の文脈はまだ有効。 */
    public void exiting(Runnable run) { bus.addListener((GameShuttingDownEvent e) -> run.run()); }

    // ------------------------------------------------------------------ コマンド

    /**
     * クライアントで動くコマンド（サーバーには届かない）。
     *
     * @param path 空白で区切った語の並び（{@code "ef debug"}）
     * @param run  打った人だけに見せる返事の口を受ける
     */
    public void command(String path, Consumer<Consumer<Component>> run) {
        String[] words = path.split(" ");
        bus.addListener((RegisterClientCommandsEvent e) -> {
            LiteralArgumentBuilder<CommandSourceStack> at = Commands.literal(words[words.length - 1]).executes(c -> {
                CommandSourceStack source = c.getSource();
                run.accept(text -> source.sendSuccess(() -> text, false));
                return 1;
            });
            for (int i = words.length - 2; i >= 0; i--) at = Commands.literal(words[i]).then(at);
            e.getDispatcher().register(at);
        });
    }

    /** クライアントのコマンドを登録する時（サーバーにつなぐたび）。 */
    public void commands(BiConsumer<CommandDispatcher<CommandSourceStack>, CommandBuildContext> add) {
        bus.addListener((RegisterClientCommandsEvent e) -> add.accept(e.getDispatcher(), e.getBuildContext()));
    }

    // ------------------------------------------------------------------ 画面

    /** 画面が表示から外れる。 */
    public void screenClosing(Consumer<Screen> run) { bus.addListener((ScreenEvent.Closing e) -> run.accept(e.getScreen())); }

    /** 画面がキーを受ける前。 */
    public void screenKey(Predicate<KeyPress> take) {
        bus.addListener((ScreenEvent.KeyPressed.Pre e) -> { if (take.test(KeyPress.of(e))) e.setCanceled(true); });
    }

    /**
     * {@link #screenKey} の、ほかの MOD のどの受け手より先。
     *
     * @return 受けるのをやめる
     */
    public Runnable screenKeyFirst(Predicate<KeyPress> take) {
        Consumer<ScreenEvent.KeyPressed.Pre> listener = e -> { if (take.test(KeyPress.of(e))) e.setCanceled(true); };
        bus.addListener(EventPriority.HIGHEST, ScreenEvent.KeyPressed.Pre.class, listener);
        return () -> bus.unregister(listener);
    }

    /** 画面がマウスのボタンの押下を受ける前の、ほかの MOD のどの受け手より先。 */
    public void screenPressedFirst(MouseButton run) {
        bus.addListener(EventPriority.HIGHEST, (ScreenEvent.MouseButtonPressed.Pre e) -> run.accept(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getButton()));
    }

    /** 画面がマウスのボタンの解放を受けた後（受けなかったときも）。 */
    public void screenReleased(MouseButton run) {
        bus.addListener((ScreenEvent.MouseButtonReleased.Post e) -> run.accept(e.getScreen(), e.getMouseX(), e.getMouseY(), e.getButton()));
    }

    /** {@code input} は、開いている画面へのマウスと文字を、画面とほかの MOD のどれよりも先に受ける。 */
    public void screenInputFirst(ScreenInput input) {
        EventPriority first = EventPriority.HIGHEST;
        bus.addListener(first, (ScreenEvent.MouseButtonPressed.Pre e) -> { if (input.pressed(e.getMouseX(), e.getMouseY(), e.getButton())) e.setCanceled(true); });
        bus.addListener(first, (ScreenEvent.MouseDragged.Pre e) -> { if (input.dragged(e.getMouseX(), e.getMouseY())) e.setCanceled(true); });
        bus.addListener(first, (ScreenEvent.MouseButtonReleased.Pre e) -> { if (input.released(e.getMouseX(), e.getMouseY(), e.getButton())) e.setCanceled(true); });
        bus.addListener(first, (ScreenEvent.MouseScrolled.Pre e) -> {
            if (input.wheel(e.getMouseX(), e.getMouseY(), e.getScrollDeltaX(), e.getScrollDeltaY())) e.setCanceled(true);
        });
        bus.addListener(first, (ScreenEvent.KeyReleased.Pre e) -> { if (input.keyReleased(KeyPress.of(e))) e.setCanceled(true); });
        bus.addListener(first, (ScreenEvent.CharacterTyped.Pre e) -> { if (input.typed(Character.toString(e.getCodePoint()))) e.setCanceled(true); });
    }

    // ------------------------------------------------------------------ ワールドへの入力

    /** 掘る・使うの始まりと、押し続けている間の繰り返し。 */
    public void interaction(Interaction interaction) {
        bus.addListener((InputEvent.InteractionKeyMappingTriggered e) -> {
            if (!interaction.take(e.isAttack(), e.isUseItem())) return;
            e.setSwingHand(false);
            e.setCanceled(true);
        });
    }

    /** 画面を開いていない間のホイール。 */
    public void worldWheel(Wheel wheel) {
        bus.addListener((InputEvent.MouseScrollingEvent e) -> { if (wheel.take(e.getScrollDeltaX(), e.getScrollDeltaY())) e.setCanceled(true); });
    }

    // ------------------------------------------------------------------ 描画

    /** HUD の手前。F3 の文字だけは、この後に描かれる。 */
    public void hud(Consumer<GuiGraphics> draw) { HudOrder.listen(bus, draw); }

    /**
     * 窓に出る全ての物（ツールチップと通知も）より手前。先に登録した分が下になる。
     *
     * @param wanted 描く物があるか（毎フレーム聞く。無ければ何もしない）
     */
    public void aboveEverything(BooleanSupplier wanted, Consumer<GuiGraphics> draw) { TopLayer.listen(bus, wanted, draw); }

    /** ワールドを描く途中の、ブロックに付かないページを貼る時。 */
    public void world(Consumer<WorldStage> draw) { WorldStage.listen(bus, draw); }

    /** アイテムのツールチップの行が、ほかの MOD の分まで揃った。並びは書き換えてよい。 */
    public void tooltipRows(BiConsumer<ItemStack, List<Either<FormattedText, TooltipComponent>>> run) {
        bus.addListener(EventPriority.LOWEST, (RenderTooltipEvent.GatherComponents e) -> run.accept(e.getItemStack(), e.getTooltipElements()));
    }

    /** ツールチップを描く直前。 */
    public void tooltip(Predicate<Tooltip> take) {
        bus.addListener((RenderTooltipEvent.Pre e) -> {
            if (take.test(new Tooltip(e.getGraphics(), e.getComponents(), e.getX(), e.getY(), e.getScreenWidth(), e.getScreenHeight(), e.getTooltipPositioner()))) e.setCanceled(true);
        });
    }
}
