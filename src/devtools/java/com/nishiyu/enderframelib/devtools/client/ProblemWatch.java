package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.devtools.panel.PanelProblems;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.resource.PageProblem;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 開いているページを見て回り、間違いが見つかったら、チャットで 1 行知らせる（EF13-2）。DevTools が効いている間だけ（{@link DevTools#active}）。
 * Minecraft のスレッドだけ。
 */
final class ProblemWatch implements PanelProblems {
    /** 見て回る間隔（ティック）。ページの CSS と画像が出揃うのも待つ。 */
    static final int EVERY = 20;
    /** ページを 1 度読む間に、間違いが増えたことを知らせる数の上限。毎回違う文の失敗で、チャットを埋めない。 */
    static final int MOST_TOLD = 3;
    static final String LIST = "/ef dev problems";

    /** ページ 1 枚について知っていること。 */
    private static final class Seen {
        int version = -1, checked = -1;
        @Nullable CompletableFuture<PageCheck> check;
        int told, times;
        /** 前に答えたときの元と、その答え（毎フレーム聞かれる）。 */
        @Nullable PageCheck from;
        List<PageProblem> happened = List.of(), all = List.of();
    }

    private final Map<SessionContext, Seen> pages = new WeakHashMap<>();
    private final Consumer<Component> tell;
    private final Executor game;
    private int ticks;

    /**
     * @param tell 1 行を、遊んでいる人のチャットに出す
     * @param game Minecraft のスレッドで動かす口
     */
    ProblemWatch(Consumer<Component> tell, Executor game) {
        this.tell = tell;
        this.game = game;
    }

    /** 遊んでいる人のチャットに出すもの。 */
    static ProblemWatch inChat() {
        return new ProblemWatch(line -> {
            var player = Minecraft.getInstance().player;
            if (player != null) player.displayClientMessage(line, false);
        }, ClientLogicThreads::toGame); // 26.x は、MOD の起動の間 Minecraft が無い
    }

    static ProblemWatch start(ClientEvents events) {
        ProblemWatch watch = inChat();
        events.tickEnd(() -> {
            if (++watch.ticks % EVERY != 0 || !DevTools.active()) return;
            if (Minecraft.getInstance().player != null) watch.look();
            else OpenPage.all().forEach(watch::problems); // チャットが無いので、数だけ（{@link #known}）
        });
        return watch;
    }

    @Override public List<PageProblem> of(OpenPage page) { return problems(page); }

    /** 全てのページを 1 度見る。 */
    void look() {
        for (OpenPage page : OpenPage.all()) {
            Seen seen = seen(page);
            if (seen.version != page.version()) { // 読み込みの途中かもしれないので、次に見たときも同じなら調べる
                seen.version = page.version();
                seen.told = 0;
                seen.times = 0;
                continue;
            }
            int found = problems(page).size();
            if (seen.check == null || !seen.check.isDone() || found <= seen.told || seen.times >= MOST_TOLD) continue;
            seen.told = found;
            seen.times++;
            String list = LIST;
            tell.accept(Component.translatable("enderframelib_devtools.problem.found", page.summary().id(), found).withStyle(ChatFormatting.RED)
                    .append(" ").append(Component.literal("[" + list + "]").withStyle(s -> s.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, list)))));
        }
    }

    /** {@code page} の間違いの全て（CSS は、調べ終えていれば）。 */
    List<PageProblem> problems(OpenPage page) {
        Seen seen = seen(page);
        int version = page.version();
        if (seen.checked != version) {
            seen.checked = version;
            seen.check = page.check();
        }
        PageCheck check = seen.check.isDone() && !seen.check.isCompletedExceptionally() ? seen.check.join() : null;
        List<PageProblem> happened = page.happened();
        if (check != seen.from || !happened.equals(seen.happened)) {
            seen.from = check;
            seen.happened = happened;
            seen.all = check == null ? happened : check.with(happened);
        }
        return seen.all;
    }

    /** 最後に見て回ったときの {@code page} の間違いの数（調べ直さない。毎フレーム聞いてよい）。 */
    @Override
    public int known(SessionContext page) {
        Seen seen = pages.get(page);
        return seen == null || seen.checked != page.files().version() ? 0 : seen.all.size();
    }

    /** ページのファイルを調べた答え（まだなら null）。 */
    @Override
    public @Nullable PageCheck check(OpenPage page) {
        problems(page);
        CompletableFuture<PageCheck> check = seen(page).check;
        return check.isDone() && !check.isCompletedExceptionally() ? check.join() : null;
    }

    /** 間違いのあるページを、チャットの行に（無ければ、無いと言う 1 行）。全てのページを調べ終えてから、Minecraft のスレッドで渡す。 */
    void list(Consumer<Component> to) {
        List<OpenPage> open = OpenPage.all();
        open.forEach(this::problems);
        CompletableFuture<?>[] checks = open.stream().map(page -> seen(page).check).toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(checks).completeOnTimeout(null, 2, TimeUnit.SECONDS).whenCompleteAsync((done, closed) -> { // 途中で閉じたページは、分かっている分だけ
            Map<String, List<PageProblem>> found = new LinkedHashMap<>();
            for (OpenPage page : open) found.put(page.summary().id(), problems(page));
            ProblemLines.all(found).forEach(to);
        }, game);
    }

    private Seen seen(OpenPage page) { return pages.computeIfAbsent(page.session(), s -> new Seen()); }
}
