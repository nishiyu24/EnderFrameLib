package com.nishiyu.enderframelib.api;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.ApiStatus;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Which file {@link com.nishiyu.enderframelib.api.client.EnderScreen#chooseFile} asks the player for.
 *
 * <pre>{@code
 * chooseFile(FileChoice.of("json").withTitle(Component.translatable("mymod.import")), file -> load(file.text()));
 * }</pre>
 *
 * @param title      what the file is for, above the list
 * @param extensions the kinds of files that can be chosen, such as {@code json}. Empty for every file
 * @param mostBytes  the largest file that can be chosen, up to {@value #MOST_BYTES} bytes
 */
@ApiStatus.AvailableSince("2.0")
public record FileChoice(Component title, List<String> extensions, int mostBytes) {
    /** The largest size that can be asked for. */
    public static final int MOST_BYTES = 64 << 20;

    private static final int USUAL_BYTES = 8 << 20;

    /** @throws IllegalArgumentException when the size is outside of its range */
    public FileChoice {
        extensions = extensions.stream().map(e -> e.strip().toLowerCase(Locale.ROOT).replaceFirst("^\\.", "")).filter(e -> !e.isEmpty()).toList();
        if (mostBytes < 1 || mostBytes > MOST_BYTES) throw new IllegalArgumentException("the size is 1 to " + MOST_BYTES + " bytes, not " + mostBytes);
    }

    /** Files with one of these extensions, up to 8 MiB. Without an extension, every file. */
    public static FileChoice of(String... extensions) {
        return new FileChoice(Component.translatable("enderframelib.file.title"), Arrays.asList(extensions), USUAL_BYTES);
    }

    public FileChoice withTitle(Component title) { return new FileChoice(title, extensions, mostBytes); }

    public FileChoice withMostBytes(int mostBytes) { return new FileChoice(title, extensions, mostBytes); }

    /** Whether a file with this name is one of the kinds. */
    public boolean allows(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return extensions.isEmpty() || extensions.stream().anyMatch(e -> lower.endsWith("." + e));
    }
}
