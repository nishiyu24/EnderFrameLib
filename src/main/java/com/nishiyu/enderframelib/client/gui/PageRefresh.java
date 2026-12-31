package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageOwner;
import com.nishiyu.enderframelib.client.PageFiles;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.resource.FolderWatch;
import com.nishiyu.enderframelib.resource.McResourceText;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 変わったファイルを、それを使う開いているページに出す（EF6-1）。CSS なら、打った文字も Java でつないだリスナーも残して CSS だけを替え、HTML ならページを
 * 読み直す。サーバーのページの HTML は、サーバーが送り直す（{@code UIStateManager#readPagesAgain}）。開発の起動では、開いているページの全てのファイルを見る。
 * 配布の起動で見るのは、ゲームのフォルダーに置いたものだけ（EF11-1）で、そこから何も読んでいなければ、何もしない。
 */
public final class PageRefresh {
    /** ファイルを見る間隔（tick）。 */
    private static final int WATCH_TICKS = 10;

    private record Stale(SessionContext session, PageFiles.Changes changes) {}

    /** 見つけた変化。{@code placed} は、ゲームのフォルダーに置いたものの名前。 */
    private record Found(Set<String> placed, List<Stale> pages) {}

    private final FolderWatch folder;
    private final boolean everything;
    private CompletableFuture<?> looking = CompletableFuture.completedFuture(null);
    private int ticks;

    private PageRefresh(FolderWatch folder, boolean everything) {
        this.folder = folder;
        this.everything = everything;
    }

    /** 見張り始める（クライアントの初期化が 1 回呼ぶ）。 */
    public static void watch(ClientEvents events) {
        PageRefresh watch = new PageRefresh(McResourceText.folder().watch(), Loader.development());
        events.tickEnd(() -> watch.tick(Minecraft.getInstance()));
    }

    private void tick(Minecraft mc) {
        if (++ticks % WATCH_TICKS != 0 || !looking.isDone() || !everything && folder.idle()) return;
        looking = CompletableFuture.supplyAsync(() -> look(folder, everything), Util.ioPool())
                .thenAcceptAsync(found -> show(found, mc.screen), mc)
                .exceptionally(e -> {
                    EnderFrameLib.LOGGER.error("[EnderFrameLib] could not look at the files of the open pages", e);
                    return null;
                });
    }

    /**
     * 変わった分を、見張りの回を待たずに出す（資源を読み直した後と、開発のツール。Minecraft のスレッド）。{@code current} は今の画面。
     *
     * @return 変わったページがあったか
     */
    public static boolean refresh(@Nullable Screen current) {
        List<Stale> changed = look(true);
        show(new Found(Set.of(), changed), current);
        return !changed.isEmpty();
    }

    /** ゲームのフォルダーを 1 度見て、変わっていれば出す（試験。{@link #tick} の、裏のスレッドを使わない形）。 */
    static void lookOnce(FolderWatch folder, @Nullable Screen current) { show(look(folder, false), current); }

    private static Found look(FolderWatch folder, boolean everything) {
        Set<String> placed = folder.changed();
        return new Found(placed, everything || !placed.isEmpty() ? look(false) : List.of());
    }

    /**
     * @param steered ツールが時刻を進めているページも見るか。見張りは見ない: 変化は 1 度しか答えが返らず、先に取ると、そのツールが、読み直しの済んで
     *                いないページを、変わっていないページと見る（EF13-8）
     */
    private static List<Stale> look(boolean steered) {
        List<Stale> stale = new ArrayList<>();
        for (SessionContext session : ClientWebManager.sessions()) {
            if (session.steered() && !steered) continue;
            PageFiles.Changes changes = session.files().changes();
            if (changes.any()) stale.add(new Stale(session, changes));
        }
        return stale;
    }

    private static void show(Found found, @Nullable Screen current) {
        if (!found.placed.isEmpty() || !found.pages.isEmpty()) ClientTemplateManager.clearCache();
        if (!found.placed.isEmpty()) ClientViews.filesChanged(found.placed);
        for (Stale s : found.pages) {
            PageOwner owner = s.session.owner();
            if (owner != null) owner.beforeNewFiles();
            if (s.changes.page()) readAgain(s.session, current);
            else s.session.post(() -> {
                if (!DocumentCss.readAgain(s.session.dom(), s.changes.styles())) ClientLogicThreads.toGame(() -> readAgain(s.session, current));
            });
        }
    }

    /** ページ {@code session} のファイルが変わっていなくても、画像まで、初めから読み直す（開発のツール。サーバーのページの HTML は、サーバーが送り直す）。 */
    public static void again(SessionContext session, @Nullable Screen current) {
        ClientTemplateManager.clearCache();
        ClientViews.forgetPackImages();
        readAgain(session, current);
    }

    /** ページを読み直す。隠れている画面がファイルから読んだページは、画面が戻ったときに読む（{@code SessionContext#bind}）。 */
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
        session.work().asked();
        session.post(session::readAgain);
    }
}
