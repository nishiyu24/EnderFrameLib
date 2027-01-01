package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.config.ServerSettings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * サーバーの {@link UIState} の登録簿: 作る・探す・片付ける・tick ごとに変わった分を送る。だれに見せてよいかは {@link UiAccess}、
 * クライアントから届いた要求は {@code server.UiRequests} が受け持つ。
 */
public final class UIStateManager {

    private static final Map<String, UIStateImpl> STATES = new ConcurrentHashMap<>();

    /** 片付ける順: 置いた画面に映っているものは最後に、ほかは長く使っていないものから（同じ時刻なら、先に作ったものから）。 */
    private static final Comparator<UIStateImpl> LEAST_NEEDED = Comparator.<UIStateImpl, Boolean>comparing(s -> PlacedScreens.isPlaced(s.instanceId()))
            .thenComparingLong(UIStateImpl::lastUsedMillis).thenComparingInt(UIStateImpl::wireId);

    private UIStateManager() {}

    /**
     * 新しい {@link UIState} を作成・登録します。
     * 同一 instanceId の古いインスタンスが既に存在する場合は破棄（close）した上で再生成します。
     */
    @NotNull
    public static UIState createState(@NotNull String templateId, @NotNull String instanceId) {
        Objects.requireNonNull(templateId, "templateId cannot be null");
        Objects.requireNonNull(instanceId, "instanceId cannot be null");

        UIStateImpl old = STATES.remove(instanceId);
        if (old != null) {
            old.close();
        }
        makeRoomForState();

        UIStateImpl created = new UIStateImpl(templateId, instanceId);
        STATES.put(instanceId, created);
        return created;
    }

    /**
     * 既存の {@link UIState} を取得するか、存在しない場合は新しく作成します。
     *
     * @throws IllegalStateException 同じ ID の状態が、別のテンプレートのものとしてある（別の画面の状態を渡さない。EF2-17）
     */
    @NotNull
    public static UIState getOrCreateState(@NotNull String templateId, @NotNull String instanceId) {
        Objects.requireNonNull(templateId, "templateId cannot be null");
        Objects.requireNonNull(instanceId, "instanceId cannot be null");

        if (!STATES.containsKey(instanceId)) makeRoomForState();
        UIStateImpl state = STATES.computeIfAbsent(instanceId, id -> new UIStateImpl(templateId, id));
        if (!templateId.equals(state.templateId())) throw taken(state, "the template '" + templateId + "'");
        return state;
    }

    private static IllegalStateException taken(UIStateImpl state, String wanted) {
        return new IllegalStateException("UI state '" + state.instanceId() + "' already exists for "
                + (state.hasPage() ? "an HTML page" : "the template '" + state.templateId() + "'") + ", not " + wanted
                + ". Close it first, or use another id");
    }

    /**
     * HTML のページの {@link UIState}。無ければ作る（本文はまだ無い。呼んだ側がすぐ読み込ませる）。
     *
     * @throws IllegalArgumentException ID の形が違う
     * @throws IllegalStateException    同じ ID の状態が、テンプレートのものとしてある
     */
    @NotNull
    public static UIStateImpl getOrCreatePage(@NotNull String instanceId) {
        if (!UiIds.isValid(instanceId)) throw new IllegalArgumentException("Invalid session id: " + instanceId);
        UIStateImpl state = STATES.get(instanceId);
        if (state == null) {
            makeRoomForPage();
            state = STATES.computeIfAbsent(instanceId, UIStateImpl::ofPage);
        }
        if (!state.hasPage()) throw taken(state, "an HTML page");
        return state;
    }

