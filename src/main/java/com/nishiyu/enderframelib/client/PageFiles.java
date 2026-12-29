package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.resource.McResourceText;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 1 つの頁が読んだファイル（EF6-1）: 頁の HTML と、{@code <link>}・{@code @import} の CSS。もう 1 度読むと違う本文になるものを答える。本文は持たず、
 * 長さとハッシュだけを覚える。どのスレッドからでもよい。
 */
public final class PageFiles {
    /** 頁の HTML の鍵（CSS の鍵は、頁に書いてある名前）。 */
    private static final String PAGE = "";

    private record Read(Supplier<@Nullable String> file, long print) {}

    /**
     * 変わったファイル。
     *
     * @param page   頁の HTML が変わったか
     * @param styles 変わった CSS の名前
     */
    public record Changes(boolean page, Set<String> styles) {
        public boolean any() {
            return page || !styles.isEmpty();
        }
    }

    private final Map<String, Read> read = new ConcurrentHashMap<>();

    /** 新しい頁を読んだ。{@code file} は HTML を読んだ所（Java が作った HTML なら null）。 */
    void opened(@Nullable Supplier<@Nullable String> file, String html) {
        read.clear();
        if (file != null) read.put(PAGE, new Read(file, print(html)));
    }

    /** サーバーの頁に替わった。HTML を読み直すのはサーバー。 */
    void servedByServer() {
        read.remove(PAGE);
    }

    /** 頁の CSS {@code name} の本文（{@code View.Builder#resources}。無ければ null）。 */
    @Nullable String style(String name) {
        String text = McResourceText.read(name);
        read.put(name, new Read(() -> McResourceText.find(name), print(text)));
        return text.isEmpty() ? null : text;
    }

    /** 前に見たときから変わったファイル。1 つの変化は 1 度だけ答える。今読めないもの（消えた・書いている途中）は、変わっていないとみなす。 */
    public Changes changes() {
        boolean page = false;
        Set<String> styles = new HashSet<>();
        for (Map.Entry<String, Read> e : read.entrySet()) {
            Read before = e.getValue();
            String now = before.file.get();
            if (now == null || now.isEmpty() || print(now) == before.print) continue;
            if (!read.replace(e.getKey(), before, new Read(before.file, print(now)))) continue; // 見ている間に、頁が読み直した
            if (e.getKey().equals(PAGE)) page = true;
            else styles.add(e.getKey());
        }
        return new Changes(page, styles);
    }

    private static long print(String text) {
        return (long) text.length() << 32 | Integer.toUnsignedLong(text.hashCode());
    }
}
