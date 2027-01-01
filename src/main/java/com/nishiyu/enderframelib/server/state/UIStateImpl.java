package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.resource.ControlValues;
import com.nishiyu.enderframelib.resource.EntityPoses;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.StateNbtConverter.KeyTable;
import com.nishiyu.enderframelib.network.StateNbtConverter;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.network.WireLimit;
import com.nishiyu.enderframelib.network.WireSize;
import com.nishiyu.enderframelib.network.WireTags;
import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * {@link UIState} の実装。サーバーが持つのは値（鍵と値の表）と、ページの元だけで、文書は持たない: ページはクライアントのテンプレートの名前か、
 * HTML の本文（{@link UiPage}）。見せるときに {@link OpenUiS2CPacket} でページと値の全部を、以後は tick ごとに {@link StateDeltaS2CPacket} で
 * 変わった値だけを送る。ページを替えたら、古いページを持つ人にだけ全部を送り直す。
 */
public class UIStateImpl implements UIState {

    /** パケットの番号の採番: インスタンスの番号（作り直した状態は別になる）と、「開く」の順の番号。 */
    private static final AtomicInteger NEXT_NUMBER = new AtomicInteger();
    /** テンプレートのページの版（替わらない）。 */
    private static final int TEMPLATE_VERSION = 1;
    /** 大きさを決めずに開いたテンプレートの画面（CSS px。窓に合わせて拡大・縮小する）。 */
    private static final int TEMPLATE_SCREEN_W = 854, TEMPLATE_SCREEN_H = 480;

    private final @Nullable String templateId;
    /** HTML のページ（テンプレートの状態なら null）。{@code this} で同期する。 */
    private final @Nullable UiPage page;
    private final String instanceId;
    private final int wireId = NEXT_NUMBER.incrementAndGet();

    /**
     * キー辞書。追記だけで、{@link #addViewer} と {@link #flush} が {@code this} で同期して更新する。
     * {@code announcedKeys} は差分パケットで全閲覧者に名前を知らせ終えた件数。開いたときの辞書は全体を送るので、
     * それ以降に（開く処理を含めて）増えた分は次の差分に名前を添える。
     */
    private KeyTable keyTable = KeyTable.EMPTY;
    private int announcedKeys = 0;

    private final Map<String, Object> values = new ConcurrentHashMap<>();
    private final Set<String> dirtyKeys = ConcurrentHashMap.newKeySet();
    private final Set<String> removedKeys = ConcurrentHashMap.newKeySet();
    /** 書けない・大きすぎることを記録済みの鍵。 */
    private final Set<String> reportedKeys = ConcurrentHashMap.newKeySet();
    private final PageProblems problems;
    private final UiViewers viewers = new UiViewers(this);
    private final Map<String, BiConsumer<ServerPlayer, CompoundTag>> actionHandlers = new ConcurrentHashMap<>();

    private volatile BiConsumer<ServerPlayer, CustomPacketPayload> packetSender = (player, payload) -> {
        ServerPacketSender.send(player, payload);
    };

    /** 最後に見せた・見終わった・値かページが替わった時刻。 */
    private volatile long lastUsedMillis = System.currentTimeMillis();

    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean warnedClosed = new AtomicBoolean(false);

    /**
     * 持ち主のブロックエンティティ（{@code createBlockEntityState} で作った状態だけ）。破壊・アンロードで
     * {@link BlockEntity#isRemoved()} になったら {@link UIStateManager#tickAll()} が閉じる。
     * 弱参照なので、この状態がブロックエンティティを生かし続けることはない。
     */
    private volatile WeakReference<BlockEntity> owner;

    private volatile Predicate<ServerPlayer> accessValidator;
    private volatile boolean zoomable;

    /** テンプレートの状態。 */
    public UIStateImpl(@NotNull String templateId, @NotNull String instanceId) {
        this(Objects.requireNonNull(templateId, "templateId cannot be null"), instanceId, null);
    }

    private UIStateImpl(@Nullable String templateId, String instanceId, @Nullable UiPage page) {
        this.templateId = templateId;
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId cannot be null");
        this.page = page;
        this.problems = page != null ? page.problems : new PageProblems();
    }

