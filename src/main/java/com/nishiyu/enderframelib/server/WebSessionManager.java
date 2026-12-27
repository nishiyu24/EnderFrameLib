package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import com.nishiyu.enderframelib.api.WebSessionHandle;
import com.nishiyu.enderframelib.network.HtmlNodeSerializer;
import com.nishiyu.enderframelib.network.WebSyncS2CPacket;
import com.nishiyu.enderframelib.network.WireLimit;
import com.nishiyu.enderframelib.network.WireSize;
import com.nishiyu.enderframelib.network.WireTags;
import com.nishiyu.enderframelib.server.state.ScreenReach;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * サーバー側セッションの登録簿・配信・クライアント要求の検証。
 *
 * <p>公開 API は {@link com.nishiyu.enderframelib.api.EnderFrameAPI} 側。
 * ここはその実装で、クライアントから届く値は全て「検証前の入力」として扱う。</p>
 */
@ApiStatus.Internal
public class WebSessionManager {

    /** セッション ID の文字種。クライアントから届いた ID をそのままキーにしないための最低条件。 */
    private static final Pattern VALID_SESSION_ID = Pattern.compile("[A-Za-z0-9_.:,/\\-]{1,128}");
    /** アクション名の文字種。 */
    private static final Pattern VALID_ACTION_NAME = Pattern.compile("[A-Za-z0-9_.:/\\-]{1,128}");

    /** ブロックのセッション ID の頭（{@code Ui.Template#blockInstanceId}）。 */
    private static final String BLOCK_PREFIX = "block:";

    private static final int MAX_STANDALONE_SESSIONS = 256;
    private static final long SESSION_IDLE_TIMEOUT_MS = 10 * 60 * 1000L;

    private static final int MAX_ELEMENT_ID_LENGTH = 64;
    private static final int MAX_VALUE_LENGTH = 4096;

    private static final Map<String, WebSession> STANDALONE_SESSIONS = new ConcurrentHashMap<>();

    /** プロバイダを登録する。{@link RegistrationScope#GAME} の登録は {@link #clearAll()} でも外れない。 */
    public static void registerProvider(WebSessionProvider provider, RegistrationScope scope) {
        WebSessionProviders.add(provider, scope);
    }

    public static void unregisterProvider(WebSessionProvider provider) {
        WebSessionProviders.remove(provider);
    }

    /** スクリプティングブリッジ向けの接頭辞プロバイダ登録（同じ接頭辞の古い登録は外す。S11）。 */
    public static void registerPrefixProvider(String prefix, WebSessionProvider provider) {
        WebSessionProviders.putPrefix(prefix, provider);
    }

    public static void unregisterPrefixProvider(String prefix) {
        WebSessionProviders.removePrefix(prefix);
    }

    // ==========================================
    // セッションの生成・破棄
    // ==========================================

    public static WebSession getOrCreateStandaloneSession(String sessionId, int width, int height) {
        if (!isValidSessionId(sessionId)) {
            throw new IllegalArgumentException("Invalid session id: " + sessionId);
        }
        WebSession existing = STANDALONE_SESSIONS.get(sessionId);
        if (existing == null) {
            evictIfOverCapacity();
            existing = STANDALONE_SESSIONS.computeIfAbsent(sessionId, id -> {
                WebSession s = new WebSession(id, WebSessionManager::broadcastDom);
                s.updateSize(width, height);
                return s;
            });
        }
        existing.updateSize(width, height);
        existing.markAccessed();
        return existing;
    }

    /** 既存セッションのみを返す（クライアント要求で新規作成しないための入口）。 */
    @Nullable
    public static WebSession findStandaloneSession(String sessionId) {
        if (sessionId == null) return null;
        return STANDALONE_SESSIONS.get(sessionId);
    }

