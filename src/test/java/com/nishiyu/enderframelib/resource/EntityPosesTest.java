package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

/** エンティティの向き（{@link EntityPose}）が、ページの値として運べること（EF14-2）。 */
class EntityPosesTest {
    @AfterEach
    void forget() { UIStateManager.clearAll(); }

    @Test
    void everyPoseSurvivesTheTrip() {
        for (EntityPose pose : List.of(EntityPose.TURNING, EntityPose.TURNING.withScale(0.1f), EntityPose.TURNING.asStill(), EntityPose.facing(-30.5f).withPitch(-90),
                EntityPose.facing(720).withScale(10).asStill())) assertEquals(pose, EntityPoses.read(EntityPoses.text(pose)));
    }

    /** 壊れた値（サーバーから来る）で、描画を止めない。 */
    @Test
    void whatCannotBeReadTurnsAsWithoutAPose() {
        for (String broken : new String[] {null, "", "1 2", "a b c still", "0 91 1 facing", "0 0 1e9 facing", "NaN 0 1 still", "0 0 NaN still"}) assertEquals(EntityPose.TURNING, EntityPoses.read(broken), broken);
    }

    @Test
    void numbersOutsideTheirRangeAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> EntityPose.facing(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> EntityPose.facing(0).withPitch(91));
        assertThrows(IllegalArgumentException.class, () -> EntityPose.facing(0).withScale(0));
        assertThrows(IllegalArgumentException.class, () -> EntityPoses.key(""));
    }

    /** サーバーが決めた向きは、ページの値と一緒に保存し、外せる。 */
    @Test
    void theServerKeepsItWithTheValues() {
        UIStateImpl state = (UIStateImpl) UIStateManager.getOrCreateState("mymod:panel", "mymod:guard");
        state.setEntityPose("guard", EntityPose.facing(30));
        assertEquals(EntityPose.facing(30), EntityPoses.read((String) state.get(EntityPoses.key("guard"))));
        UIStateImpl read = (UIStateImpl) UIStateManager.getOrCreateState("mymod:panel", "mymod:other");
        read.load(state.toCompoundTag());
        assertEquals(EntityPose.facing(30), EntityPoses.read((String) read.get(EntityPoses.key("guard"))));
        state.setEntityPose("guard", null);
        assertNull(state.get(EntityPoses.key("guard")));
    }
}
