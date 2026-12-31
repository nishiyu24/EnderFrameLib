package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Field;
import java.util.function.Supplier;
import org.joml.Matrix4f;

/** ゲームの窓を開かずに、ワールドを描いている最中の射影にする。 */
public final class TestProjection {

    private TestProjection() {}

    /** 縦の視野角 {@code fov} 度でワールドを描いている間に {@code task} を走らせる。射影は描画のスレッドだけが読めるので、今のスレッドをそれにする。 */
    public static <T> T with(double fov, Supplier<T> task) {
        try {
            Field thread = RenderSystem.class.getDeclaredField("renderThread");
            thread.setAccessible(true);
            Object owner = thread.get(null);
            thread.set(null, Thread.currentThread());
            Matrix4f projection = RenderSystem.getProjectionMatrix(), before = new Matrix4f(projection);
            try {
                projection.setPerspective((float) Math.toRadians(fov), 16 / 9f, 0.05f, 1536);
                return task.get();
            } finally {
                projection.set(before);
                thread.set(null, owner);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
