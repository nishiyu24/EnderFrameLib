package com.nishiyu.enderframelib.client.boot;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.client.files.FileChooser;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.client.ClientScheduler;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageExtensions;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.ScreenPage;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.command.AddedCommands;
import com.nishiyu.enderframelib.command.CommandSide;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.web.Document;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import org.jetbrains.annotations.Nullable;

/** 公開のクライアントの API（{@link EnderFrameClientAPI}）の実装。 */
public final class EnderFrameClientAPIImpl implements EnderFrameClientAPI {

    private final AddedCommands commands;

    public EnderFrameClientAPIImpl(AddedCommands commands) { this.commands = commands; }

    private static String sanitizeSessionId(@Nullable String sessionId, String prefix) {
        if (sessionId != null && !sessionId.isEmpty()) return sessionId;
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    @Override
    public boolean isInstalledOnServer() { return ServerLink.isOpen(); }

    @Override
    public ClientSession open(Ui.Html ui) {
        String id = sanitizeSessionId(ui.sessionId(), "client_screen");
        int targetW = ui.width() > 0 ? ui.width() : 854;
        int targetH = ui.height() > 0 ? ui.height() : 480;
        String html = ui.html();

        SessionContext session = ClientWebManager.getOrCreateSession(id, () -> ScreenPage.firstSize(targetW, targetH, false, null));
        session.markClientOwned(); // 持ち主が閉じるまで残す（ワールドを離れても。M6f-7H-7B）
        session.post(() -> session.loadLocalHtml(html, targetW, targetH)); // 文書を読むのはセッションの論理のスレッド（M3f-9b）

        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> mc.setScreen(new UiScreen(id, targetW, targetH, html, ui.zoomable())));
        }
        return new Handle(id);
    }

    @Override
    public ClientSession hud(Ui.Html ui) { return hud(ui, HudOptions.DEFAULT); }

    @Override
    public ClientSession hud(Ui.Html ui, HudOptions options) {
        String id = sanitizeSessionId(ui.sessionId(), "client_hud");
        SessionContext session = ClientWebManager.getOrCreateSession(id, WebHudRenderer::pageSize);
        session.markClientOwned(); // 持ち主が閉じるまで残す（ワールドを離れても。M6f-7H-7B）
        session.post(() -> session.loadLocalHtml(ui.html(), session.width(), session.height())); // HUD は窓に合わせる（大きさの指定は効かない）
        HudList.show(id, options);
        return new Handle(id);
    }

    @Nullable
    @Override
    public ClientSession find(String sessionId) {
        if (sessionId == null || sessionId.isEmpty() || ClientWebManager.getSession(sessionId) == null) return null;
        return new Handle(sessionId);
    }

    @Override
    public boolean showRecipes(String item) { return ClientSupportImpl.viewers().show(ItemSpecs.item(item)); }

    @Override
    public void registerVariable(String key, Supplier<String> value) {
        ClientLocalEnvProvider.registerCustomVariable(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
    }

    @Override
    public void unregisterVariable(String key) {
        ClientLocalEnvProvider.unregisterCustomVariable(Objects.requireNonNull(key, "key"));
    }

    @Override public void addPageExtension(Function<String, @Nullable Extension> factory) { PageExtensions.add(factory); }

    @Override public void removePageExtension(Function<String, @Nullable Extension> factory) { PageExtensions.remove(factory); }

    @Override
    public void addCommand(String modId, String word, BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> build) {
        commands.add(CommandSide.CLIENT, modId, word, build);
    }

    @Override public void addTemplateSource(Function<String, @Nullable String> source) { ClientTemplateManager.addFallback(source); }

    @Override public void removeTemplateSource(Function<String, @Nullable String> source) { ClientTemplateManager.removeFallback(source); }

    /** セッション ID に結びついた操作の束。DOM は呼ぶたびにセッションから引く（再読み込みで差し替わるため）。 */
    private record Handle(String id) implements ClientSession {

        @Override
        public Document document() {
            SessionContext session = ClientWebManager.getSession(id);
            if (session == null) throw new IllegalStateException("client session is closed: " + id);
            return session.dom();
        }

        @Override
        public void post(Runnable task) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session == null) throw new IllegalStateException("client session is closed: " + id);
            session.post(task);
        }

        @Override
        public int requestAnimationFrame(Consumer<Double> callback) {
            return ClientScheduler.requestAnimationFrame(id, callback);
        }

        @Override
        public int setTimeout(Runnable task, long delayMs) {
            return ClientScheduler.setTimeout(id, task, delayMs);
        }

        @Override
        public int setInterval(Runnable task, long intervalMs) {
            return ClientScheduler.setInterval(id, task, intervalMs);
        }

        @Override
        public boolean cancel(int handle) {
            return ClientScheduler.cancel(handle);
        }

        @Override
        public void setEntityPose(String elementId, @Nullable EntityPose pose) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null) session.stateStore().entityPose(elementId, pose);
        }

        @Override
        public void addControl(PageControl control) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null) session.stateStore().addControl(control);
        }

        @Override
        public void removeControl(PageControl control) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null) session.stateStore().removeControl(control);
        }

        @Override public boolean chooseFile(FileChoice choice, Consumer<ChosenFile> receiver) { return FileChooser.ask(ClientWebManager.getSession(id), choice, receiver); }

        @Override
        public void setRunsWhenHidden(boolean runs) {
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null) session.runsWhenHidden(runs);
        }

        @Override
        public void close() {
            ClientWebManager.clearSession(id);
        }
    }
}
