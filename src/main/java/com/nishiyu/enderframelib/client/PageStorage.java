package com.nishiyu.enderframelib.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.nishiyu.enderframelib.EnderFrameLib;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * ページのスクリプトが残す値（{@code localStorage}。EF12-3）。MOD の名前空間ごとに分け、1 つのファイルに残す。同じ MOD のページは分け合い、ほかの MOD の
 * ページの分には届かない（Web で、同じサイトのページが分け合うのと同じ）。ページの論理の側（ページごとに違うスレッド）から使う。
 */
public final class PageStorage {
    /** ファイルの名前にしてよい名前空間（Minecraft の決まりと同じ字。{@code .} だけの名前は、フォルダーを指すので使わない）。 */
    private static final Pattern NAME = Pattern.compile("(?!\\.+$)[a-z0-9_.-]{1,64}");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    private final Path folder;
    /** ファイルに書く間の鍵。書く間も、ページは値を読み書きできる。 */
    private final Object writing = new Object();
    private final Map<String, KeptValues> open = new HashMap<>();
    private final Set<KeptValues> changed = new HashSet<>();

    public PageStorage(Path folder) { this.folder = folder; }

    /** ページのファイル {@code at}（{@code ns:ui/shop.html}）が使う値。どの MOD のページか分からなければ、残らない値。 */
    public synchronized KeptValues of(@Nullable String at) {
        String name = at == null || at.indexOf(':') < 0 ? "" : at.substring(0, at.indexOf(':'));
        return NAME.matcher(name).matches() ? open(name) : new KeptValues(new LinkedHashMap<>(), values -> { });
    }

    /** この MOD が残す値 {@code name}。名前空間に使えない字を前に付けるので、どのページからも届かない。 */
    synchronized KeptValues own(String name) { return open("~" + name); }

    private KeptValues open(String name) { return open.computeIfAbsent(name, n -> new KeptValues(read(n), this::changed)); }

    private Path file(String name) { return folder.resolve(name + ".json"); }

    private Map<String, String> read(String name) {
        Path file = file(name);
        try {
            Map<String, String> read = Files.exists(file) ? GSON.fromJson(Files.readString(file), new TypeToken<LinkedHashMap<String, String>>() {}) : null;
            if (read == null) return new LinkedHashMap<>();
            read.values().removeIf(v -> v == null);
            return read;
        } catch (IOException | JsonParseException e) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] the values that pages of '{}' kept in {} could not be read, so they start empty: {}", name, file, e.toString());
            return new LinkedHashMap<>();
        }
    }

    /** まだ書いていない値があるか。 */
    synchronized boolean changed() { return !changed.isEmpty(); }

    /** 変わった分をファイルに書く（裏のスレッドで、間を空けて。ゲームを終えるときは最後に 1 度）。 */
    public void write() {
        synchronized (writing) {
            Map<String, KeptValues> now = new HashMap<>();
            synchronized (this) {
                open.forEach((name, values) -> { if (changed.contains(values)) now.put(name, values); });
                changed.clear();
            }
            now.forEach((name, values) -> {
                try {
                    write(file(name), GSON.toJson(values.copy()));
                } catch (IOException e) {
                    EnderFrameLib.LOGGER.warn("[EnderFrameLib] the values that pages of '{}' keep could not be written: {}", name, e.toString());
                }
            });
        }
    }

    /** 書き終えた形だけを見せる（途中で落ちても、前のファイルが残る）。 */
    private void write(Path file, String text) throws IOException {
        Files.createDirectories(folder);
        Path part = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(part, text, StandardCharsets.UTF_8);
        try {
            Files.move(part, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private synchronized void changed(KeptValues values) { changed.add(values); }
}
