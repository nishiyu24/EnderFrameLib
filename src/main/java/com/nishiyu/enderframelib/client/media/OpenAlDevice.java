package com.nishiyu.enderframelib.client.media;

import java.nio.ByteBuffer;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

/** Minecraft が開いている音の装置（描画のスレッドで使う）。 */
public final class OpenAlDevice implements AudioDevice {
    public static final OpenAlDevice INSTANCE = new OpenAlDevice();

    private int opened;

    private OpenAlDevice() {}

    /** Minecraft が装置を開いた・開き直した。前の番号は、装置と一緒に無くなった。 */
    public void reopened() { opened++; }

    @Override public int opened() { return opened; }

    @Override
    public boolean buffers(int[] ids) {
        try {
            AL10.alGetError();
            AL10.alGenBuffers(ids);
            return AL10.alGetError() == AL10.AL_NO_ERROR;
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    @Override public void fill(int buffer, int format, ByteBuffer pcm, int rate) { AL10.alBufferData(buffer, format, pcm, rate); }

    @Override public void deleteBuffer(int buffer) { if (AL10.alIsBuffer(buffer)) AL10.alDeleteBuffers(buffer); }

    @Override
    public int source() {
        int s = AL10.alGenSources();
        AL10.alSourcef(s, AL10.AL_PITCH, 1.0F);
        AL10.alSourcef(s, AL10.AL_ROLLOFF_FACTOR, 2.0F);
        AL10.alSourcei(s, AL11.AL_DISTANCE_MODEL, AL11.AL_LINEAR_DISTANCE_CLAMPED);
        return s;
    }

    @Override
    public void deleteSource(int source) {
        if (!AL10.alIsSource(source)) return;
        empty(source);
        AL10.alDeleteSources(source);
    }

    @Override public void queue(int source, int buffer) { AL10.alSourceQueueBuffers(source, buffer); }

    @Override public int queued(int source) { return AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED); }

    @Override public int played(int source) { return AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED); }

    @Override public int unqueue(int source) { return AL10.alSourceUnqueueBuffers(source); }

    @Override public boolean playing(int source) { return AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING; }

    @Override public void play(int source) { AL10.alSourcePlay(source); }

    @Override public void pause(int source) { AL10.alSourcePause(source); }

    @Override
    public void empty(int source) {
        AL10.alSourceStop(source);
        AL10.alSourcei(source, AL10.AL_BUFFER, 0);
    }

    @Override
    public void place(int source, @Nullable BlockPos at, float gain) {
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, at == null ? 1 : 0);
        if (at == null) AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f);
        else AL10.alSource3f(source, AL10.AL_POSITION, at.getX() + 0.5f, at.getY() + 0.5f, at.getZ() + 0.5f);
        AL10.alSourcef(source, AL10.AL_GAIN, gain);
    }
}
