package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.client.boot.ServerPackets;
import com.nishiyu.enderframelib.network.HologramS2CPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** ホログラムは、置いたディメンションにだけある（EF2-5）。以前は、同じ座標ならどのディメンションでも描き、クリックもできた。 */
class HologramDimensionTest {

    private static final Hologram NETHER = Hologram.at("menu", new Vec3(0, 64, 0), 2f, 1f).in(Level.NETHER).asBillboard().withYaw(90f).withMaxDistance(8).asInteractive();

    @AfterEach
    void clear() {
        HologramRenderer.clear();
    }

    @Test
    void itIsNeitherDrawnNorClickedInAnotherDimension() {
        HologramRenderer.show("menu", NETHER);
        assertEquals(List.of(NETHER), HologramRenderer.in(Level.NETHER));
        assertNotNull(HologramRenderer.find(Level.NETHER, "menu"));
        assertEquals(List.of(), HologramRenderer.in(Level.OVERWORLD));
        assertNull(HologramRenderer.find(Level.OVERWORLD, "menu"));
    }

    /** サーバーは移動と復活のたびに「全部消す」を送る。以前は、クライアントの MOD が出したものまで消えて戻らなかった。 */
    @Test
    void theServerClearsOnlyItsOwn() {
        ServerPackets server = new ServerPackets(new com.nishiyu.enderframelib.client.PageNotices());
        HologramRenderer.show("menu", NETHER);
        server.showHologram(new HologramS2CPacket("sign", "sign", Level.NETHER, 0, 64, 5, 2, 1, 0, false, 32, false));
        assertEquals(2, HologramRenderer.in(Level.NETHER).size());
        server.removeHologram("menu");
        server.removeHologram("");
        assertEquals(List.of(NETHER), HologramRenderer.in(Level.NETHER));
    }
}
