package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.media.ImageNames;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageNames;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 1 つの頁が読んだファイル（EF6-1）: 頁の HTML と、{@code <link>}・{@code @import} の CSS、{@code <script src>}。もう 1 度読むと違う本文になるものを答える。本文は持たず、
 * 長さとハッシュだけを覚える。どのスレッドからでもよい。
 */
public final class PageFiles {
    /** 頁の HTML の鍵（CSS の鍵は、頁に書いてある名前）。 */
    private static final String PAGE = "";

    private record Read(Supplier<@Nullable String> file, long print) {}

    /**
     * 変わったファイル。
     *
     * @param page   頁の HTML（か、頁が動かしたスクリプト）が変わったか
     * @param styles 変わった CSS の名前
     */
    public record Changes(boolean page, Set<String> styles) {
        public boolean any() {
            return page || !styles.isEmpty();
        }
    }

    private final Map<String, Read> read = new ConcurrentHashMap<>();
    /** 読んだものが全て手元のものなら手元（EF10-4）。1 つでもサーバーのものなら、次の頁を読むまでサーバー。 */
    private volatile PageOrigin origin = PageOrigin.SERVER;
    /** 動かしたスクリプトのファイル。変わったら、頁ごと読み直す。 */
    private final Set<String> scripts = ConcurrentHashMap.newKeySet();
    /** 頁の HTML を読んだファイルの名前（{@link SourcedText#at}）と、サーバーが送った頁か。 */
    private volatile @Nullable String at;
    private volatile boolean served;
    /** つないでいるサーバーが、このゲームの中で動いているか（置いた頁のフォルダーが、サーバーと同じ）。 */
    private final BooleanSupplier serverIsHere;

    public PageFiles() { this(() -> Loader.server() != null); }

    PageFiles(BooleanSupplier serverIsHere) { this.serverIsHere = serverIsHere; }

    PageOrigin origin() { return origin; }

    /** 新しい頁を読んだ。{@code file} は HTML を読んだ所（Java が作った HTML なら null）。 */
    void opened(@Nullable Supplier<@Nullable String> file, SourcedText page) {
        read.clear();
        scripts.clear();
        origin = page.origin();
        at = page.at();
        served = false;
        if (file != null) read.put(PAGE, new Read(file, print(page.text())));
    }

    /** サーバーの頁に替わる（文書へ当てる前に呼ぶ）。HTML を読み直すのはサーバー。{@code from} は、サーバーが読んだファイルの名前（無ければ null）。 */
    void servedByServer(@Nullable String from) {
        origin = PageOrigin.SERVER;
        at = from;
        served = true;
        read.remove(PAGE);
    }

    /**
     * 頁の CSS かスクリプト {@code name} の本文（{@code View.Builder#resources}。無ければ null）。サーバーの頁の {@code pages:…} はサーバーのフォルダーの物で、
     * サーバーが頁と一緒に送っている。同じ名前の、遊ぶ人のファイルを混ぜない。
     */
    public @Nullable String style(String name) {
        String from = at;
        if (served && PageFolder.names(PageNames.from(from, name))) return null;
        SourcedText css = McResourceText.find(from, name);
        read.put(name, new Read(() -> McResourceText.find(from, name).text(), print(css.text())));
        if (css.isEmpty()) {
            EnderFrameLib.LOGGER.warn("Resource not found: {}", name.trim());
            return null;
        }
        if (css.origin() == PageOrigin.SERVER) origin = PageOrigin.SERVER;
        return css.text();
    }

    /** {@link #style} で読んだ {@code name} を、スクリプトとして動かす。 */
    void script(String name) { scripts.add(name); }

    /** 頁 {@code page} に書いてある画像の名前の読み方。サーバーの頁なら、ここに無い画像をサーバーに頼む（EF11-5）。 */
    public ImageNames images(String page) {
        return new ImageNames() {
            @Override
            public @Nullable String here(String src) {
                String full = PageNames.from(at, src);
                return onlyAtServer(full) ? null : full;
            }

            @Override
            public @Nullable String atServer(String src) {
                String full = served ? PageNames.from(at, src) : null;
                boolean asks = full != null && full.indexOf(':') > 0 && full.length() <= RequestImageC2SPacket.MOST_NAME && PageNames.isImage(full);
                return asks && (!PageFolder.names(full) || onlyAtServer(full)) ? full : null;
            }

            @Override
            public String page() { return page; }
        };
    }

    /** サーバーのフォルダーの物で、そのフォルダーがここには無いか。 */
    private boolean onlyAtServer(String full) { return served && PageFolder.names(full) && !serverIsHere.getAsBoolean(); }

    /** 前に見たときから変わったファイル。1 つの変化は 1 度だけ答える。今読めないもの（消えた・書いている途中）は、変わっていないとみなす。 */
    public Changes changes() {
        boolean page = false;
        Set<String> styles = new HashSet<>();
        for (Map.Entry<String, Read> e : read.entrySet()) {
            Read before = e.getValue();
            String now = before.file.get();
            if (now == null || now.isEmpty() || print(now) == before.print) continue;
            if (!read.replace(e.getKey(), before, new Read(before.file, print(now)))) continue; // 見ている間に、頁が読み直した
            if (e.getKey().equals(PAGE) || scripts.contains(e.getKey())) page = true;
            else styles.add(e.getKey());
        }
        return new Changes(page, styles);
    }

    private static long print(String text) {
        return (long) text.length() << 32 | Integer.toUnsignedLong(text.hashCode());
    }
}
