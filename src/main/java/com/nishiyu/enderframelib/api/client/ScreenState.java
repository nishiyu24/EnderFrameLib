package com.nishiyu.enderframelib.api.client;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The values that the page of an {@link EnderScreen} shows, by key: {@code data-bind}, {@code data-model}, {@code data-if},
 * {@code data-class}, {@code data-for} and {@code {{key}}}. They live on the client only.
 *
 * <p>There is one set of values for each instance id. The values the server sets on its {@code UIState}, the text typed
 * into a field that has an {@code id} and {@code data-model}, and the values of another screen, HUD or surface with the
 * same instance id are all here, and the last writer wins. The values a screen has set are kept when it is closed and
 * shown again.</p>
 *
 * <p>Values may be changed from any thread. The page shows them from the next frame.</p>
 */
@ApiStatus.AvailableSince("2.0")
@ApiStatus.NonExtendable
public interface ScreenState {

    /**
     * Sets a value. {@code null} is shown as an empty text. An {@code ItemStack} becomes the text of the item, for
     * {@code <img src="item:{{key}}">} ({@link com.nishiyu.enderframelib.api.ItemText}). This is the same for {@link #bind}.
     */
    ScreenState set(String key, @Nullable Object value);

    /** Sets the rows of a {@code data-for} or {@code data-list}. */
    ScreenState setList(String key, @Nullable List<Map<String, String>> rows);

    /** Removes a value and the rows with this key. */
    ScreenState remove(String key);

    /**
     * Reads the value from {@code supplier} before every frame, on the Minecraft thread. Call it in
     * {@code registerWebActions}: the bindings are dropped each time the page is read, and when the screen is closed. They
     * stay while another screen covers this one.
     */
    ScreenState bind(String key, Supplier<?> supplier);

    /**
     * Calls {@code listener} on the Minecraft thread when the value of a key changes through {@link #set}, a field with
     * {@code data-model} or the server. Call it in {@code registerWebActions}: it ends like {@link #bind}.
     * When a value changes again before the call, only the last one is told.
     */
    ScreenState watch(String key, Consumer<String> listener);

    /** The value as text, or {@code ""} when there is none. */
    String get(String key);

    /** The value as a number, or {@code fallback} when there is none or it is not a number. */
    int getInt(String key, int fallback);

    /** The value as a number, or {@code fallback} when there is none or it is not a number. */
    float getFloat(String key, float fallback);

    /** Whether the value is {@code true} or {@code 1}. */
    boolean getBoolean(String key);
}
