package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.media.ImageNames;
import com.nishiyu.enderframelib.dom.TemplateText;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageNames;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 1 つのページが読んだファイル（EF6-1）: ページの HTML と、{@code <link>}・{@code @import} の CSS、{@code <script src>}。もう 1 度読むと違う本文になるものを答える。本文は持たず、
 * 長さとハッシュだけを覚える。どのスレッドからでもよい。
 */
public final class PageFiles {
    /** ページの HTML の鍵（CSS の鍵は、ページに書いてある名前）。 */
    private static final String PAGE = "";

    private record Read(Supplier<@Nullable String> file, long print) {}

    /**
     * 変わったファイル。
     *
     * @param page   ページの HTML（か、ページが動かしたスクリプト）が変わったか
     * @param styles 変わった CSS の名前
     */
    public record Changes(boolean page, Set<String> styles) {
        public boolean any() {
            return page || !styles.isEmpty();
        }
    }

    /**
     * ページが使っているファイル 1 つ。
     *
     * @param written ページに書いてある名前（ページの HTML なら空）
     * @param file    ファイルの名前と本文
     */
    public record Used(String written, SourcedText file) {}

    /**
     * まだファイルに書いていない書き替え（EF13-1）。
     *
     * @param written ページに書いてあるファイルの名前（ページの HTML なら空）
     * @param at      ファイルの名前（Java が作った HTML なら null）
     * @param from    ファイルの本文
     * @param to      書き替えた本文
     */
    public record Rewritten(String written, @Nullable String at, String from, String to) {}

    private final Map<String, Read> read = new ConcurrentHashMap<>();
    /** 書き替え（鍵は {@link #read} と同じ）。ページを読み直すか、元のファイルが変わると、捨てる。 */
    private final Map<String, Rewritten> rewritten = new ConcurrentHashMap<>();
    /** サーバーが本文を送った、フォルダーの CSS の名前（{@link #style} では読まない）。 */
    private final Set<String> sent = ConcurrentHashMap.newKeySet();
    private final PageProblems problems;
    private final WorkTimes work;
    /** ページか CSS を読むたびに進む数（書くのは論理の側だけ）。 */
    private volatile int version;
    /** Java が作った HTML（ファイルから読んだページなら空）。 */
    private volatile String made = "";
    /** 読んだものが全て手元のものなら手元（EF10-4）。1 つでもサーバーのものなら、次のページを読むまでサーバー。 */
    private volatile PageOrigin origin = PageOrigin.SERVER;
    /** 動かしたスクリプトのファイル。変わったら、ページごと読み直す。 */
    private final Set<String> scripts = ConcurrentHashMap.newKeySet();
    /** ページの HTML を読んだファイルの名前（{@link SourcedText#at}）と、サーバーが送ったページか。 */
    private volatile @Nullable String at;
    private volatile boolean served;
    /** つないでいるサーバーが、このゲームの中で動いているか（置いたページのフォルダーが、サーバーと同じ）。 */
    private final BooleanSupplier serverIsHere;

    /**
     * @param problems 無いファイルを知らせる先
     * @param work     読むのに掛かった時間を知らせる先
     */
    public PageFiles(PageProblems problems, WorkTimes work) { this(problems, work, () -> Loader.server() != null); }

    PageFiles(PageProblems problems, WorkTimes work, BooleanSupplier serverIsHere) {
        this.problems = problems;
        this.work = work;
        this.serverIsHere = serverIsHere;
    }

    PageOrigin origin() { return origin; }

    /** 新しいページを読んだ。{@code file} は HTML を読んだ所（Java が作った HTML なら null）。 */
    void opened(@Nullable Supplier<@Nullable String> file, SourcedText page) {
        read.clear();
        scripts.clear();
        rewritten.clear();
        sent.clear();
        origin = page.origin();
        at = page.at();
        served = false;
        made = file == null ? page.text() : "";
        problems.clear();
        if (file != null) read.put(PAGE, new Read(file, print(page.text())));
        version++;
    }

    /** サーバーのページに替わる（文書へ当てる前に呼ぶ）。HTML を読み直すのはサーバー。{@code from} は、サーバーが読んだファイルの名前（無ければ null）。 */
    void servedByServer(@Nullable String from) {
        origin = PageOrigin.SERVER;
        at = from;
        served = true;
        made = "";
        problems.clear();
        read.remove(PAGE);
        version++;
    }

    /**
     * ページの CSS かスクリプト {@code name} の本文（{@code View.Builder#resources}。無ければ null）。サーバーのページの {@code pages:…} はサーバーのフォルダーの物で、
     * サーバーがページと一緒に送っている。同じ名前の、プレイヤーのファイルを混ぜない。
     */
    public @Nullable String style(String name) {
        if (TemplateText.waits(name)) return ""; // 値が入る前の名前（テーマの切り替えの {{theme}}）。入ると、本当の名前で呼ばれる
        String from = at;
        if (served && PageFolder.names(PageNames.from(from, name))) {
            if (serverIsHere.getAsBoolean() && sent.add(name)) version++;
            return null;
        }
        SourcedText css = work.timed(WorkPart.FILE, name, () -> McResourceText.find(from, name));
        read.put(name, new Read(() -> McResourceText.find(from, name).text(), print(css.text())));
        version++;
        if (css.isEmpty()) {
            if (problems.add(ProblemKind.FILE, name.trim(), "")) EnderFrameLib.LOGGER.warn("Resource not found: {}{}", name.trim(), from == null ? "" : " (used by " + from + ")");
            return null;
        }
        problems.fixed(ProblemKind.FILE, name.trim());
        if (css.origin() == PageOrigin.SERVER) origin = PageOrigin.SERVER;
        return shown(name, css).text();
    }

