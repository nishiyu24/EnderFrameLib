package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 中のワールドの音の口（{@code Minecraft#soundManager} と入れ替える）。音は本物の口で鳴らすが、耳は外のワールドにあるので、中の目から見た向きと距離へ直した
 * {@link Heard} に包む。後から鳴る音（遅れて届く雷・エンティティに付いて動く音）も、頼まれたときに包むので同じに鳴る。
 */
final class InnerSounds extends SoundManager {
    /** 包んだ音 1 つ。目が動くと、鳴っている間も向きと距離が変わる。 */
    private final class Heard implements TickableSoundInstance {
        private final SoundInstance of;
        private boolean over;
        private long until = tick + WAIT;

        Heard(SoundInstance of) { this.of = of; }

        private float seen(int axis) {
            if (of.isRelative()) return (float) (axis == 0 ? of.getX() : axis == 1 ? of.getY() : of.getZ());
            Vec3 at = ear.getPosition();
            return new Vector3f((float) (of.getX() - at.x), (float) (of.getY() - at.y), (float) (of.getZ() - at.z)).rotate(new Quaternionf(ear.rotation()).conjugate()).get(axis);
        }

        @Override public double getX() { return seen(0); }

        @Override public double getY() { return seen(1); }

        @Override public double getZ() { return seen(2); }

        @Override public boolean isRelative() { return true; }

        @Override public boolean isStopped() { return over || of instanceof TickableSoundInstance t && t.isStopped(); }

        @Override public void tick() { if (of instanceof TickableSoundInstance t) t.tick(); }

        @Override public ResourceLocation getLocation() { return of.getLocation(); }

        @Nullable
        @Override public WeighedSoundEvents resolve(SoundManager manager) { return of.resolve(manager); }

        @Override public Sound getSound() { return of.getSound(); }

        @Override public SoundSource getSource() { return of.getSource(); }

        @Override public boolean isLooping() { return of.isLooping(); }

        @Override public int getDelay() { return of.getDelay(); }

        @Override public float getVolume() { return of.getVolume(); }

        @Override public float getPitch() { return of.getPitch(); }

        @Override public Attenuation getAttenuation() { return of.getAttenuation(); }

        @Override public boolean canStartSilent() { return of.canStartSilent(); }

        @Override public boolean canPlaySound() { return !over && of.canPlaySound(); }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) { return of.getStream(library, sound, looping); }
    }

    /** 頼まれてから鳴り始めるまで（遅れて届く雷など）と、繰り返しの合間を待つ長さ（刻み）。 */
    private static final int WAIT = 200;

    private final SoundManager real;
    private final Camera ear;
    /** 頼まれて、まだ鳴り終わっていない音。 */
    private final Map<SoundInstance, Heard> all = new IdentityHashMap<>();
    /** 頼まれた数（試し）。 */
    private int asked;
    private long tick;

    /** @param ear 中のワールドの目 */
    InnerSounds(Minecraft mc, Camera ear) {
        super(mc.options);
        this.real = mc.getSoundManager();
        this.ear = ear;
    }

    private Heard wrap(SoundInstance s) {
        asked++;
        return all.computeIfAbsent(s, Heard::new);
    }

    int asked() { return asked; }

    /** 今鳴っている音（試し）。 */
    List<SoundInstance> live() { return all.values().stream().filter(real::isActive).map(h -> (SoundInstance) h).toList(); }

    /** 今鳴っている音の、耳から見た場所（試し）。 */
    List<Vec3> heard() { return live().stream().map(h -> new Vec3(h.getX(), h.getY(), h.getZ())).toList(); }

    /** 1 刻み: 鳴り終えた音を忘れる。 */
    void forget() {
        tick++;
        for (Heard h : all.values()) if (real.isActive(h)) h.until = tick + WAIT;
        all.values().removeIf(h -> h.until < tick);
    }

    /** 中のワールドの音を全て止める。 */
    void hush() {
        for (Heard h : new ArrayList<>(all.values())) {
            h.over = true;
            real.stop(h);
        }
        all.clear();
    }

    // ------------------------------------------------------------------ 中の処理が呼ぶ口

    @Override public void play(SoundInstance s) { real.play(wrap(s)); }

    @Override public void playDelayed(SoundInstance s, int delay) { real.playDelayed(wrap(s), delay); }

    @Override public void queueTickingSound(TickableSoundInstance s) { real.queueTickingSound(wrap(s)); }

    @Override
    public void stop(SoundInstance s) {
        Heard h = all.remove(s);
        if (h == null) return;
        h.over = true;
        real.stop(h);
    }

    @Override
    public boolean isActive(SoundInstance s) {
        Heard h = all.get(s);
        return h != null && real.isActive(h);
    }

    @Override
    public void stop(@Nullable ResourceLocation id, @Nullable SoundSource from) {
        for (SoundInstance s : new ArrayList<>(all.keySet())) if ((id == null || id.equals(s.getLocation())) && (from == null || from == s.getSource())) stop(s);
    }

    @Override public void stop() { hush(); }

    @Nullable
    @Override public WeighedSoundEvents getSoundEvent(ResourceLocation id) { return real.getSoundEvent(id); }

    @Override public Collection<ResourceLocation> getAvailableSounds() { return real.getAvailableSounds(); }
}
