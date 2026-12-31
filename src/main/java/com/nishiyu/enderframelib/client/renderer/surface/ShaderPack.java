package com.nishiyu.enderframelib.client.renderer.surface;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;

/**
 * Iris のシェーダーパックがワールドを描いているか（EF7-2）。Iris の公開 API（{@code IrisApi}）を名前で引くので、Iris は要らず、入っていなければ
 * いつも {@code false}。
 */
public final class ShaderPack {
    private static final BooleanSupplier IN_USE = find("net.irisshaders.iris.api.v0.IrisApi");

    private ShaderPack() {}

    public static boolean inUse() {
        return IN_USE.getAsBoolean();
    }

    /** {@code api} という名前の {@code IrisApi} に聞く口。無い・形が違うなら、いつも {@code false}。 */
    static BooleanSupplier find(String api) {
        MethodHandle inUse;
        try {
            Class<?> type = Class.forName(api, false, ShaderPack.class.getClassLoader());
            Object iris = MethodHandles.publicLookup().findStatic(type, "getInstance", MethodType.methodType(type)).invoke();
            inUse = MethodHandles.publicLookup().findVirtual(type, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(iris);
        } catch (ClassNotFoundException e) {
            return () -> false;
        } catch (Throwable t) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] cannot ask Iris whether a shader pack is in use", t);
            return () -> false;
        }
        return () -> {
            try {
                return (boolean) inUse.invokeExact();
            } catch (Throwable t) {
                return false;
            }
        };
    }
}
