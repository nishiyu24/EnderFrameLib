package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.WireLimit;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * HTML で開いた {@link UIStateImpl} の、ページの側: 本文の元・今の本文・大きさ・寿命（EF8-2。以前は {@code WebSession} が文書ごと持っていた）。
 * 呼ぶ側（{@link UIStateImpl}）が同期する。
 */
final class UiPage {

    private final String id;
    /** 本文の元の名前（{@code ns:path}）。Java が作った本文なら null。 */
    private @Nullable String name;
    private @Nullable Supplier<SourcedText> source;
    /** 本文を手放した後に、元から読み直せるか。 */
    private boolean lasting;
    /** 今の本文（まだ読んでいない・手放した間は null）。 */
    private @Nullable PageText text;
    private int width;
    private int height;
    /** 本文か大きさが替わるたびに進む。閲覧者ごとの送った版と比べる。 */
    private int version = 1;
    private boolean unreadable;

    /** 今の本文で起きたエラー（サーバーの側の分）。 */
    final PageProblems problems = new PageProblems();

    private volatile boolean pinned;

    /** 今の版が大きすぎて送れないことを伝えた人。 */
    private final Set<UUID> toldTooLarge = new HashSet<>();
    private boolean loggedTooLarge;

    /** 断ったと警告した動作の名前（名前はクライアントが決めるので、数を限る）。 */
    private final Set<String> warnedActions = new HashSet<>();
    private static final int MAX_WARNED_ACTIONS = 16;

    UiPage(String id) {
        this.id = id;
    }

    /** 本文を替える。同じ本文なら版を進めない（共有のページを開き直しても、ほかの人へ送り直さない）。 */
    void load(@Nullable String name, Supplier<SourcedText> html, boolean lasting) {
        PageText next = read(html);
        this.name = name;
        this.source = html;
        this.lasting = lasting;
        this.unreadable = false;
        if (!next.equals(text)) replace(next);
    }

    /** 元を読み直し、本文か CSS が変わっていれば替える（{@code /reload} の後）。読めなければ、今の本文のまま偽。 */
    boolean readAgain() {
        unreadable = false;
        if (text == null) return true; // 手放している。次に見せるときに読む
        try {
            PageText next = read(source);
            if (!next.equals(text)) replace(next);
            return true;
        } catch (RuntimeException e) { // 元が無くなった。見ている人のページを消さない
            return false;
        }
    }

    private static PageText read(Supplier<SourcedText> source) {
        SourcedText html = source.get();
        if (html == null) throw new IllegalStateException("the source of the page returned null");
        return PageText.of(html);
    }

    @Nullable String name() {
        return name;
    }

    /** ページに書いてある動作の名前。 */
    Set<String> actions() {
        PageText page = text();
        return page != null ? page.actions() : Set.of();
    }

    boolean hasSource() {
        return source != null;
    }

    private void replace(PageText next) {
        text = next;
        changed();
    }

    /** 大きさを替える（0 はクライアントの既定）。 */
    void resize(int width, int height) {
        int w = Math.max(0, width), h = Math.max(0, height);
        if (this.width == w && this.height == h) return;
        this.width = w;
        this.height = h;
        changed();
    }

    private void changed() {
        version++;
        problems.clear();
        toldTooLarge.clear();
        loggedTooLarge = false;
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    int version() {
        return version;
    }

    /** 送る本文。手放していれば元から読み直す。まだ何も読み込んでいない・元が失敗したら null。 */
    @Nullable
    PageContent content() {
        PageText page = text();
        return page != null ? PageContent.html(page.html(), page.css(), page.source().at()) : null;
    }

    private @Nullable PageText text() {
        if (text == null && source != null) {
            try {
                replace(read(source));
            } catch (RuntimeException e) { // MOD の渡した元の失敗。空のページを見せない
                if (!unreadable) EnderFrameLib.LOGGER.error("[EnderFrameLib] UI '{}': the page could not be read (logged once)", id, e);
                unreadable = true;
                problems.failed("page", e);
            }
        }
        return text;
    }

    /** ページに書いてある動作か。 */
    boolean declares(String action) {
        return actions().contains(action);
    }

    /** ページに無い動作を断った。初めての名前なら警告する。 */
    void refuse(String action) {
        if (warnedActions.size() >= MAX_WARNED_ACTIONS || !warnedActions.add(action)) return;
        problems.add(ProblemKind.ACTION, action, "");
        EnderFrameLib.LOGGER.warn("[EnderFrameLib] refused the action '{}' of UI '{}': no element of its page declares it. "
                + "Register it with UIState.onAction if a script sends it (logged once)", action, id);
    }

    /**
     * {@code content} が 1 つのパケットに収まるか。収まらないものを送ると受け手が切断されるので送らず、記録して、見ようとした人へ短く伝える
     * （どちらも同じ版につき 1 度。EF1-3）。直列化を通らないシングルプレイも同じ扱いにする（マルチプレイに出すまで気づけない）。
     */
    boolean fits(PageContent content, ServerPlayer player) {
        if (content.bytes() <= WireLimit.TO_CLIENT.bytes()) return true;
        if (!loggedTooLarge) {
            loggedTooLarge = true;
            problems.add(ProblemKind.PAGE, id, "too large to send: " + content.bytes() + " / " + WireLimit.TO_CLIENT.bytes() + " bytes");
            EnderFrameLib.LOGGER.error("[EnderFrameLib] the page of UI '{}' is too large to send: {} / {} bytes", id, content.bytes(), WireLimit.TO_CLIENT.bytes());
        }
        if (toldTooLarge.add(player.getUUID()) && player.connection != null) {
            player.sendSystemMessage(Component.translatable("enderframelib.message.page_too_large", id));
        }
        return false;
    }

    // ------------------------------------------------------------------ 寿命（EF2-8）

    void setPinned(boolean pinned) {
        this.pinned = pinned;
    }

    boolean isPinned() {
        return pinned;
    }

    /** 見る人がいない間、本文を手放す。読み直せる元が無ければ何もせず false。 */
    boolean sleep() {
        if (!lasting) return false;
        text = null;
        return true;
    }
}