    /** スタンドアロンまたはプロバイダからセッションを探す。 */
    @Nullable
    public static WebSession findSession(String sessionId) {
        if (sessionId == null) return null;
        WebSession standalone = STANDALONE_SESSIONS.get(sessionId);
        if (standalone != null) return standalone;
        for (WebSessionProvider provider : WebSessionProviders.all()) {
            if (provider.matchesSession(sessionId)) {
                WebSessionHandle handle = provider.getSessionForClient(sessionId);
                if (handle instanceof WebSession ws) return ws;
            }
        }
        return null;
    }

    public static void removeStandaloneSession(String sessionId) {
        WebSession session = STANDALONE_SESSIONS.remove(sessionId);
        if (session != null) session.close();
    }

    static Set<String> standaloneSessionIds() {
        return Set.copyOf(STANDALONE_SESSIONS.keySet());
    }

    static void clearStandaloneSessions() {
        STANDALONE_SESSIONS.values().forEach(WebSession::close);
        STANDALONE_SESSIONS.clear();
    }

    /** セッションをプレイヤー専用にする。HUD や個別に開いた画面はこれを通す。 */
    public static void setSessionOwner(String sessionId, ServerPlayer owner) {
        if (sessionId == null || owner == null) return;
        WebSession session = findStandaloneSession(sessionId);
        if (session != null) {
            session.setOwner(owner);
        }
    }

    /**
     * セッションのプレイヤー専用割り当てを解除する。
     * <p>
     * HUD や専用画面が閉じられた際、セッションの所有権をクリアして共有状態に戻す、
     * またはセッションの再利用に備えるための差し込み口。
     *
     * @param sessionId 解除対象のセッション ID
     */
    public static void clearSessionOwner(String sessionId) {
        if (sessionId == null) return;
        WebSession session = findStandaloneSession(sessionId);
        if (session != null) {
            session.setOwner((UUID) null);
        }
    }

    public static boolean isValidSessionId(String sessionId) {
        return sessionId != null && VALID_SESSION_ID.matcher(sessionId).matches();
    }

