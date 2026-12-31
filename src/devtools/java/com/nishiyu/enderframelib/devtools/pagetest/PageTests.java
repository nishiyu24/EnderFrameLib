package com.nishiyu.enderframelib.devtools.pagetest;

import com.google.gson.JsonParseException;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.Picture;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;

/**
 * フォルダーに置いたページの試験（{@code <名前>.json}）と、認めた絵（{@code <名前>/<絵>.png}）。動かして撮った絵は {@code results} に置く: 前と違えば、
 * 違う所を赤くした {@code <絵>.diff.png} も。見て、それでよければ {@link #accept} で、認めた絵にする。
 */
public final class PageTests {
    /**
     * 試験 1 つの結果。
     *
     * @param wrong 合わなかったこと（無ければ合格）
     */
    public record Result(String name, List<String> wrong) {
        public boolean good() { return wrong.isEmpty(); }
    }

    private static final String JSON = ".json", PNG = ".png", DIFF = ".diff.png";

    private final Path tests, results;

    public PageTests(Path tests, Path results) {
        this.tests = tests;
        this.results = results;
    }

    public Path tests() { return tests; }

    public Path results() { return results; }

    /** 試験の名前（順に。フォルダーが無ければ空）。 */
    public List<String> names() {
        if (!Files.isDirectory(tests)) return List.of();
        try (Stream<Path> files = Files.list(tests)) {
            return files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(JSON)).map(n -> n.substring(0, n.length() - JSON.length())).filter(n -> PageTest.NAME.matcher(n).matches()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 試験 {@code name} を動かす（裏のスレッド）。 */
    public Result run(String name) {
        List<String> wrong = new ArrayList<>();
        try {
            forget(name);
            PageTest test = PageTest.parse(name, Files.readString(tests.resolve(name + JSON)));
            new PageTestRun(test, (shot, taken) -> {
                String why = compare(test, shot, taken);
                if (why != null) wrong.add(why);
            }).run();
        } catch (PageHands.Missed | JsonParseException e) {
            wrong.add(e.getMessage());
        } catch (IOException | RuntimeException e) {
            DevTools.LOGGER.error("page test {} could not run", name, e);
            wrong.add("could not run: " + e);
        }
        return new Result(name, List.copyOf(wrong));
    }

    /** 撮った絵を置き、認めた絵と違えば、その文。 */
    private @Nullable String compare(PageTest test, String shot, Picture taken) {
        Path folder = results.resolve(test.name()), known = tests.resolve(test.name()).resolve(shot + PNG);
        try {
            taken.write(folder.resolve(shot + PNG));
            if (!Files.isRegularFile(known)) return shot + ": no accepted picture yet";
            Picture before = Picture.read(known);
            if (before.width() != taken.width() || before.height() != taken.height()) {
                return shot + ": the picture is " + taken.width() + " x " + taken.height() + ", but the accepted one is " + before.width() + " x " + before.height();
            }
            Picture.Difference d = taken.from(before, test.tolerance());
            if (d == null || d.pixels() <= test.allow()) return null;
            d.marked().write(folder.resolve(shot + DIFF));
            return shot + ": " + d.pixels() + " pixels differ, in " + d.width() + " x " + d.height() + " at (" + d.x() + ", " + d.y() + ")";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 前に撮った絵を消す（自分が置いた PNG だけ）。 */
    private void forget(String name) throws IOException {
        for (Path old : pictures(name)) Files.delete(old);
        if (Files.isDirectory(results.resolve(name))) try (Stream<Path> files = Files.list(results.resolve(name))) {
            for (Path old : files.filter(f -> f.toString().endsWith(DIFF)).toList()) Files.delete(old);
        }
    }

    /** 最後に動かして撮った絵。 */
    private List<Path> pictures(String name) throws IOException {
        Path folder = results.resolve(name);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(PNG) && !f.toString().endsWith(DIFF)).sorted().toList();
        }
    }

    /** {@code names} の試験で最後に撮った絵を、認めた絵にする。答えは、替えた絵の数。 */
    public int accept(List<String> names) throws IOException {
        int changed = 0;
        for (String name : names) {
            for (Path taken : pictures(name)) {
                Path known = tests.resolve(name).resolve(taken.getFileName());
                byte[] bytes = Files.readAllBytes(taken);
                if (Files.isRegularFile(known) && Picture.read(known).equals(Picture.read(taken))) continue;
                Files.createDirectories(known.getParent());
                Files.write(known, bytes);
                changed++;
            }
        }
        return changed;
    }
}
