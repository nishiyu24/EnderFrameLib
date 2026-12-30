package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.dom.DocumentCss;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 変わったファイルを、それを使う開いている頁に出す（EF6-1）。CSS なら、打った文字も Java でつないだリスナーも残して CSS だけを替え、HTML なら頁を
 * 読み直す。サーバーの頁の HTML は、サーバーが送り直す（{@code UIStateManager#readPagesAgain}）。
 */
public final class PageRefresh {
    /** 開発の起動で、ファイルを見る間隔（tick）。 */
    private static final int WATCH_TICKS = 10;

    private record Stale(SessionContext session, PageFiles.Changes changes) {}

    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);
    private int ticks;

    private PageRefresh() {}

    /** 開発の起動なら、開いている頁のファイルを見張る（クライアントの初期化が 1 回呼ぶ）。 */
    public static void watchInDevelopment() {
        if (FMLEnvironment.production) return;
        PageRefresh watch = new PageRefresh();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> watch.tick(Minecraft.getInstance()));
    }

    private void tick(Minecraft mc) {
        if (++ticks % WATCH_TICKS != 0 || !looking.isDone()) return;
        looking = CompletableFuture.supplyAsync(PageRefresh::look, Util.ioPool())
                .thenAcceptAsync(stale -> show(stale, mc.screen), mc)
                .exceptionally(e -> {
                    EnderFrameLib.LOGGER.error("[EnderFrameLib] could not look at the files of the open pages", e);
                    return null;
                });
    }

    /** 資源を読み直した後に、変わった分を出す（Minecraft のスレッド）。{@code current} は今の画面。 */
    public static void refresh(@Nullable Screen current) {
        show(look(), current);
    }

    private static List<Stale> look() {
        List<Stale> stale = new ArrayList<>();
        for (SessionContext session : ClientWebManager.sessions()) {
            PageFiles.Changes changes = session.files().changes();
            if (changes.any()) stale.add(new Stale(session, changes));
        }
        return stale;
    }

    private static void show(List<Stale> stale, @Nullable Screen current) {
        if (!stale.isEmpty()) ClientTemplateManager.clearCache();
        for (Stale s : stale) {
            if (s.changes.page()) readAgain(s.session, current);
            else s.session.post(() -> {
                if (!DocumentCss.readAgain(s.session.dom(), s.changes.styles())) ClientLogicThreads.toGame(() -> readAgain(s.session, current));
            });
        }
    }

    /** 頁を読み直す。隠れている画面がファイルから読んだ頁は、画面が戻ったときに読む（{@code SessionContext#bind}）。 */
    private static void readAgain(SessionContext session, @Nullable Screen current) {
        if (current instanceof EnderScreen shown && shown.support() instanceof ScreenPage page && page.sessionId().equals(session.sessionId())) {
            page.readAgain();
            return;
        }
        for (EnderPageWidget part : PageParts.on(current)) {
            if (part.support() instanceof ScreenPage page && page.sessionId().equals(session.sessionId())) {
                page.readAgain();
                return;
            }
        }
        session.post(session::readTemplateAgain);
    }
}