    /** 推測しにくいセッション ID を作る（プレイヤー個別画面向け）。 */
    public static String newSessionId(String prefix) {
        String safePrefix = (prefix == null || prefix.isEmpty()) ? "s" : prefix;
        return safePrefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    private static void evictIfOverCapacity() {
        if (STANDALONE_SESSIONS.size() < MAX_STANDALONE_SESSIONS) return;
        long now = System.currentTimeMillis();
        // まず期限切れを落とし、それでも空かなければ最も古いものを落とす
        evictIdleSessions(now);
        while (STANDALONE_SESSIONS.size() >= MAX_STANDALONE_SESSIONS) {
            String oldest = STANDALONE_SESSIONS.entrySet().stream()
                    .filter(e -> !e.getValue().hasViewers() && !e.getValue().isPinned())
                    .min(Comparator.<Map.Entry<String, WebSession>, Boolean>comparing(e -> PlacedScreens.isPlaced(e.getKey()))
                            .thenComparingLong(e -> e.getValue().lastAccessMillis())) // 置いた画面の頁は最後に
                    .map(Map.Entry::getKey)
                    .orElse(null);
            if (oldest == null) {
                EnderFrameLib.LOGGER.warn("スタンドアロンセッションが上限 {} に達し、全てに閲覧者が居るか固定されているため追い出せません。",
                        MAX_STANDALONE_SESSIONS);
                return;
            }
            EnderFrameLib.LOGGER.debug("アイドルなスタンドアロンセッションを追い出しました: {}", oldest);
            removeStandaloneSession(oldest);
        }
    }

    /**
     * 見る人も更新も無いまま時間が過ぎたセッションの定期掃除（サーバー tick から呼ばれる）。元から読み直せるものは文書だけを手放し、
     * 次に見る人が来たら読み直す（EF2-8）。
     */
    public static void evictIdleSessions(long now) {
        STANDALONE_SESSIONS.values().removeIf(s -> {
            if (s.hasViewers() || s.isPinned() || now - s.lastAccessMillis() <= SESSION_IDLE_TIMEOUT_MS || s.sleep()) return false;
            if (PlacedScreens.isPlaced(s.getSessionId())) return false; // 置いた画面に戻ってきた人へ、読み直せない頁を空で見せない
            s.close();
            return true;
        });
    }

    private static boolean hasViewers(String sessionId) {
        WebSession session = findSession(sessionId);
        return session != null && session.hasViewers();
    }

    // ==========================================
    // 閲覧者
    // ==========================================

    /**
     * セッションの閲覧者としてプレイヤーを追加する。
     * <p>
     * 登録されたプレイヤーには、セッションの DOM 差分や全木同期パケットが配信される。
     *
     * @param sessionId 対象のセッション ID
     * @param player    追加するプレイヤー
     */
    public static void addViewer(String sessionId, ServerPlayer player) {
        if (sessionId == null || player == null) return;
        WebSession session = findSession(sessionId);
        if (session != null) {
            session.addViewer(player);
        }
    }

    /**
     * セッションの閲覧者リストから指定したプレイヤーを削除する。
     * <p>
     * 画面を閉じた際やワールド内スクリーンから離れた際など、更新パケットの配信対象からプレイヤーを除外するための差し込み口。
     *
     * @param sessionId 対象のセッション ID
     * @param player    除外するプレイヤー
     */
    public static void removeViewer(String sessionId, ServerPlayer player) {
        if (sessionId == null || player == null) return;
        WebSession session = findSession(sessionId);
        if (session != null) {
            session.removeViewer(player);
        }
    }

    /**
     * クライアントが、このセッションの頁を閉じたと知らせた（{@code sync} は最後に受け取った木の番号）。本人専用の頁は、もう誰も見ないので
     * 捨てる。提供元には聞かない（聞くと、ID を送るだけで作らせられる）。
     */
    static void stopViewing(ServerPlayer player, String sessionId, long sync) {
        WebSession session = findStandaloneSession(sessionId);
        if (session != null && session.leave(player, sync) && player.getUUID().equals(session.getOwner())) removeStandaloneSession(sessionId);
    }

    /** {@code player} の画面を閉じさせ、持っている頁を捨てさせる（{@link WebSession#hideFrom}）。 */
    static void closeFor(ServerPlayer player, String sessionId) {
        CompoundTag empty = new CompoundTag();
        empty.putBoolean("IsEmpty", true);
        ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "close_screen", new CompoundTag()));
        ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "dom_sync", empty));
    }

    public static void removePlayerAll(ServerPlayer player) {
        if (player == null) return;
        UUID uuid = player.getUUID();
        // 各セッションから閲覧者としてのプレイヤーを外し、本人専用セッションは破棄する（I-6 / S11）
        STANDALONE_SESSIONS.values().removeIf(session -> {
            session.removeViewer(player);
            if (uuid.equals(session.getOwner())) {
                session.close();
                return true;
            }
            return false;
        });
    }

    /** ログアウトしたプレイヤーへの招き（{@link #forceSyncToPlayer}）を取り消す。 */
    static void revokeInvitations(ServerPlayer player) {
        for (WebSession session : STANDALONE_SESSIONS.values()) session.revokeInvitation(player);
    }

    // ==========================================
    // アクセス検証（I-2 / I-3）
    // ==========================================

    /**
     * クライアントの要求で、{@code player} がこのセッションを閲覧・操作できるか。
     *
     * <p>ワールドの画面に映っているセッションは、その画面の近くにいる人（{@link ScreenReach}）と、サーバーがその人に開いた・見せた人
     * （{@link WebSession#isInvited}）だけに許す。{@code block:} の ID は場所そのものなので、招いた人にも距離を求める。</p>
     *
     * @param interacting 操作（アクション送出）なら true、閲覧（同期要求）なら false
     */
    private static boolean canAccess(ServerPlayer player, String sessionId, boolean interacting) {
        if (!canBeShown(player, sessionId)) return false;
        double range = interacting ? ScreenReach.INTERACT : ScreenReach.VIEW;
        if (isBlockSession(sessionId)) {
            BlockPos pos = blockSessionPosIn(player.level(), sessionId);
            return pos != null && ScreenReach.within(player, player.level(), pos, range);
        }
        WebSession session = findStandaloneSession(sessionId);
        // 片付けた・起動し直した後のセッションは登録簿に無いが、見せれば読み直すので、場所の条件は同じ
        if (session != null && session.isInvited(player) || !PlacedScreens.isPlaced(sessionId)) return true;
        return PlacedScreens.nearest(player, sessionId, range) != null;
    }

    /** 場所に依らない条件: ID の形・接続・所有者・プロバイダの許可（EF1-11。入口ごとに聞かず、ここだけで聞く）。 */
    private static boolean canBeShown(ServerPlayer player, String sessionId) {
        if (player == null || !isValidSessionId(sessionId)) return false;
        if (player.hasDisconnected()) return false;

        WebSession session = findStandaloneSession(sessionId);
        if (session != null) {
            UUID owner = session.getOwner();
            if (owner != null && !owner.equals(player.getUUID())) {
                return false;
            }
        }
        return WebSessionProviders.allow(player, sessionId);
    }

    /** 場所を含む ID（{@code Ui.Template#blockInstanceId}）か。 */
    static boolean isBlockSession(String sessionId) {
        return sessionId != null && sessionId.startsWith(BLOCK_PREFIX);
    }

    /**
     * ブロックのセッション ID（{@code Ui.Template#blockInstanceId}）を、ディメンションと座標に戻す。ID はクライアントの値なので、
     * 作る側が出す形そのものだけを受け付ける（同じ場所を別の文字列で指せないように）。ディメンションの名前にも {@code /} がありうる。
     */
    @Nullable
    static GlobalPos parseBlockSession(String sessionId) {
        if (!isBlockSession(sessionId)) return null;
        int slash = sessionId.lastIndexOf('/');
        if (slash < BLOCK_PREFIX.length()) return null;
        ResourceLocation dimension = ResourceLocation.tryParse(sessionId.substring(BLOCK_PREFIX.length(), slash));
        String[] coords = sessionId.substring(slash + 1).split(",", -1);
        if (dimension == null || coords.length != 3) return null;
        try {
            BlockPos pos = new BlockPos(Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimension);
            return sessionId.equals(Ui.Template.blockInstanceId(key, pos)) ? GlobalPos.of(key, pos) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** ブロックのセッション ID が {@code level} の中を指していればその座標。別のディメンション・形の違う ID なら null（EF2-6）。 */
    @Nullable
    private static BlockPos blockSessionPosIn(@Nullable Level level, String sessionId) {
        GlobalPos at = parseBlockSession(sessionId);
        return at != null && level != null && at.dimension() == level.dimension() ? at.pos() : null;
    }

    // ==========================================
    // 配信
    // ==========================================

    public static CompoundTag packDom(WebSession session) {
        CompoundTag tag = new CompoundTag();
        io.github.bulixengine.web.Document doc = session != null ? session.getDocument() : null;
        if (doc != null) {
            tag.put("DomTree", HtmlNodeSerializer.serialize(doc));
            // セッションの CSS と <link> の先の本文（<style> は木と一緒に運ぶ。<link> の先はサーバーのデータパックにあることがある）
            tag.putString("CssString", session.getCurrentCss() + "\n" + com.nishiyu.enderframelib.dom.DocumentCss.linkedCss(doc));
            tag.putInt("RootW", session.getWidth());
            tag.putInt("RootH", session.getHeight());
        } else {
            tag.putBoolean("IsEmpty", true);
        }
        tag.putLong("Sync", System.nanoTime()); // 閉じた知らせとの行き違いを見分ける番号（増えるだけ。WebSession#leave）
        return tag;
    }

    public static void broadcastDom(WebSession session) {
        if (session == null) return;
        session.viewers().removeIf(ServerPlayer::hasDisconnected);
        if (!session.hasViewers()) return;
        deliver(session, session.viewers(), "dom_sync", packDom(session));
    }

    /**
     * セッションの木か差分を {@code players} へ送る。1 パケットの上限（{@link WireLimit#TO_CLIENT}）を超えるものは、送ると受け手が
     * 切断されるので送らず、記録して、見ようとした人へ短く伝える（どちらも同じ文書につき 1 度。EF1-3）。シングルプレイも同じ扱いにする
     * （直列化を通らないので動いてしまい、マルチプレイに出すまで気づけない）。
     *
     * @return 上限に収まっていたら true
     */
    private static boolean deliver(WebSession session, Iterable<ServerPlayer> players, String action, CompoundTag tag) {
        WireSize size = WireTags.measure(tag);
        if (!size.fits(WireLimit.TO_CLIENT)) {
            if (session.toldTooLarge().isEmpty()) {
                EnderFrameLib.LOGGER.error("[EnderFrameLib] session '{}' is too large to send as {}: {}", session.getSessionId(), action,
                        size.describe(WireLimit.TO_CLIENT));
            }
            for (ServerPlayer player : players) {
                if (session.toldTooLarge().add(player.getUUID()) && player.connection != null) {
                    player.sendSystemMessage(Component.translatable("enderframelib.message.page_too_large", session.getSessionId()));
                }
            }
            return false;
        }
        WebSyncS2CPacket packet = new WebSyncS2CPacket(session.getSessionId(), action, tag);
        for (ServerPlayer player : players) {
            if (tag.contains("Sync")) session.sent(player, tag.getLong("Sync"));
            ServerPacketSender.send(player, packet);
        }
        return true;
    }

    /** {@code session} の閲覧者だけへ送る。以前は ID で引き直していたので、片付けた handle の差分が、作り直したセッションの閲覧者へ届いた（EF2-8）。 */
    static void broadcastMutations(WebSession session, java.util.List<com.nishiyu.enderframelib.network.DomMutationRecord> mutations) {
        session.viewers().removeIf(ServerPlayer::hasDisconnected);
        if (!session.hasViewers()) return;
        ListTag list = new ListTag();
        for (com.nishiyu.enderframelib.network.DomMutationRecord mut : mutations) {
            list.add(mut.toTag());
        }
        CompoundTag payload = new CompoundTag();
        payload.put("Mutations", list);
        deliver(session, session.viewers(), "dom_mutations", payload);
    }

    /**
     * クライアントの同期要求。
     * 閲覧者への登録は「そのセッションが存在し、かつ本人に見せて良い」と分かってから行う（I-7）。
     */
    public static void handleSyncRequest(ServerPlayer player, String sessionId) {
        if (canAccess(player, sessionId, false)) sync(player, sessionId, false);
        else logRefusedSync(player, sessionId);
    }

    /**
     * サーバーの側（API・コマンド・ホログラム）が決めて、{@code player} にセッションを見せる。クライアントの要求には使わない:
     * ワールドの画面に映っているセッションでも、見せた人には離れた場所からの閲覧と操作を許す（ログアウトまで）。
     * 所有者とプロバイダが断る人には、サーバーが決めても見せない。
     *
     * @return 断ったときと、文書が大きすぎて送れなかったとき（{@link #deliver}）は false。呼び手は、画面や HUD を開かせない
     */
    public static boolean forceSyncToPlayer(ServerPlayer player, String sessionId) {
        if (isBlockSession(sessionId) ? canAccess(player, sessionId, false) : canBeShown(player, sessionId)) {
            return sync(player, sessionId, true);
        }
        logRefusedSync(player, sessionId);
        return false;
    }

    private static void logRefusedSync(ServerPlayer player, String sessionId) {
        EnderFrameLib.LOGGER.debug("セッションの同期を拒否しました: session={} player={}",
                sessionId, player != null ? player.getGameProfile().getName() : "null");
    }

    /** {@link #canAccess} か {@link #canBeShown} を通ってから呼ぶ。 */
    private static boolean sync(ServerPlayer player, String sessionId, boolean invite) {
        WebSession standalone = findOrRestore(player, sessionId);
        if (standalone != null) {
            if (invite) standalone.invite(player);
            standalone.markAccessed();
            standalone.addViewer(player);
            return deliver(standalone, List.of(player), "dom_sync", packDom(standalone));
        }

        WebSession resolved = resolveFromProviders(sessionId);
        if (resolved != null) {
            resolved.addViewer(player);
            return deliver(resolved, List.of(player), "dom_sync", packDom(resolved));
        }
        return true;
    }

    /** 登録簿のセッション。無ければ、コマンドで出した頁の保存（{@link SavedDisplays}）から戻す（保存にある ID だけ）。 */
    @Nullable
    private static WebSession findOrRestore(ServerPlayer player, String sessionId) {
        WebSession session = STANDALONE_SESSIONS.get(sessionId);
        if (session != null) return session;
        SavedDisplays saved = SavedDisplays.of(player.server);
        SavedDisplays.Page page = saved != null ? saved.page(sessionId) : null;
        return page != null ? EnderFrameCommands.loadUi(sessionId, page.ui(), page.width(), page.height()) : null;
    }

    /** プロバイダ経由の解決（本人に見せてよいかは {@link #canBeShown} で確かめてある）。 */
    @Nullable
    private static WebSession resolveFromProviders(String sessionId) {
        for (WebSessionProvider provider : WebSessionProviders.all()) {
            if (!provider.matchesSession(sessionId)) continue;
            WebSessionHandle handle = provider.getSessionForClient(sessionId);
            if (handle instanceof WebSession session) {
                return session;
            }
            if (handle != null) {
                EnderFrameLib.LOGGER.warn(
                        "WebSessionProvider が未知の WebSessionHandle 実装を返しました（同期できません）: {}",
                        handle.getClass().getName());
            }
            return null;
        }
        return null;
    }

    public static void handleFetchRequest(ServerPlayer player, String sessionId, String requestId, String endpoint, String jsonPayload) {
        if (!canAccess(player, sessionId, true)) return;
        for (WebSessionProvider provider : WebSessionProviders.all()) {
            if (provider.matchesSession(sessionId)) {
                addViewer(sessionId, player);
                provider.onFetchRequest(player, sessionId, requestId, endpoint, jsonPayload);
                return;
            }
        }
    }

    // ==========================================
    // クライアントイベント
    // ==========================================

    public static void handleClientEvent(ServerPlayer player, String sessionId, String elementId, String eventName, String actionName, String value) {
        if (player == null || player.hasDisconnected()) return;
        if (elementId != null && elementId.length() > MAX_ELEMENT_ID_LENGTH) return;
        if (value != null && value.length() > MAX_VALUE_LENGTH) {
            EnderFrameLib.LOGGER.debug("クライアントイベントの値が長すぎます ({} 文字): session={}", value.length(), sessionId);
            return;
        }

        ParsedAction action = parseAction(actionName, value);
        if (action == null) {
            EnderFrameLib.LOGGER.debug("アクション名の文字種が不正です: {}", actionName);
            return;
        }

        // セッション ID を持たない画面（Menu に紐づくだけの下流画面）には守る対象のセッションが無い。
        // 開いている Menu 自身の stillValid が唯一の権限判定になる
        if (sessionId == null || sessionId.isEmpty()) {
            dispatchToMenu(player, "", elementId, eventName, action);
            return;
        }

        if (!canAccess(player, sessionId, true)) {
            EnderFrameLib.LOGGER.debug("クライアントイベントを拒否しました（アクセス不可）: session={} action={}", sessionId, actionName);
            return;
        }

        WebSession standalone = STANDALONE_SESSIONS.get(sessionId);

        // サーバーが DOM を持っているセッションだけは「その画面が実際に出していたアクションか」を検証できる。
        // 画面 HTML がクライアント側にしか無いセッション（AbstractEnderContainerScreen など）は
        // 検証材料が無いので、レシーバ側で自前に確認する必要がある。
        if (standalone != null && standalone.getDocument() != null
                && !action.declared().isEmpty()
                && !standalone.declaresAction(action.declared())) {
            if (standalone.firstRefusal(action.name())) {
                EnderFrameLib.LOGGER.warn("[EnderFrameLib] refused the action '{}' of session '{}': no element of the page the server sent declares it "
                        + "(after changing getDocument(), call requestReRender(); logged once)", action.name(), sessionId);
            }
            return;
        }

        addViewer(sessionId, player);
        if (standalone != null) {
            standalone.markAccessed();
            if (isValueEvent(eventName)) {
                applyClientValue(standalone, elementId, value);
            }
        }

        dispatchToMenu(player, sessionId, elementId, eventName, action);
        dispatchToBlockEntity(player, sessionId, elementId, eventName, action);

        for (WebSessionProvider provider : WebSessionProviders.all()) {
            if (provider.matchesSession(sessionId)) {
                provider.onClientEvent(player, sessionId, elementId, eventName, actionName, value);
                return;
            }
        }
    }

    /**
     * クライアントが送ってきたアクション名の解釈。
     *
     * @param declared 送出 DOM と突き合わせる名前（{@code "server:"} を落としたもの）
     * @param name     レシーバに渡す名前（{@code "name:arg"} の name 部分）
     * @param param    レシーバに渡す値
     */
    private record ParsedAction(String declared, String name, String param) {}

    /** 文字種が不正なら null を返す。 */
    @Nullable
    private static ParsedAction parseAction(String actionName, String value) {
        String declared = actionName == null ? "" : actionName;
        if (declared.startsWith("server:")) declared = declared.substring(7);

        String name = declared;
        String param = value != null ? value : "";
        int colon = name.indexOf(':');
        if (colon >= 0) {
            if (param.isEmpty()) param = name.substring(colon + 1);
            name = name.substring(0, colon);
        }
        if (!name.isEmpty() && !VALID_ACTION_NAME.matcher(name).matches()) return null;
        return new ParsedAction(declared, name, param);
    }

    private static CompoundTag buildRpcPayload(String sessionId, String elementId, String eventName, ParsedAction action) {
        CompoundTag rpcPayload = new CompoundTag();
        rpcPayload.putString("SessionId", sessionId != null ? sessionId : "");
        rpcPayload.putString("ElementId", elementId != null ? elementId : "");
        rpcPayload.putString("EventName", eventName != null ? eventName : "");
        rpcPayload.putString("Value", action.param());
        return rpcPayload;
    }

    private static void dispatchToMenu(ServerPlayer player, String sessionId, String elementId, String eventName, ParsedAction action) {
        if (!(player.containerMenu instanceof WebActionReceiver menuReceiver)) return;
        if (!player.containerMenu.stillValid(player)) return;
        try {
            menuReceiver.onWebServerAction(player, action.name(), action.param(),
                    buildRpcPayload(sessionId, elementId, eventName, action));
        } catch (Exception e) {
            EnderFrameLib.LOGGER.warn("Menu のアクション処理が例外を投げました: action={}", action.name(), e);
        }
    }

    static boolean isValueEvent(String eventName) {
        return "oninput".equalsIgnoreCase(eventName) || "onchange".equalsIgnoreCase(eventName);
    }

    /**
     * クライアントが報告した入力値をサーバー DOM に書き戻す。
     * 書き戻し先は「送出した DOM に居る入力要素」に限る（I-3）。
     */
    private static void applyClientValue(WebSession session, String elementId, String value) {
        if (elementId == null || elementId.isEmpty()) return;
        if (!session.allowsValueWrite(elementId)) {
            EnderFrameLib.LOGGER.debug("入力要素でない対象への値の書き戻しを拒否しました: {}", elementId);
            return;
        }
        io.github.bulixengine.web.Document doc = session.getDocument();
        io.github.bulixengine.web.Element target = doc != null ? doc.getElementById(elementId) : null;
        if (target == null) return;

        String type = target.hasAttribute("type") ? target.getAttribute("type") : "";
        if ("radio".equalsIgnoreCase(type)) {
            if (isChecked(value)) selectRadio(doc, target);
        } else if ("checkbox".equalsIgnoreCase(type)) {
            target.toggleAttribute("checked", isChecked(value));
        } else {
            target.setAttribute("value", value != null ? value : "");
        }
    }

    /** 同じ名前の radio の組の印を {@code selected} だけにする（公開の DOM。以前はエンジンの内部の DomUtils）。 */
    private static void selectRadio(io.github.bulixengine.web.Document doc, io.github.bulixengine.web.Element selected) {
        String group = selected.hasAttribute("name") ? selected.getAttribute("name") : "";
        if (!group.isEmpty()) {
            io.github.bulixengine.web.NodeList radios = doc.querySelectorAll("input[type=radio i]");
            for (int i = 0, n = radios.getLength(); i < n; i++) {
                if (radios.item(i) instanceof io.github.bulixengine.web.Element r && r != selected && group.equals(r.getAttribute("name"))) {
                    r.removeAttribute("checked");
                }
            }
        }
        selected.setAttribute("checked", "true");
    }

    private static boolean isChecked(String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    /**
     * セッションを映している画面（{@code block:} の ID ならそのブロック）の BlockEntity へのディスパッチ。手の届く画面だけに渡し、
     * 同じセッションの画面が複数あれば最も近いものに渡す。離れた場所で開いた画面（招いた人）の操作は渡さない。
     */
    private static void dispatchToBlockEntity(ServerPlayer player, String sessionId, String elementId, String eventName, ParsedAction action) {
        BlockEntity be;
        if (isBlockSession(sessionId)) {
            BlockPos pos = blockSessionPosIn(player.level(), sessionId); // 距離は canAccess で確かめてある
            be = pos != null ? player.level().getBlockEntity(pos) : null;
        } else {
            be = PlacedScreens.nearest(player, sessionId, ScreenReach.INTERACT);
        }
        if (!(be instanceof WebActionReceiver beReceiver)) return;

        try {
            beReceiver.onWebServerAction(player, action.name(), action.param(),
                    buildRpcPayload(sessionId, elementId, eventName, action));
        } catch (Exception e) {
            EnderFrameLib.LOGGER.warn("BlockEntity のアクション処理が例外を投げました: pos={} action={}", be.getBlockPos(), action.name(), e);
        }
    }

    // ==========================================
    // ライフサイクル
    // ==========================================

    /** サーバー停止時に全ての static 状態を捨てる（I-6 / S11）。 */
    static void clearAll() {
        // clear() ではなく discard()。停止中に空の DOM を配信しようとすると、
        // 畳まれた接続への送信例外が ServerStoppingEvent のリスナから抜けてしまう
        STANDALONE_SESSIONS.values().forEach(WebSession::closeQuietly);
        STANDALONE_SESSIONS.clear();
        WebSessionProviders.clearRemovable();
    }

    static int standaloneSessionCount() {
        return STANDALONE_SESSIONS.size();
    }

    static int viewerMapSize() {
        int count = 0;
        for (WebSession s : STANDALONE_SESSIONS.values()) {
            if (s.hasViewers()) count++;
        }
        return count;
    }

    static int providerCount() {
        return WebSessionProviders.countRemovable();
    }
}
