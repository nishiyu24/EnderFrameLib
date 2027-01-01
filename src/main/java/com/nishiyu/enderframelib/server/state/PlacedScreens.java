package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * どの UI が、ワールドのどの画面に映っているか（EF2-7）。HTML のページの ID は MOD が自由に決めるので、
 * ID から場所は分からない。画面が決まったとき・チャンクがプレイヤーに送られたときに覚える。
 *
 * <p>チャンクがアンロードされても覚えておく（誰も近くにいない画面を、遠くから開けるようにしないため）。忘れるのは、画面が壊れた・
 * 画面でなくなったとき。1 つのセッションを複数の画面に映してもよい。{@code block:} の ID は場所を含むので、ここには載せない。</p>
 */
public final class PlacedScreens {

    private static final Map<String, Set<GlobalPos>> BY_SESSION = new ConcurrentHashMap<>();

    private PlacedScreens() {}

    /** {@code be} が今映しているセッションを覚える。画面の持ち主（master）でなければ、その場所を忘れる。 */
    public static void refresh(BlockEntity be) {
        if (!(be instanceof WebScreenBlockEntity screen) || !(be.getLevel() instanceof ServerLevel level)) return;
        if (be.isRemoved() || !screen.isActive() || !screen.isMaster()) {
            forget(be);
            return;
        }
        String sessionId = screen.getSessionId();
        if (sessionId == null || sessionId.isEmpty() || UiIds.isBlock(sessionId)) return;
        GlobalPos at = GlobalPos.of(level.dimension(), be.getBlockPos());
        Set<GlobalPos> places = BY_SESSION.computeIfAbsent(sessionId, id -> ConcurrentHashMap.newKeySet());
        if (places.add(at)) places.removeIf(p -> !p.equals(at) && isStale(level.getServer(), p, sessionId));
    }

    /** {@code be} の場所の画面が無くなった。 */
    public static void forget(BlockEntity be) {
        Level level = be.getLevel();
        if (level == null) return;
        GlobalPos at = GlobalPos.of(level.dimension(), be.getBlockPos());
        BY_SESSION.values().removeIf(places -> places.remove(at) && places.isEmpty());
    }

    /** ワールドの画面に映っているセッションか（読み込まれていないチャンクの画面も含む）。 */
    public static boolean isPlaced(String sessionId) {
        return BY_SESSION.containsKey(sessionId);
    }

    /** {@code be} の画面が映しているページを、ほかの場所の画面も映しているか（読み込まれていない所の画面も数える）。 */
    public static boolean isShownElsewhere(BlockEntity be) {
        if (!(be instanceof WebScreenBlockEntity screen) || !(be.getLevel() instanceof ServerLevel level)) return false;
        GlobalPos at = GlobalPos.of(level.dimension(), be.getBlockPos());
        String sessionId = screen.getSessionId();
        return BY_SESSION.getOrDefault(sessionId, Set.of()).stream().anyMatch(p -> !p.equals(at) && !isStale(level.getServer(), p, sessionId));
    }

    /** {@code sessionId} を映している画面のうち、{@code player} から {@code range} 以内で最も近いもの（master）。無ければ null。 */
    @Nullable
    public static BlockEntity nearest(ServerPlayer player, String sessionId, double range) {
        Level level = player.level();
        if (level == null) return null;
        BlockEntity nearest = null;
        double best = range * range;
        for (GlobalPos at : BY_SESSION.getOrDefault(sessionId, Set.of())) {
            if (at.dimension() != level.dimension()) continue;
            double distance = ScreenReach.distanceSqr(player, level, at.pos());
            if (distance > best) continue;
            BlockEntity be = screenAt(level, at.pos(), sessionId);
            if (be == null) continue;
            best = distance;
            nearest = be;
        }
        return nearest;
    }

    /** {@code sessionId} を映している画面のどれかが、{@code player} から見えるか（{@link ScreenReach#canView}）。 */
    static boolean canView(ServerPlayer player, String sessionId) {
        Level level = player.level();
        if (level == null) return false;
        for (GlobalPos at : BY_SESSION.getOrDefault(sessionId, Set.of())) {
            if (at.dimension() == level.dimension() && ScreenReach.canView(player, level, at.pos()) && screenAt(level, at.pos(), sessionId) != null) return true;
        }
        return false;
    }

    /** {@code pos} の画面が今も {@code sessionId} を映していれば、そのブロックエンティティ。 */
    @Nullable
    private static BlockEntity screenAt(Level level, BlockPos pos, String sessionId) {
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof WebScreenBlockEntity screen && screen.isActive() && screen.isMaster()
                && sessionId.equals(screen.getSessionId()) ? be : null;
    }

    /** 読み込まれている場所に、もうその画面が無い。読み込まれていなければ分からないので残す。 */
    private static boolean isStale(MinecraftServer server, GlobalPos at, String sessionId) {
        ServerLevel level = server.getLevel(at.dimension());
        return level == null || level.isLoaded(at.pos()) && screenAt(level, at.pos(), sessionId) == null;
    }

    public static int count() {
        return BY_SESSION.size();
    }

    public static void clearAll() {
        BY_SESSION.clear();
    }
}
