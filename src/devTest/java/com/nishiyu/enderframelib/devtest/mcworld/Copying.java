package com.nishiyu.enderframelib.devtest.mcworld;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * ワールドのフォルダーをコピーする仕事 1 つ。別のスレッドで仮の場所へコピーし、コピーし終えた物だけを、サーバーのスレッドで本当の場所へ移す（{@link #finish}）ので、途中で
 * やめても落ちても、半端なコピーは開かれない。元のワールドは読むだけで、コピーする間はほかの Minecraft が開けないように、鍵のファイルを（書かずに）押さえておく。
 */
final class Copying {
    private static final String LOCK = "session.lock";
    /** コピーした後に残しておく空き（今のワールドが保存できなくなるのを防ぐ）。 */
    private static final long SPARE = 1L << 30;
    /** 元のワールドの中の、コピーしない所（そのワールド自身の中のワールドと、ほかのワールドのコピー）。 */
    private static final Path OURS = Path.of("dimensions", McWorld.NAMESPACE);

    private static final class Stopped extends IOException { }

    /** 試験だけが置く: 1 つコピーするたびに 1 枚取り、無くなると、そこで止まって待つ（ふだんは null）。 */
    @Nullable
    static volatile Semaphore turns;

    /** コピーする途中で、{@link #turns} を待って止まっている。 */
    static boolean held() {
        Semaphore t = turns;
        return t != null && t.hasQueuedThreads();
    }

    final Path from, to;
    /** 仮の置き場所。今のコピーを片付けるときも使う。前に落ちて残った物は、次にコピーするときに消す。 */
    private final Path work, part;
    private volatile long all, copied;
    private volatile boolean stop, done;
    /** コピーできなかった理由（コピーできれば null）。 */
    @Nullable
    private volatile String bad;

    private Copying(Path from, Path to, Path work) {
        this.from = from;
        this.to = to;
        this.work = work;
        part = work.resolve("part-" + System.nanoTime());
    }

    /** コピーし始める。 */
    static Copying start(Path from, Path to, Path work) {
        Copying c = new Copying(from, to, work);
        Errands.run(c::run);
        return c;
    }

    /** やめる（コピー途中の物は、別のスレッドで消す）。 */
    void cancel() {
        synchronized (part) {
            stop = true;
            if (done) Errands.run(() -> tidy(part));
        }
    }

    boolean cancelled() { return stop; }

    boolean done() { return done; }

    @Nullable String bad() { return bad; }

    String text() { return all == 0 ? "ワールドをコピーする用意をしています" : String.format(Locale.ROOT, "ワールドをコピーしています %d%%（%s / %s）", Math.min(99, copied * 100 / all), size(copied), size(all)); }

    static String size(long bytes) { return bytes < 1L << 30 ? String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0) : String.format(Locale.ROOT, "%.1f GB", bytes / 1073741824.0); }

    // ------------------------------------------------------------------ 別のスレッド

    private void run() {
        long t0 = System.nanoTime();
        try {
            wipe(work);
            hold(this::copy);
            LoggerFactory.getLogger(McWorld.NAMESPACE).info("{} をコピーした（{}、{} ms）", from.getFileName(), size(all), (System.nanoTime() - t0) / 1_000_000);
        } catch (Stopped e) {
            bad = "やめました";
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).error("{} をコピーできない", from, e);
            if (bad == null) bad = "ワールドをコピーできません（ログを見てください）";
        } finally {
            if (bad != null) tidy(part);
            synchronized (part) {
                done = true;
                if (stop) Errands.run(() -> tidy(part)); // コピーし終えてから、やめたと知った
            }
        }
    }

    private interface Task { void run() throws IOException; }

    /** 鍵のファイルを押さえて {@code task} をする。中身も日付も変えない。鍵のファイルが無いワールド（人からもらった物など）は、そのまま。 */
    private void hold(Task task) throws IOException {
        FileChannel channel;
        try {
            channel = FileChannel.open(from.resolve(LOCK), StandardOpenOption.WRITE);
        } catch (NoSuchFileException e) {
            task.run();
            return;
        }
        try (channel; FileLock lock = channel.tryLock()) {
            if (lock == null) throw refuse("ほかで開いています");
            task.run();
        } catch (OverlappingFileLockException e) {
            throw refuse("ほかで開いています");
        }
    }

    private IOException refuse(String why) {
        bad = why;
        return new IOException(why);
    }

    private void copy() throws IOException {
        long[] sum = {0};
        walk((file, size) -> sum[0] += size);
        Files.createDirectories(part);
        long room = Files.getFileStore(part).getUsableSpace() - SPARE;
        if (sum[0] > room) throw refuse("空きが足りません（要る " + size(sum[0]) + "、使える " + size(Math.max(0, room)) + "）");
        all = Math.max(1, sum[0]);
        walk((file, size) -> {
            Semaphore t = turns;
            try {
                if (t != null) t.acquire();
            } catch (InterruptedException e) {
                throw new Stopped();
            }
            Path at = part.resolve(from.relativize(file));
            Files.createDirectories(at.getParent());
            Files.copy(file, at);
            copied += size;
        });
    }

    private interface Each { void file(Path file, long size) throws IOException; }

    private void walk(Each each) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            /** Windows のジャンクションは、フォルダーとしてここへ来る。 */
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) throws IOException {
                if (a.isOther()) throw refuse("リンクが混ざっているのでコピーできません: " + from.relativize(dir));
                return from.relativize(dir).equals(OURS) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            /** リンクは、指す先がワールドの外かもしれないのでコピーしない（たどらずに、ここへ来る）。 */
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes a) throws IOException {
                if (stop) throw new Stopped();
                if (!a.isRegularFile()) throw refuse("リンクが混ざっているのでコピーできません: " + from.relativize(file));
                if (!file.equals(from.resolve(LOCK))) each.file(file, a.size());
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** 仮の置き場所の中の {@code folder} を消し、空になったら、仮の置き場所も消す。 */
    private void tidy(Path folder) {
        wipe(folder);
        work.toFile().delete();
    }

    /** {@code root} を中身ごと消す。消せない物は残す（次にコピーするときに、また試す）。 */
    static void wipe(Path root) {
        if (!Files.exists(root)) return;
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
                    file.toFile().delete();
                    return FileVisitResult.CONTINUE;
                }

                @Override public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException e) {
                    dir.toFile().delete();
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).warn("{} を消せない", root, e);
        }
    }

    // ------------------------------------------------------------------ サーバーのスレッド

    /** コピーし終えた物を、本当の場所へ移す（前のコピーは捨てる）。名前を替えるだけなので、大きさによらずすぐ終わる。 */
    void finish() throws IOException {
        Path old = work.resolve("old-" + System.nanoTime());
        Files.createDirectories(to.getParent());
        if (Files.exists(to)) Files.move(to, old);
        try {
            Files.move(part, to);
        } catch (IOException e) {
            if (Files.exists(old)) Files.move(old, to);
            throw e;
        }
        Errands.run(() -> tidy(old));
    }
}