    /** HTML のページの状態（本文はまだ無い）。 */
    static UIStateImpl ofPage(String instanceId) {
        return new UIStateImpl(null, instanceId, new UiPage(instanceId));
    }

    /**
     * テスト用などにパケット送信関数を注入します。
     */
    public void setPacketSender(@NotNull BiConsumer<ServerPlayer, CustomPacketPayload> sender) {
        this.packetSender = Objects.requireNonNull(sender, "sender cannot be null");
    }

    @Override
    public @Nullable String templateId() {
        return templateId;
    }

    @Override
    public @NotNull String instanceId() {
        return instanceId;
    }

    /** ページの名前（{@code ns:path}）。テンプレートか、名前のある所から読んだページの名前。Java が渡した HTML なら、この UI の ID。 */
    public String name() {
        String name = page != null ? page.name() : templateId;
        return name != null ? name : instanceId;
    }

    void setOwner(@Nullable BlockEntity be) {
        this.owner = be != null ? new WeakReference<>(be) : null;
    }

    boolean hasOwner() {
        return owner != null;
    }

    /** 持ち主のブロックエンティティが破壊・アンロードされた（または回収された）かどうか。持ち主が無ければ false。 */
    boolean isOwnerGone() {
        WeakReference<BlockEntity> ref = owner;
        if (ref == null) return false;
        BlockEntity be = ref.get();
        return be == null || be.isRemoved();
    }

    @Override
    public @NotNull UIState setAccessValidator(@Nullable Predicate<ServerPlayer> validator) {
        this.accessValidator = validator;
        return this;
    }

    /**
     * 閲覧者からのアクションを今受け付けてよいか。持ち主のブロックエンティティがあれば、
     * 生存・同じディメンション・操作距離内を確かめ、続けて {@link #setAccessValidator} の述語を確かめる。例外を投げた述語は、断ったものとする（EF1-18）。
     */
    public boolean canAct(@NotNull ServerPlayer player) {
        WeakReference<BlockEntity> ref = owner;
        if (ref != null) {
            BlockEntity be = ref.get();
            if (be == null || be.isRemoved()) return false;
            if (!ScreenReach.within(player, be.getLevel(), be.getBlockPos(), ScreenReach.interact())) return false;
        }
        Predicate<ServerPlayer> validator = accessValidator;
        try {
            return validator == null || validator.test(player);
        } catch (RuntimeException | LinkageError e) {
            if (problems.failed("setAccessValidator", e)) EnderFrameLib.LOGGER.error("[EnderFrameLib] UI '{}': the access validator failed, so the player is refused (logged once)", instanceId, e);
            return false;
        }
    }

    /** パケット上でこのインスタンスを指す番号。 */
    public int wireId() {
        return wireId;
    }

    @Override
    public @NotNull UIState set(@NotNull String key, @Nullable Object value) {
        Objects.requireNonNull(key, "key cannot be null");
        if (refusesUpdate()) return this;

        // 配列・一覧・表は、呼び出し側が中身を書き換えて同じ参照を set し直すことがあるので、コピーを持つ（EF6-4）
        Object copy;
        try {
            copy = StateNbtConverter.snapshot(value);
        } catch (RuntimeException | StackOverflowError e) {
            reportOnce(key, "cannot be copied; the value is ignored", e);
            return this;
        }
        if (Objects.deepEquals(values.get(key), copy)) {
            // 値が変わっていない場合は dirty にしない
            return this;
        }

        if (value == null) {
            values.remove(key);
            removedKeys.add(key);
        } else {
            values.put(key, copy);
            removedKeys.remove(key);
        }
        dirtyKeys.add(key);
        return this;
    }

    @Override
    public @NotNull UIState setEntityPose(@NotNull String elementId, @Nullable EntityPose pose) {
        return set(EntityPoses.key(elementId), EntityPoses.text(pose));
    }

    @Override public @NotNull UIState addControl(@NotNull PageControl control) { return set(ControlValues.key(control), ControlValues.text(control)); }

    @Override public @NotNull UIState removeControl(@NotNull PageControl control) { return set(ControlValues.key(control), null); }