    /**
     * ブロックエンティティの {@link UIState} を取得するか、無ければ作ります（インスタンス ID は {@link Ui.Template#blockInstanceId}）。
     *
     * <p>作った状態はブロックエンティティを持ち主として覚え、破壊・アンロードされたら次の tick で閉じます。
     * 同じ座標に残っている状態の持ち主が既に消えていれば（ブロックを置き直した場合）、使い回さずに作り直します。
     * 持ち主の無い状態（{@code openUi} で先に作られたもの）は、このブロックエンティティを持ち主にして使います。
     * 別のテンプレートの状態が残っていれば、閉じて（見ている人の画面も閉じる）作り直します（EF2-17）。</p>
     *
     * @throws IllegalStateException このブロックが、別のテンプレートか HTML のページの画面を映している（映している画面の値を捨てない）
     */
    @NotNull
    public static UIState getOrCreateBlockEntityState(@NotNull String templateId, @NotNull BlockEntity be) {
        Objects.requireNonNull(templateId, "templateId cannot be null");
        Objects.requireNonNull(be, "be cannot be null");
        String instanceId = Ui.Template.blockInstanceId(be);
        String shown = be instanceof WebScreenBlockEntity screen ? screen.getTemplateId() : null;
        if (shown != null && !shown.equals(templateId)) {
            throw new IllegalStateException("the block at " + instanceId + " shows the template '" + shown + "', so it cannot hold a state for '"
                    + templateId + "'. Give the other UI its own instance id (Ui.template(id).instance(...))");
        }

        UIStateImpl existing = STATES.get(instanceId);
        if (existing != null) {
            if (shown == null && existing.hasPage() && be instanceof WebScreenBlockEntity screen && screen.isActive() && screen.isMaster()
                    && instanceId.equals(screen.getSessionId())) {
                throw taken(existing, "the template '" + templateId + "' (the screen at this block shows the page)");
            }
            if (!existing.isOwnerGone() && templateId.equals(existing.templateId())) {
                if (!existing.hasOwner()) existing.setOwner(be);
                return existing;
            }
            existing.close();
        }
        UIStateImpl created = new UIStateImpl(templateId, instanceId);
        created.setOwner(be);
        STATES.put(instanceId, created);
        if (be instanceof WebScreenBlockEntity screen) setUp(screen, created);
        return created;
    }

    /**
     * 画面のブロックに、新しい状態へ値と受け手を入れさせる。途中で失敗したら、入った値は映すが、操作は受けない: だれが使ってよいかを決める前かもしれない。
     * 状態は残す（捨てると、使うたびに作り直して失敗し、保存してあった値も失う。EF1-18）。
     */
    private static void setUp(WebScreenBlockEntity screen, UIStateImpl created) {
        try {
            screen.onStateCreated(created);
        } catch (RuntimeException | LinkageError e) {
            created.setAccessValidator(player -> false);
            created.problems().failed("onStateCreated", e);
            ModCode.failed(screen, "onStateCreated", "the screen is shown, but takes no actions", e);
        }
    }

    /**
     * 指定された instanceId の {@link UIState} を取得します。
     */
    @Nullable
    public static UIState findState(@NotNull String instanceId) {
        Objects.requireNonNull(instanceId, "instanceId cannot be null");
        return STATES.get(instanceId);
    }

    /** {@link #findState} の、実装の型。無い ID・null なら null。 */
    @Nullable
    public static UIStateImpl find(@Nullable String instanceId) {
        return instanceId != null ? STATES.get(instanceId) : null;
    }

    /** {@code instanceId} の状態があれば閉じる（見ている人の画面も閉じる）。 */
    public static void close(@Nullable String instanceId) {
        UIStateImpl state = find(instanceId);
        if (state != null) state.close();
    }

    /** クライアントが {@code instanceId} を見終わった（{@link UIStateImpl#leave}）。提供元には聞かない（聞くと、ID を送るだけで作らせられる）。 */
    public static void stopViewing(@NotNull ServerPlayer player, @NotNull String instanceId, int sync) {
        UIStateImpl state = find(instanceId);
        if (state != null) state.leave(player, sync);
    }

    /** 閉じた状態の登録解除。同じ ID で作り直された新しい状態は外さない。 */
    static void unregister(@NotNull UIStateImpl state) {
        STATES.remove(state.instanceId(), state);
    }

