package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.Ui;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

/** UI の ID の形（EF2-6・EF8-2）。クライアントが送ってくる文字列なので、作る側の形そのものだけを読む。 */
class UiIdsTest {

    @Test
    @DisplayName("ディメンションと座標が往復し、同じ座標でもディメンションが違えば別の ID になる")
    void theDimensionAndPositionRoundTrip() {
        BlockPos pos = new BlockPos(-100, -64, 29_999_999);
        ResourceKey<Level> nested = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("my_mod:worlds/deep.cave-1"));
        for (ResourceKey<Level> dimension : List.of(Level.OVERWORLD, Level.NETHER, nested)) {
            String id = Ui.Template.blockInstanceId(dimension, pos);
            assertTrue(UiIds.isValid(id), id);
            assertEquals(GlobalPos.of(dimension, pos), UiIds.parseBlock(id));
        }
        assertEquals("block:minecraft:the_nether/1,2,3", Ui.Template.blockInstanceId(Level.NETHER, new BlockPos(1, 2, 3)));
    }

    @Test
    @DisplayName("作る側が出さない形は断る")
    void otherShapesAreRefused() {
        for (String id : List.of(
                "block:1,2,3", // ディメンションの無い前の形
                "block:/1,2,3", "block:overworld/1,2,3", "block:Minecraft:overworld/1,2,3", "block:a:b:c/1,2,3",
                "block:minecraft:overworld/1,2", "block:minecraft:overworld/1,2,3,4", "block:minecraft:overworld/1,2,3,",
                "block:minecraft:overworld/+1,2,3", "block:minecraft:overworld/01,2,3", "block:minecraft:overworld/-0,2,3",
                "block:minecraft:overworld/99999999999,2,3", "block:minecraft:overworld", "block:", "screen_minecraft_overworld_1_2_3")) {
            assertNull(UiIds.parseBlock(id), id);
        }
        for (String id : List.of("", "a b", "<id>", "x".repeat(129), "a\nb")) assertFalse(UiIds.isValid(id), id);
        assertFalse(UiIds.isValidAction("buy:sword"), "名前と引数は、クライアントが分けて送る");
    }

    @Test
    @DisplayName("その人だけの ID は、人と名前ごとに違い、長い名前でも形を外れない")
    void personalIdsAreValidAndDistinct() {
        ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice"), bob = TestServerPlayerHelper.createMockPlayer("Bob");
        assertNotEquals(UiIds.personal("menu", alice), UiIds.personal("menu", bob));
        String one = UiIds.personal("x".repeat(300) + "1", alice), two = UiIds.personal("x".repeat(300) + "2", alice);
        assertTrue(UiIds.isValid(one), one);
        assertNotEquals(one, two);
        assertTrue(UiIds.isValid(UiIds.personal("名前 with spaces", alice)));
    }
}
