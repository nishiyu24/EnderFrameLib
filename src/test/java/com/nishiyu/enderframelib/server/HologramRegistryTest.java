package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.network.HologramS2CPacket;
import com.nishiyu.enderframelib.network.RemoveHologramS2CPacket;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

/** サーバーが出したホログラムを、どのディメンションにいる人に見せるか（EF14-2）。 */
class HologramRegistryTest {
    private static final Hologram SIGN = Hologram.at("sign", new Vec3(0, 70, 0), 2, 1);

    /** 同じ ID で、別のディメンションへ出し直したとき: 元の所にいる人には、消させる。 */
    @Test
    void whoIsElsewhereIsToldToTakeTheOldOneAway() {
        ServerHologram moved = new ServerHologram("h", SIGN.in(Level.NETHER));
        assertEquals(new HologramS2CPacket("h", moved.page()), moved.packetFor(Level.NETHER));
        assertEquals(new RemoveHologramS2CPacket("h"), moved.packetFor(Level.OVERWORLD));
    }

    /** エンティティに付いて動くものは、相手がどのディメンションへ行っても見えるように、全員に送る。 */
    @Test
    void oneThatFollowsGoesToEverybody() {
        ServerHologram tag = new ServerHologram("h", new Hologram("tag", null, Vec3.ZERO, 1, 1, 0, 0, 0, true, new UUID(1, 2), 32, false));
        for (var dimension : java.util.List.of(Level.OVERWORLD, Level.NETHER)) assertEquals(new HologramS2CPacket("h", tag.page()), tag.packetFor(dimension));
    }
}