    /**
     * サーバー tick ごとに呼ばれ、全アクティブ状態の変更差分を一括でクライアントへ配信します。
     * 持ち主のブロックエンティティが消えた状態はここで閉じます（閲覧者の画面も閉じる）。
     */
    public static void tickAll() {
        for (UIStateImpl state : STATES.values()) {
            try {
                if (state.isOwnerGone()) state.close();
                else state.flush();
            } catch (RuntimeException | StackOverflowError e) { // 1 つの状態の失敗で、残りの状態とサーバーの tick を止めない（EF1-1）
                state.reportOnce("*", "failed to flush", e);
            }
        }
        UiWatchers.tickEnded();
    }

    /** ログアウト: 全ての状態の閲覧者と招きから外し、その人だけの UI を閉じる。 */
    public static void removePlayer(@Nullable ServerPlayer player) {
        if (player == null) return;
        for (UIStateImpl state : STATES.values()) {
            state.removeViewer(player);
            state.revokeInvitation(player);
            if (state.isPersonal() && state.belongsTo(player)) state.close();
        }
    }

    /** ディメンションの移動: 場所のある UI を閉じさせる。HUD・自分の画面・アイテムのページはそのまま続く。 */
    public static void leavePlaces(@Nullable ServerPlayer player) {
        if (player == null) return;
        for (UIStateImpl state : STATES.values()) {
            if (isBoundToPlace(state, player)) state.hideFrom(player);
        }
    }

    /**
     * 復活（死んだ後と、エンドからの帰還）: 見ている人を新しい {@link ServerPlayer} に替える。前のものはもうワールドにいない。ディメンションが
     * 変わっていれば、{@link #leavePlaces} と同じく場所のある UI を閉じさせる。
     */
    public static void respawned(@Nullable ServerPlayer player) {
        if (player == null) return;
        for (UIStateImpl state : STATES.values()) {
            ServerPlayer before = state.respawned(player);
            if (before != null && before.level() != player.level() && isBoundToPlace(state, player)) state.hideFrom(player);
        }
    }

    /**
     * {@code player} が、場所にいるから見ている UI か: ブロックの状態と、ワールドの画面のページ。画面のページでも、サーバーがその人に見せたもの（HUD・
     * 開いた画面・アイテム）は、場所に依らない（{@link UIStateImpl#show}）。
     */
    private static boolean isBoundToPlace(UIStateImpl state, ServerPlayer player) {
        String id = state.instanceId();
        return state.hasOwner() || UiIds.isBlock(id) || PlacedScreens.isPlaced(id) && !state.isInvited(player);
    }

    // ------------------------------------------------------------------ 片付け（EF2-8。上限と時間は運営の設定。EF6-3）

    private static void makeRoomForPage() {
        int max = ServerSettings.now().maxPages();
        if (pageCount() < max) return;
        evictIdlePages(System.currentTimeMillis());
        while (pageCount() >= max) {
            UIStateImpl oldest = STATES.values().stream().filter(UIStateImpl::isEvictable).min(LEAST_NEEDED).orElse(null);
            if (oldest == null) {
                EnderFrameLib.LOGGER.warn("HTML のページが上限 {} に達しましたが、すべて表示中か固定されているため、削除できません。", max);
                return;
            }
            EnderFrameLib.LOGGER.debug("使われていない HTML のページを削除しました: {}", oldest.instanceId());
            oldest.close();
        }
    }

