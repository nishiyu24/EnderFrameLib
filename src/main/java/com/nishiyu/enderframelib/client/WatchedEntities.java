package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * サーバーに頼んだ実体とブロックの値の写し（Minecraft のスレッド。{@code data-hud-require-nbt}・{@code data-tracker-require-nbt}）。値は
 * NBT のパス → 文字列。
 */
public final class WatchedEntities {
    /** 頼みを送る口（{@code null} の間は送らない。試験が差し替える）。 */
    public static Consumer<WatchEntitiesC2SPacket> sender = null;

    private static WatchEntitiesC2SPacket asked = WatchEntitiesC2SPacket.NOTHING;
    private static Map<String, String> target = Map.of();
    private static final Map<Integer, Map<String, String>> ENTITIES = new HashMap<>();

    private WatchedEntities() {}

    /** 今要る値を {@code wanted} にする（前と同じなら送らない）。 */
    public static void want(WatchEntitiesC2SPacket wanted) {
        if (wanted.equals(asked)) return;
        asked = wanted;
        if (wanted.isEmpty()) forgetValues(); // もう届かない
        if (sender != null) sender.accept(wanted);
    }

    public static void receive(EntityValuesS2CPacket packet) {
        if (packet.fresh()) forgetValues();
        packet.target().ifPresent(values -> target = values);
        packet.entities().forEach((id, values) -> {
            if (values.isEmpty()) ENTITIES.remove(id);
            else ENTITIES.put(id, values);
        });
    }

    /** 照準の先の値（無ければ空）。 */
    public static Map<String, String> target() {
        return target;
    }

    /** 実体 {@code id} の値（まだ届いていなければ空）。 */
    public static Map<String, String> of(int id) {
        return ENTITIES.getOrDefault(id, Map.of());
    }

    /** ワールドを離れた。サーバーも頼みを忘れるので、次のワールドで頼み直す。 */
    public static void leaveWorld() {
        asked = WatchEntitiesC2SPacket.NOTHING;
        forgetValues();
    }

    private static void forgetValues() {
        target = Map.of();
        ENTITIES.clear();
    }
}
