package com.nishiyu.enderframelib.client.renderer.surface;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;

/** Iris の公開 API を名前で引く口（EF7-2）。 */
class ShaderPackTest {

    /** Iris の {@code IrisApi} と同じ形。 */
    public interface FakeIris {
        FakeIris INSTANCE = new FakeIris() {};
        boolean[] ON = {false};

        static FakeIris getInstance() { return INSTANCE; }

        default boolean isShaderPackInUse() { return ON[0]; }
    }

    /** 形の違う版。 */
    public interface OtherIris {
        static OtherIris getInstance() { return new OtherIris() {}; }
    }

    @Test
    void asksIrisEveryTime() {
        BooleanSupplier inUse = ShaderPack.find(FakeIris.class.getName());
        assertFalse(inUse.getAsBoolean());
        FakeIris.ON[0] = true;
        assertTrue(inUse.getAsBoolean(), "遊んでいる間にシェーダーを入れた");
        FakeIris.ON[0] = false;
        assertFalse(inUse.getAsBoolean());
    }

    @Test
    void withoutIrisOrWithAnotherShapeThereIsNoShaderPack() {
        assertFalse(ShaderPack.inUse(), "この試験に Iris は無い");
        assertFalse(ShaderPack.find("no.such.Iris").getAsBoolean());
        assertFalse(ShaderPack.find(OtherIris.class.getName()).getAsBoolean());
    }
}
