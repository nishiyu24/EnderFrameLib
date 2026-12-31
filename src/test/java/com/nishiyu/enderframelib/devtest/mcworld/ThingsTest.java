package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** 描くエンティティの選び方（{@link Things}）。 */
class ThingsTest {
    /** コピーのワールドは外の人の目の位置から始まるので、外の人の体は、目が離れるまで描かない（描くと、顔の内側で前がふさがる）。 */
    @Test
    void hidesTheOuterBodyUntilTheEyeLeavesIt() {
        AABB body = new AABB(-0.3, 64, -0.3, 0.3, 65.8, 0.3);
        assertTrue(Things.wraps(body, new Vec3(0, 65.62, 0)));
        assertTrue(Things.wraps(body, new Vec3(0.45, 65.62, 0)), "伸ばした腕の中");
        assertFalse(Things.wraps(body, new Vec3(1.2, 65.62, 0)));
        assertFalse(Things.wraps(body, new Vec3(0, 68, 0)), "真上から見下ろす");
    }
}
