package com.nishiyu.enderframelib.devtest.compat.mc;

import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.NarratorStatus;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** 声を出さずに、読む文を渡すナレーター。 */
public final class Narration extends GameNarrator {
    private final Consumer<String> heard;

    public Narration(Consumer<String> heard) {
        super(Minecraft.getInstance());
        this.heard = heard;
    }

    @Override public void sayNow(String message) { if (!message.isEmpty()) heard.accept(message); }
    @Override public void say(Component message) { sayNow(message.getString()); }
    @Override public void sayChat(Component message) {}
    @Override public void updateNarratorStatus(NarratorStatus status) {}
    @Override public boolean isActive() { return true; }
    @Override public void clear() {}
}
