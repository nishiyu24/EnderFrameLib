package com.nishiyu.enderframelib.devtest.mcworld;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.function.Consumer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/**
 * GPU の画素を、GPU を待たずに受け取る 1 回分（Minecraft のスレッドだけ）。中継のバッファへコピーするよう頼み、コピーし終えた印が立ってから読む。GL から直に読むと、
 * たまっている仕事が全て終わるまで止まる（低性能 PC で 1 回 30 ms）。
 */
final class Readback implements AutoCloseable {
    private final int buffer, pixels;
    private final long fence;

    /** @param copy 中継のバッファの初めから {@code pixels} 画素を {@code 0xAARRGGBB} で書く GL の命令（{@code GL_BGRA}・{@code GL_UNSIGNED_INT_8_8_8_8_REV}） */
    Readback(int pixels, Runnable copy) {
        this.pixels = pixels;
        buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, pixels * 4L, GL15.GL_STREAM_READ);
        copy.run();
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        fence = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
    }

    /** GPU がコピーし終えたか（待たない）。 */
    boolean ready() {
        int state = GL32.glClientWaitSync(fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0);
        return state == GL32.GL_ALREADY_SIGNALED || state == GL32.GL_CONDITION_SATISFIED;
    }

    /** 画素を読む（{@link #ready} の後）。読めなければ偽。 */
    boolean read(Consumer<IntBuffer> to) {
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
        ByteBuffer bytes = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, pixels * 4L, GL30.GL_MAP_READ_BIT);
        if (bytes != null) {
            to.accept(bytes.asIntBuffer());
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
        }
        GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        return bytes != null;
    }

    @Override
    public void close() {
        GL32.glDeleteSync(fence);
        GL15.glDeleteBuffers(buffer);
    }
}
