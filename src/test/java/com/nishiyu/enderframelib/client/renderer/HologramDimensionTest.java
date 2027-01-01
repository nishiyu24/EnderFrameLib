package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.client.boot.ServerPackets;
import com.nishiyu.enderframelib.network.HologramS2CPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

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

    /** エンティティに付いて動くものは、相手の足元からのずれに置く。相手がいない間は、描かず、押せない（前の場所に残さない）。EF14-2 */
    @Test
    void aFollowingOneIsWhereTheEntityWasDrawn() {
        UUID pig = new UUID(1, 2);
        Hologram tag = new Hologram("tag", null, new Vec3(0, 2.5, 0), 1, 0.5f, 0, 0, 0, true, pig, 32, true);
        HologramRenderer.show("tag", tag);
        assertEquals(List.of(), HologramRenderer.in(Level.OVERWORLD), "まだ相手を見つけていない");
        HologramRenderer.follow(id -> id.equals(pig) ? new Vec3(10, 64, 3) : null);
        assertEquals(List.of(tag.centeredAt(new Vec3(10, 66.5, 3))), HologramRenderer.in(Level.OVERWORLD));
        HologramRenderer.follow(id -> new Vec3(11, 64, 3));
        assertEquals(new Vec3(11, 66.5, 3), HologramRenderer.find(Level.OVERWORLD, "tag").center());
        HologramRenderer.follow(id -> null);
        assertNull(HologramRenderer.find(Level.OVERWORLD, "tag"), "相手がいなくなった");
        HologramRenderer.show("menu", NETHER);
        HologramRenderer.follow(id -> null);
        assertEquals(List.of(NETHER), HologramRenderer.in(Level.NETHER), "付いて動かないものには触らない");
    }

    /** サーバーは移動と復活のたびに「全部消す」を送る。以前は、クライアントの MOD が出したものまで消えて戻らなかった。 */
    @Test
    void theServerClearsOnlyItsOwn() {
        ServerPackets server = new ServerPackets(new com.nishiyu.enderframelib.client.PageNotices());
        HologramRenderer.show("menu", NETHER);
        server.showHologram(new HologramS2CPacket("sign", Hologram.at("sign", new Vec3(0, 64, 5), 2, 1).in(Level.NETHER)));
        assertEquals(2, HologramRenderer.in(Level.NETHER).size());
        server.removeHologram("menu");
        server.removeHologram("");
        assertEquals(List.of(NETHER), HologramRenderer.in(Level.NETHER));
    }
}