    /**
     * 閉じる側の決まっていないテンプレートの状態が上限に達していれば、見る人のいないものを、上限の 1/16 までまとめて閉じる（作るたびに全部を
     * 調べない。記録もその回数で済む）。閉じ忘れた MOD のために、サーバーのメモリを使い切らない。ワールドに保存されない値なので、MOD は
     * もともと、サーバーを起動し直すたびに入れ直している。
     */
    private static void makeRoomForState() {
        int max = ServerSettings.now().maxTemplateStates();
        if (STATES.size() < max) return;
        List<UIStateImpl> loose = STATES.values().stream().filter(UIStateImpl::isLoose).toList();
        if (loose.size() < max) return;
        List<UIStateImpl> unused = loose.stream().filter(UIStateImpl::isUnwatched).sorted(LEAST_NEEDED).limit(loose.size() - max + max / 16).toList();
        Map.Entry<String, Long> most = loose.stream().collect(Collectors.groupingBy(UIStateImpl::templateId, Collectors.counting())).entrySet().stream()
                .max(Map.Entry.comparingByValue()).orElseThrow();
        EnderFrameLib.LOGGER.warn("[EnderFrameLib] {} UI states are kept without a block, {} of them for the template '{}'. Closing {} that nobody views. "
                + "The mod should call UIState.close() when it is done with one. The limit is pages.maxTemplateStates in enderframelib-server.toml",
                loose.size(), most.getValue(), most.getKey(), unused.size());
        unused.forEach(UIStateImpl::close);
    }

    /** {@code player} だけの UI が上限を超えていれば、長く使っていないものから閉じる。{@code opening} は今開くもの。 */
    static void closeOldPersonal(ServerPlayer player, UIStateImpl opening) {
        List<UIStateImpl> others = STATES.values().stream().filter(s -> s != opening && s.isPersonal() && s.belongsTo(player)).sorted(LEAST_NEEDED).toList();
        int extra = others.size() + 1 - ServerSettings.now().maxPagesPerPlayer();
        if (extra > 0) others.subList(0, extra).forEach(UIStateImpl::close);
    }

    private static long pageCount() {
        return STATES.values().stream().filter(s -> s.hasPage() && !s.isPersonal()).count();
    }

    /**
     * 見る人も更新も無いまま時間が過ぎた HTML のページの定期の掃除。元から読み直せるものは本文だけを手放し（値は残る）、次に見る人が来たら
     * 読み直す。テンプレートの状態は、持ち主が閉じるまで残す。
     */
    public static void evictIdlePages(long now) {
        long timeout = ServerSettings.now().idleMinutes() * 60_000L;
        for (UIStateImpl state : STATES.values()) {
            if (!state.isIdle(now, timeout) || state.sleep()) continue;
            if (PlacedScreens.isPlaced(state.instanceId())) continue; // 置いた画面に戻ってきた人へ、読み直せないページを空で見せない
            state.close();
        }
    }

    /**
     * データパックを読み直した後（{@code /reload}）に、開いているページと置いた画面のページも元から読み直す（EF6-1）。本文か CSS が変わったページだけを、次の
     * tick に、見ている人へ送る。
     */
    public static void readPagesAgain() {
        List<String> kept = STATES.values().stream().filter(s -> !s.readPageAgain()).map(UIStateImpl::instanceId).sorted().toList();
        if (!kept.isEmpty()) EnderFrameLib.LOGGER.warn("[EnderFrameLib] these UIs keep the page they had, because it cannot be read any more: {}", kept);
    }

    /** サーバーの停止: 全ての状態を、だれにも知らせずに捨てる。 */
    public static void clearAll() {
        for (UIStateImpl state : STATES.values()) {
            state.close(false);
        }
        STATES.clear();
        UiWatchers.forget();
    }

    /**
     * 現在登録されている UIState の総数を返します。
     */
    public static int stateCount() {
        return STATES.size();
    }

    /**
     * 現在登録されている全 UIState の instanceId 一覧を返します。
     */
    @NotNull
    public static Set<String> stateIds() {
        return Set.copyOf(STATES.keySet());
    }

    /**
     * 現在すべての UIState に登録されている総閲覧者数を返します。
     */
    public static int viewerCount() {
        int total = 0;
        for (UIStateImpl state : STATES.values()) {
            total += state.viewers().size();
        }
        return total;
    }

    /** HTML のページを持つ状態の ID（コマンドの一覧と補完）。 */
    @NotNull
    public static Set<String> pageIds() {
        return STATES.values().stream().filter(UIStateImpl::hasPage).map(UIStateImpl::instanceId).collect(Collectors.toUnmodifiableSet());
    }
}
