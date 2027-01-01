package com.nishiyu.enderframelib.api;

import org.jetbrains.annotations.ApiStatus;

import java.nio.charset.StandardCharsets;

/**
 * The file that the player chose with {@link com.nishiyu.enderframelib.api.client.EnderScreen#chooseFile}. Where it is stays unknown.
 *
 * @param name  the name of the file, without its folder
 * @param bytes what is in it
 */
@ApiStatus.AvailableSince("2.0")
public record ChosenFile(String name, byte[] bytes) {
    /** What is in the file, read as UTF-8. */
    public String text() {
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }
}