    /** 持ち主のブロックエンティティに、保存が要ることを伝える（状態は NBT に保存されるため）。 */
    private void markOwnerChanged() {
        WeakReference<BlockEntity> ref = owner;
        BlockEntity be = ref != null ? ref.get() : null;
        if (be != null && !be.isRemoved()) be.setChanged();
    }

    @Override
    public @NotNull UIState load(@NotNull CompoundTag tag) {
        Objects.requireNonNull(tag, "tag cannot be null");
        for (String key : tag.getAllKeys()) {
            set(key, StateNbtConverter.fromTag(tag.get(key)));
        }
        return this;
    }

    @Override
    public @Nullable Object get(@NotNull String key) {
        Objects.requireNonNull(key, "key cannot be null");
        return values.get(key);
    }

    @Override
    @SuppressWarnings("unchecked")
    public @Nullable <T> T get(@NotNull String key, @NotNull Class<T> type) {
        Object val = get(key);
        if (val == null) return null;
        if (type.isInstance(val)) {
            return (T) val;
        }
        return null;
    }

    @Override
    public @Nullable String getString(@NotNull String key) {
        Object val = get(key);
        return val != null ? String.valueOf(val) : null;
    }

    @Override
    public int getInt(@NotNull String key, int defaultValue) {
        Object val = get(key);
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {}
        }
        return defaultValue;
    }

    @Override
    public long getLong(@NotNull String key, long defaultValue) {
        Object val = get(key);
        if (val instanceof Number n) {
            return n.longValue();
        }
        if (val instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {}
        }
        return defaultValue;
    }

    @Override
    public double getDouble(@NotNull String key, double defaultValue) {
        Object val = get(key);
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        if (val instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {}
        }
        return defaultValue;
    }

    @Override
    public boolean getBoolean(@NotNull String key, boolean defaultValue) {
        Object val = get(key);
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof Number n) {
            return n.intValue() != 0;
        }
        if (val instanceof String s) {
            String lower = s.trim().toLowerCase();
            if ("true".equals(lower) || "1".equals(lower)) return true;
            if ("false".equals(lower) || "0".equals(lower)) return false;
        }
        return defaultValue;
    }

    @Override
    public @NotNull Map<String, Object> snapshot() {
        return Collections.unmodifiableMap(new ConcurrentHashMap<>(values));
    }

    @Override
    public @NotNull CompoundTag toCompoundTag() {
        return encode(values.keySet(), null);
    }

    /**
     * 鍵 {@code keys} の今の値を NBT にする。書けない値（利用者の一覧が例外を投げる・自分を含む）と、{@code limit}（送るときの 1 パケットの
     * 上限。保存では null）に収まらない値は、鍵ごとに 1 度だけ記録して飛ばす。1 つの値のためにサーバーの tick・保存・接続を失わない。
     */
    private CompoundTag encode(Iterable<String> keys, @Nullable WireLimit limit) {
        CompoundTag out = new CompoundTag();
        WireSize total = WireTags.measure(out);
        for (String key : keys) {
            Object value = values.get(key);
            if (value == null) continue;
            try {
                Tag tag = StateNbtConverter.toTag(value);
                if (limit != null) {
                    WireSize next = total.plus(WireTags.measure(tag));
                    if (!next.fits(limit)) {
                        reportOnce(key, "is too large to send (" + next.describe(limit) + ")", null);
                        continue;
                    }
                    total = next;
                }
                out.put(key, tag);
            } catch (RuntimeException | StackOverflowError e) {
                reportOnce(key, "cannot be written", e);
            }
        }
        return out;
    }

    /** 状態の失敗を、鍵ごとに 1 度だけ記録する（tick ごとに起きるので、毎回は出さない）。 */
    void reportOnce(String key, String what, @Nullable Throwable error) {
        if (reportedKeys.add(key)) {
            problems.add(ProblemKind.VALUE, key, error == null ? what : what + ": " + error);
            EnderFrameLib.LOGGER.error("[EnderFrameLib] UI state '{}': key '{}' {} (reported once)", instanceId, key, what, error);
        }
    }

    /** この UI で起きた、サーバーの側のエラー（受け手の失敗・ページに無い動作・送れない値）。 */
    public PageProblems problems() { return problems; }

    // ------------------------------------------------------------------ ページ

    /** HTML のページの状態か（テンプレートの状態でなければ真）。 */
    public boolean hasPage() {
        return page != null;
    }

    @Override
    public @NotNull UIState loadHtml(@NotNull String html) {
        Objects.requireNonNull(html, "html cannot be null");
        SourcedText page = SourcedText.unknown(html);
        return load(null, () -> page, false);
    }

    @Override
    public @NotNull UIState loadFrom(@NotNull Supplier<String> html) {
        Objects.requireNonNull(html, "html cannot be null");
        return load(null, () -> {
            String text = html.get();
            return text == null ? null : SourcedText.unknown(text);
        }, true);
    }

    /** {@link #loadFrom} の、名前 {@code name}（{@code ns:path}）のあるファイルから読む形。 */
    public UIState loadFile(String name, Supplier<@Nullable SourcedText> page) { return load(name, page, true); }

    private UIState load(@Nullable String name, Supplier<SourcedText> html, boolean lasting) {
        UiPage target = requirePage();
        if (refusesUpdate()) return this;
        markUsed();
        synchronized (this) {
            target.load(name, html, lasting);
        }
        return this;
    }

    @Override
    public @NotNull UIState resize(int width, int height) {
        UiPage target = requirePage();
        if (refusesUpdate()) return this;
        synchronized (this) {
            target.resize(width, height);
        }
        return this;
    }

    @Override
    public @NotNull UIState setPinned(boolean pinned) {
        requirePage().setPinned(pinned);
        return this;
    }

    @Override
    public @NotNull UIState setPublic(boolean isPublic) {
        requirePage();
        boolean takenBack = viewers.isOpen() && !isPublic;
        viewers.setOpen(isPublic);
        if (takenBack) {
            for (ServerPlayer player : viewers.players()) if (!isInvited(player) && !UiAccess.isNear(player, instanceId, false)) hideFrom(player);
        }
        return this;
    }

    public boolean isPublic() { return viewers.isOpen(); }

    void refusedStranger() { viewers.refusedStranger(); }

    private UiPage requirePage() {
        if (page == null) {
            throw new IllegalStateException("UI state '" + instanceId + "' shows the template '" + templateId + "'; its page is the client's");
        }
        return page;
    }

    /** ページの本文がもう決まっているか。 */
    public synchronized boolean isLoaded() {
        return page != null && page.hasSource();
    }

    /** ページの幅と高さ（{@code 640x360}。決めていなければ 0）。 */
    public String describeSize() {
        return page != null ? page.width() + "x" + page.height() : "template";
    }

    /** 今の版のページを送ったことにする番号。 */
    private int pageVersion() {
        return page != null ? page.version() : TEMPLATE_VERSION;
    }

    /** 別のページを開く前に、前のページの値と操作を捨てる（見ている人はそのまま）。次に見せるときと次の tick に、全部を送り直す。 */
    public synchronized void startOver() {
        viewers.startOver();
        values.clear();
        dirtyKeys.clear();
        removedKeys.clear();
        actionHandlers.clear();
        accessValidator = null;
    }

    /** 画面に出したとき、プレイヤーがページを拡大・縮小できるか（{@code Ui#zoomable}）。次に見せる人から。 */
    public void setZoomable(boolean zoomable) { this.zoomable = zoomable; }

    public boolean isZoomable() { return zoomable; }

    // ------------------------------------------------------------------ 見せる

    @Override
    public void addViewer(@NotNull ServerPlayer player) {
        show(player, UiPlacement.SCREEN);
    }

    @Override
    public void addSurfaceViewer(@NotNull ServerPlayer player, int width, int height) {
        show(player, UiPlacement.SURFACE, Math.max(1, width), Math.max(1, height));
    }

    /** {@link #show(ServerPlayer, UiPlacement, int, int)} を、ページの大きさで。 */
    public boolean show(@NotNull ServerPlayer player, @NotNull UiPlacement placement) {
        if (page != null) return show(player, placement, page.width(), page.height());
        boolean screen = placement == UiPlacement.SCREEN;
        return show(player, placement, screen ? TEMPLATE_SCREEN_W : 0, screen ? TEMPLATE_SCREEN_H : 0);
    }

    /**
     * サーバーが決めて {@code player} に見せる: 閲覧者に足し、ページと今の値を全部送る。見せた人には、後から頼み直すことと、ワールドの画面から
     * 離れた場所での閲覧と操作も許す（ログアウトまで）。
     *
     * @return 見せられなければ（本人専用・提供元が断った・ページが大きすぎる・閉じた）false
     */
    public boolean show(@NotNull ServerPlayer player, @NotNull UiPlacement placement, int width, int height) {
        Objects.requireNonNull(player, "player cannot be null");
        if (refusesUpdate()) return false;
        if (!UiAccess.mayShow(player, instanceId, hasPage())) {
            EnderFrameLib.LOGGER.debug("UI を表示できません: {} player={}", instanceId, player.getUUID());
            return false;
        }
        viewers.invite(player);
        return send(player, placement, width, height);
    }

    /** クライアントの頼み（{@link UiAccess#mayRequest} で確かめた後）に答えて、ページと値の全部を渡す。招かない。 */
    public void answer(@NotNull ServerPlayer player) {
        if (!closed.get()) send(player, UiPlacement.CONTENT, page != null ? page.width() : 0, page != null ? page.height() : 0);
    }

    /** 操作を送ってきた人（{@link UiAccess#mayAct} で確かめた後）を閲覧者にする。ページと値は次の {@link #flush} で送る。 */
    public void join(@NotNull ServerPlayer player) {
        if (!closed.get() && !isViewer(player)) viewers.join(player);
    }

    private boolean send(ServerPlayer player, UiPlacement placement, int width, int height) {
        OpenUiS2CPacket packet;
        synchronized (this) {
            PageContent content = PageContent.template(templateId);
            WireLimit room = WireLimit.TO_CLIENT;
            markUsed();
            if (page != null) {
                content = page.content();
                if (content == null || !page.fits(content, player)) return false;
                room = new WireLimit(room.bytes() - (int) content.bytes(), room.tags(), room.depth()); // ページと値を合わせて 1 つのパケット
            }
            boolean firstViewer = viewers.isEmpty();
            CompoundTag snapshot = encode(values.keySet(), room);
            for (String key : snapshot.getAllKeys()) keyTable = keyTable.with(key);
            int sync = NEXT_NUMBER.incrementAndGet();
            viewers.join(player).sent(pageVersion(), sync);
            packet = new OpenUiS2CPacket(content, instanceId, wireId, keyTable, snapshot, placement, width, height, zoomable, sync);
            // 他に閲覧者がいなければ、辞書の全体を知っているのはこの閲覧者だけで、差分で名前を添え直す必要はない
            if (firstViewer) announcedKeys = keyTable.size();
        }
        sendPacket(player, packet);
        return true;
    }

    @Override
    public void removeViewer(@NotNull ServerPlayer player) {
        if (player != null && viewers.remove(player)) markUsed();
    }

    @Override
    public void hideFrom(@NotNull ServerPlayer player) {
        if (player == null) return;
        viewers.revokeInvitation(player);
        if (!viewers.remove(player)) return;
        if (!closed.get() && !player.hasDisconnected()) sendPacket(player, StateDeltaS2CPacket.closed(wireId, instanceId));
    }

    /** クライアントが見終わったと知らせた（{@code sync} は最後に受け取った番号）。その人だけの UI は、もう誰も見ないので閉じる。 */
    void leave(ServerPlayer player, int sync) {
        if (!viewers.leave(player, sync)) return;
        markUsed();
        if (viewers.hasOwner()) close();
    }

    /** {@code player} だけの UI にする（ほかの人は要求も操作もできない。見終わるかログアウトで閉じる）。その人の UI が多すぎれば、古いものを閉じる。 */
    public void setPersonal(@NotNull ServerPlayer player) {
        viewers.setOwner(player);
        UIStateManager.closeOldPersonal(player, this);
    }

    boolean isPersonal() {
        return viewers.hasOwner();
    }

    boolean belongsTo(ServerPlayer player) {
        return viewers.belongsTo(player);
    }

    /** {@link UiViewers#respawned}。 */
    @Nullable ServerPlayer respawned(ServerPlayer player) {
        return viewers.respawned(player);
    }

    boolean isInvited(ServerPlayer player) {
        return viewers.isInvited(player);
    }

    void revokeInvitation(ServerPlayer player) {
        viewers.revokeInvitation(player);
    }

    /** {@code player} がこの UI の閲覧者か（UUID で照合）。 */
    public boolean isViewer(@Nullable ServerPlayer player) {
        return player != null && viewers.contains(player);
    }

    @Override
    public @NotNull Set<ServerPlayer> viewers() {
        return Collections.unmodifiableSet(viewers.players());
    }

    // ------------------------------------------------------------------ 変わった分を送る

    @Override
    public boolean hasChanges() {
        if (!dirtyKeys.isEmpty()) return true;
        int version = pageVersion();
        for (UiViewers.Viewer viewer : viewers.all()) if (!viewer.has(version)) return true;
        return false;
    }

    @Override
    public synchronized void flush() {
        if (closed.get() || !hasChanges()) {
            return;
        }

        // 保存が要ることは tick に 1 度だけ伝える（set のたびに setChanged しない）。誰も見ていなくても値は変わっている（EF1-8）
        if (!dirtyKeys.isEmpty()) {
            markOwnerChanged();
            UiWatchers.changed(this, dirtyKeys);
        }
        markUsed(); // MOD が更新し続けている UI は、見る人がいなくても使われている
        viewers.dropDisconnected();

        if (viewers.isEmpty()) {
            // 閲覧者がいなくても dirty はリセットしてメモリ肥大化を防止
            dirtyKeys.clear();
            removedKeys.clear();
            // 次に開く閲覧者には辞書の全体が届くので、ここまでの分は知らせ済みとしてよい
            announcedKeys = keyTable.size();
            return;
        }

        StateDeltaS2CPacket delta = dirtyKeys.isEmpty() ? null : takeDelta();
        int version = pageVersion();
        for (UiViewers.Viewer viewer : viewers.all()) {
            if (!viewer.has(version)) {
                if (send(viewer.player(), UiPlacement.CONTENT, page != null ? page.width() : 0, page != null ? page.height() : 0)) continue;
                viewer.skip(pageVersion()); // 大きすぎて送れない。前のページのまま、値だけを送り続ける
            }
            if (delta != null) sendPacket(viewer.player(), delta);
        }
    }

    /** 溜まった変更を差分のパケットにし、送ったことにする。 */
    private StateDeltaS2CPacket takeDelta() {
        for (String key : dirtyKeys) keyTable = keyTable.with(key);
        CompoundTag deltas = encode(dirtyKeys, WireLimit.TO_CLIENT);
        List<String> removed = List.copyOf(removedKeys);
        dirtyKeys.clear();
        removedKeys.clear();
        StateDeltaS2CPacket packet = new StateDeltaS2CPacket(wireId, instanceId, keyTable, announcedKeys, deltas, removed, false);
        announcedKeys = keyTable.size();
        return packet;
    }

    @Override
    public @NotNull UIState onAction(@NotNull String actionName, @NotNull BiConsumer<ServerPlayer, CompoundTag> handler) {
        Objects.requireNonNull(actionName, "actionName cannot be null");
        Objects.requireNonNull(handler, "handler cannot be null");
        if (!UiIds.isValidAction(actionName)) {
            throw new IllegalArgumentException("invalid action name '" + actionName + "': use letters, digits and _ . - / (what follows ':' in the page is the value)");
        }
        if (!closed.get()) actionHandlers.put(actionName, handler);
        return this;
    }

    @Override
    public void dispatchAction(@NotNull String actionName, @NotNull ServerPlayer player, @NotNull CompoundTag payload) {
        Objects.requireNonNull(actionName, "actionName cannot be null");
        Objects.requireNonNull(player, "player cannot be null");
        if (closed.get()) return;

        BiConsumer<ServerPlayer, CompoundTag> handler = actionHandlers.get(actionName);
        if (handler != null) {
            handler.accept(player, payload != null ? payload : new CompoundTag());
        }
    }

    /** {@code actionName} の handler が登録されているか。 */
    public boolean handles(String actionName) {
        return actionHandlers.containsKey(actionName);
    }

    /** ページに書いてある動作の名前。テンプレートのページはサーバーに無いので、空。 */
    public synchronized Set<String> declaredActions() {
        return page != null ? page.actions() : Set.of();
    }

    /** {@code old} に当たる受け手を外す。 */
    public void forgetActions(Predicate<BiConsumer<ServerPlayer, CompoundTag>> old) {
        actionHandlers.values().removeIf(old);
    }

    /** 送ったページに書いてある動作か、handler のある動作か（I-3）。違えば 1 度だけ警告する。テンプレートはサーバーに無いので確かめられない。 */
    public boolean declares(String actionName) {
        if (page == null || handles(actionName)) return true;
        synchronized (this) {
            if (page.declares(actionName)) return true;
            page.refuse(actionName);
            return false;
        }
    }

    private void sendPacket(ServerPlayer player, CustomPacketPayload packet) {
        try {
            packetSender.accept(player, packet);
        } catch (Exception ignored) {
            // 切断時などのパケット送信失敗でクラッシュさせない
        }
    }

    // ------------------------------------------------------------------ 寿命

    private void markUsed() {
        lastUsedMillis = System.currentTimeMillis();
    }

    /** HTML のページだけが、使われないと片付く。 */
    boolean isIdle(long now, long timeoutMillis) {
        return page != null && viewers.isEmpty() && !page.isPinned() && now - lastUsedMillis > timeoutMillis;
    }

    /** 上限を超えたときに片付けてよいか。 */
    boolean isEvictable() {
        return page != null && viewers.isEmpty() && !page.isPinned() && !isPersonal();
    }

    /** 閉じる側が決まっていないテンプレートの状態か（ブロックの状態はブロックと一緒に、その人だけの UI は見終わると閉じる）。 */
    boolean isLoose() {
        return page == null && !hasOwner() && !isPersonal();
    }

    boolean isUnwatched() {
        return viewers.isEmpty();
    }

    long lastUsedMillis() {
        return lastUsedMillis;
    }

    /** {@link UiPage#readAgain}。変わっていれば、次の {@link #flush} で見ている人へ送る。 */
    synchronized boolean readPageAgain() {
        return page == null || page.readAgain();
    }

    /** 見る人がいない間、ページの本文を手放す（値は残す）。読み直せなければ false。 */
    synchronized boolean sleep() {
        return page != null && page.sleep();
    }

    @Override
    public boolean isClosed() {
        return closed.get();
    }

    /** 閉じた後の更新か。ページを持つ状態は放置で閉じることがあるので、届かないことを 1 度だけ記録する。 */
    private boolean refusesUpdate() {
        if (!closed.get()) return false;
        if (page != null && warnedClosed.compareAndSet(false, true)) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] UI '{}' was already closed; updates through this state reach nobody. Get it again with stateOf, "
                    + "load it with loadFrom, or call setPinned(true) to keep it (logged once)", instanceId);
        }
        return true;
    }

    @Override
    public void close() {
        close(true);
    }

    /** {@code tell} が偽なら誰にも知らせない（サーバーの停止: 畳まれた接続へ送ると、例外が停止の処理から抜ける）。 */
    void close(boolean tell) {
        if (!closed.compareAndSet(false, true)) return;
        // 画面を開いたままの閲覧者に破棄を知らせて閉じさせる（知らせないと古い値の画面が残り、操作も届かない）
        StateDeltaS2CPacket closedPacket = StateDeltaS2CPacket.closed(wireId, instanceId);
        for (ServerPlayer viewer : viewers.players()) {
            if (tell && !viewer.hasDisconnected()) sendPacket(viewer, closedPacket);
        }
        viewers.clear();
        values.clear();
        dirtyKeys.clear();
        removedKeys.clear();
        actionHandlers.clear();
        owner = null;
        UIStateManager.unregister(this);
    }
}