    /** {@link #style} で読んだ {@code name} を、スクリプトとして動かす。 */
    void script(String name) { scripts.add(name); }

    /** ページ {@code page} に書いてある画像の名前の読み方。サーバーのページなら、ここに無い画像をサーバーに頼む（EF11-5）。 */
    public ImageNames images(String page) {
        return new ImageNames() {
            /** 取り寄せている画像と、待ち始めた時刻（測っている間だけ）。 */
            private final Map<String, Long> waiting = new ConcurrentHashMap<>();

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

            @Override
            public void missing(String src) { problems.add(ProblemKind.IMAGE, src, ""); }

            @Override public <T> T reading(String name, Supplier<T> read) { return work.timed(WorkPart.PICTURE, name, read); }

            @Override
            public void waits(String src) {
                long from = work.now();
                if (from != 0) waiting.putIfAbsent(src, from);
            }

            @Override
            public void arrived(Predicate<String> stillWaiting) {
                waiting.forEach((src, from) -> { if (!stillWaiting.test(src) && waiting.remove(src, from)) work.end(WorkPart.IMAGE, src, from); });
            }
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
            if (!read.replace(e.getKey(), before, new Read(before.file, print(now)))) continue; // 見ている間に、ページが読み直した
            if (e.getKey().equals(PAGE) || scripts.contains(e.getKey())) page = true;
            else styles.add(e.getKey());
        }
        return new Changes(page, styles);
    }

    /**
     * ページが使っているファイルを、今の中身で（初めがページの HTML）。サーバーのページの HTML は、ここにも同じファイルがあるときだけ。ファイルを読み直す
     * ので、エラーを調べるときだけ呼ぶ。
     */
    public List<Used> used() {
        String from = at;
        List<Used> all = new ArrayList<>();
        all.add(page());
        Set<String> names = new TreeSet<>(read.keySet());
        names.addAll(sent);
        for (String name : names) if (!name.equals(PAGE)) all.add(new Used(name, shown(name, McResourceText.find(from, name))));
        return all;
    }

    /** {@link #used} の初めの、ページの HTML だけ。 */
    public Used page() {
        String from = at;
        Read page = read.get(PAGE);
        String html = page != null ? page.file.get() : made;
        return new Used(PAGE, shown(PAGE, served && from != null ? McResourceText.find(from) : new SourcedText(html == null ? "" : html, origin, from)));
    }

    // ------------------------------------------------------------------ 書き替え（開発のツール。EF13-1・EF13-9）

    /** {@code file} の代わりに見せる本文。書き替えた後でファイルが変わっていれば、ファイルの方を見せる。 */
    private SourcedText shown(String written, SourcedText file) {
        Rewritten to = rewritten.get(written);
        if (to == null) return file;
        if (to.from.equals(file.text())) return new SourcedText(to.to, file.origin(), file.at());
        rewritten.remove(written, to);
        return file;
    }

    /**
     * {@link #used} のファイル {@code file} を、本文が {@code text} であるかのように扱う。ファイルには書かない。ページに出すのは、呼んだ側。元の本文に
     * 戻せば、書き替えていないのと同じ。
     */
    public void rewrite(Used file, String text) {
        Rewritten before = rewritten.get(file.written);
        String from = before != null ? before.from : file.file.text();
        if (from.equals(text)) rewritten.remove(file.written);
        else rewritten.put(file.written, new Rewritten(file.written, file.file.at(), from, text));
        version++;
    }

    /** まだファイルに書いていない書き替え（名前の順）。 */
    public List<Rewritten> rewritten() { return rewritten.values().stream().sorted(Comparator.comparing(Rewritten::written)).toList(); }

    /** {@code done} をファイルに書いた。このページにはもう出ているので、見張りに変わったと言わせない（ページを読み直すと、打った文字が消える）。 */
    public void saved(Rewritten done) {
        rewritten.remove(done.written, done);
        read.computeIfPresent(done.written, (name, before) -> new Read(before.file, print(done.to)));
        version++;
    }

    /** ページのファイル（{@code ns:enderframe_ui/shop.html}。Java が作った HTML なら null）。 */
    public @Nullable String at() { return at; }

    /** ページか CSS を読み直すたびに替わる数（{@link #used} の答えが替わったかを知る）。 */
    public int version() { return version; }

    /** 動かしたスクリプトか（{@link Used#written}）。 */
    public boolean isScript(String written) { return scripts.contains(written); }

    private static long print(String text) {
        return (long) text.length() << 32 | Integer.toUnsignedLong(text.hashCode());
    }
}
