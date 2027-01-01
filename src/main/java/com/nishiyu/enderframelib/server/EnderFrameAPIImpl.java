package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.command.CommandSide;
import com.nishiyu.enderframelib.network.ClearHudS2CPacket;
import com.nishiyu.enderframelib.network.ShowRecipesS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import com.nishiyu.enderframelib.server.state.UiProviders;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

import java.util.Map;
import java.util.function.BiConsumer;

/**
 * {@link EnderFrameAPI} の実装。
 * api パッケージが server / network / common を import しないようにするための橋。
 */
final class EnderFrameAPIImpl implements EnderFrameAPI {
    private final AddedCommands commands;

    EnderFrameAPIImpl(AddedCommands commands) { this.commands = commands; }

    @Override
    public boolean isInstalledFor(@NotNull ServerPlayer player) {
        return ServerPacketSender.isOpen(player);
    }

    @Override
    public @Nullable UIState open(@NotNull ServerPlayer player, @NotNull Ui ui) {
        Objects.requireNonNull(ui, "ui cannot be null");
        return player != null ? UiOpener.open(player, ui) : null;
    }

    @Override
    public @Nullable UIState open(@NotNull ServerPlayer player, @NotNull Ui ui, @NotNull PageMenu menu) {
        Objects.requireNonNull(ui, "ui cannot be null");
        Objects.requireNonNull(menu, "menu cannot be null");
        return player != null && isInstalledFor(player) ? UiOpener.open(player, ui, menu) : null;
    }

    @Override
    public @Nullable UIState hud(@NotNull ServerPlayer player, @NotNull Ui ui) {
        return hud(player, ui, HudOptions.DEFAULT);
    }

    @Override
    public @Nullable UIState hud(@NotNull ServerPlayer player, @NotNull Ui ui, @NotNull HudOptions options) {
        Objects.requireNonNull(ui, "ui cannot be null");
        Objects.requireNonNull(options, "options cannot be null");
        return player != null ? UiOpener.showHud(player, ui, options.seconds() > 0 ? UiOpener.UNNAMED_NOTICE : UiOpener.UNNAMED_HUD, options) : null;
    }

    @Override
    public void clearHud(@NotNull ServerPlayer player) {
        if (player != null) clearHud(player, UiIds.personal(UiOpener.UNNAMED_HUD, player));
    }

    @Override
    public void clearHud(@NotNull ServerPlayer player, @NotNull String id) {
        if (player == null || id == null || id.isEmpty()) return;
        // 映す所が無くなった UI は、クライアントが見終わったと知らせてくる（本人だけの UI はそこで閉じる）
        ServerPacketSender.send(player, new ClearHudS2CPacket(id));
    }

    @Override
    public void showRecipes(@NotNull ServerPlayer player, @NotNull String item) {
        if (player == null || item == null || item.isBlank() || item.length() > ItemText.MAX_LENGTH) return;
        ServerPacketSender.send(player, new ShowRecipesS2CPacket(item));
    }

    @Override
    public @NotNull UIState stateOf(@NotNull Ui ui) {
        return UiOpener.stateOf(Objects.requireNonNull(ui, "ui cannot be null"));
    }

    @Override
    public @Nullable UIState findState(@NotNull String id) {
        return UIStateManager.find(id);
    }

    @Override
    public @NotNull UIState stateOf(@NotNull String templateId, @NotNull String instanceId) {
        return UIStateManager.getOrCreateState(templateId, instanceId);
    }

    @Override
    public void showSurface(@NotNull ServerPlayer player, @NotNull Ui.Template ui, int width, int height) {
        if (player == null || ui == null) return;
        UiOpener.templateState(ui).addSurfaceViewer(player, width, height);
    }

    @Override
    public void hideSurface(@NotNull ServerPlayer player, @NotNull Ui.Template ui) {
        if (player == null || ui == null) return;
        UiOpener.templateState(ui).hideFrom(player);
    }

    @Override
    public @NotNull UIState stateOf(@NotNull BlockEntity be, @NotNull String templateId) {
        Objects.requireNonNull(be, "be cannot be null");
        Objects.requireNonNull(templateId, "templateId cannot be null");
        return UIStateManager.getOrCreateBlockEntityState(templateId, be);
    }

    @Override
    public void discardSurface(@NotNull BlockEntity be) {
        Objects.requireNonNull(be, "be cannot be null");
        UIState state = UIStateManager.findState(Ui.Template.blockInstanceId(be));
        if (state != null) state.close();
        PlacedScreens.forget(be);
    }

    @Override
    public void refreshSurface(@NotNull BlockEntity be) {
        Objects.requireNonNull(be, "be cannot be null");
        SurfaceViewers.show(be);
    }

    @Override
    public void surfaceLoaded(@NotNull BlockEntity be) {
        SurfaceViewers.makePage(be);
        SurfaceViewers.show(be);
    }

    @Override
    public void screenFailed(@NotNull BlockEntity be, String method, Throwable error) {
        ModCode.failed(be, method, "the screen shows what was ready", error);
    }

    @Override
    public boolean isShownElsewhere(@NotNull BlockEntity be) {
        return PlacedScreens.isShownElsewhere(be);
    }

    @Override
    public void publish(String channel, Map<String, Object> data) {
        if (channel == null || data == null) return;
        ServerPubSubManager.publish(channel, data);
    }

    @Override
    public void addSubscriptionCheck(SubscriptionCheck check, RegistrationScope scope) {
        ServerPubSubManager.addAccessCheck(check, Objects.requireNonNull(scope, "scope cannot be null"));
    }

    @Override
    public void removeSubscriptionCheck(SubscriptionCheck check) {
        ServerPubSubManager.removeAccessCheck(check);
    }

    @Override
    public void allowTargetNbt(@NotNull String key) {
        if (!ServerTargetSyncHandler.NbtPathFilter.allowRoot(key)) throw new IllegalArgumentException("not a key: " + key);
    }

    @Override
    public void addCommand(String modId, String word, BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build) {
        commands.add(CommandSide.SERVER, modId, word, build);
    }

    @Override
    public void registerProvider(UiProvider provider, RegistrationScope scope) {
        UiProviders.add(provider, Objects.requireNonNull(scope, "scope cannot be null"));
    }

    @Override
    public void unregisterProvider(UiProvider provider) {
        UiProviders.remove(provider);
    }
}
