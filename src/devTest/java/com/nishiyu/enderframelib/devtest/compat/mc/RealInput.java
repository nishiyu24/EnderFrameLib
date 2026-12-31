package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** 本物のマウスとキーボード。 */
public final class RealInput {
    private RealInput() {}

    /** 窓が前にあっても、本物の入力を受けない（描画のスレッドで呼ぶ）。スクリプトの間に人が触ると、視点が動くため。 */
    public static void detach() {
        long window = Minecraft.getInstance().getWindow().getWindow();
        GLFW.glfwSetCursorPosCallback(window, null);
        GLFW.glfwSetMouseButtonCallback(window, null);
        GLFW.glfwSetScrollCallback(window, null);
        GLFW.glfwSetKeyCallback(window, null);
        GLFW.glfwSetCharModsCallback(window, null);
        GLFW.glfwSetCharCallback(window, null);
    }
}
