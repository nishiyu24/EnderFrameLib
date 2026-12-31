package com.nishiyu.enderframelib.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公開（{@code api/}）と実装の境界の規則チェック。下流の MOD は {@code api/} だけを見てビルドする。
 *
 * <p>{@code api/} が実装の型を出すと、内部の変更が全て破壊的な変更になる。実装の側の公開の型には、使ってよいと読めないように内部の印を
 * 付ける（EF8-4。以前は付いている型と付いていない型があった）。</p>
 */
public class ApiBoundaryTest {

    private static final Path MAIN = Path.of("src/main/java/com/nishiyu/enderframelib");
    private static final Path API = MAIN.resolve("api");
    /** 型の宣言。1 つ目の組が前に付く印。型は行の頭から始まる（中の型は字下げがあるので当たらない）。 */
    private static final Pattern PUBLIC_TYPE = Pattern.compile("(?m)((?:^@.*\\R)*)^public (?:[a-z-]+ )*(?:@?interface|class|record|enum) (\\w+)");
    private static final Pattern IMPLEMENTATION = Pattern.compile("com\\.nishiyu\\.enderframelib\\.(?!api\\b)\\w+|io\\.github\\.bulixengine\\.(?:core|common)\\b");
    /** 誰でも書ける static の欄（前の行が 1 つ目の組）。 */
    private static final Pattern WRITABLE_STATIC = Pattern.compile("(?m)^(.*)\\R\\s+public static (?!final\\b)(?:volatile )?[\\w.<>, \\[\\]]+ (\\w+)\\s*[=;]");
    private static final Pattern PROTECTED_FIELD = Pattern.compile("(?m)^\\s+protected [\\w.<>, @?\\[\\]]+ (\\w+)\\s*[=;]");

    @Test
    void theApiDoesNotNameTheImplementation() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path file : sources(API)) {
            Matcher m = IMPLEMENTATION.matcher(code(file));
            while (m.find()) bad.add(API.relativize(file) + " → " + m.group());
        }
        assertEquals(List.of(), bad, "api の側に interface を置き、実装から入れる（EnderFrameAPI・ClientSupport と同じ形）");
    }

    @Test
    void everyPublicTypeOutsideTheApiIsMarkedInternal() throws IOException {
        List<String> bad = new ArrayList<>();
        int seen = 0;
        for (Path file : sources(MAIN)) {
            if (file.startsWith(API)) continue;
            Path info = file.resolveSibling("package-info.java");
            boolean marked = Files.exists(info) && code(info).contains("@ApiStatus.Internal");
            Matcher m = PUBLIC_TYPE.matcher(code(file));
            while (m.find()) {
                seen++;
                if (!marked && !m.group(1).contains("ApiStatus.Internal")) bad.add(MAIN.relativize(file).toString());
            }
        }
        assertTrue(seen > 100, "型の宣言を読めていない: " + seen);
        assertEquals(List.of(), bad, "パッケージの package-info.java に @ApiStatus.Internal を付ける。下流が使う型は api へ移す");
    }

    @Test
    void everyApiTypeSaysSinceWhenOrThatItIsInternal() throws IOException {
        List<String> bad = new ArrayList<>();
        int seen = 0;
        for (Path file : sources(API)) {
            Matcher m = PUBLIC_TYPE.matcher(code(file));
            while (m.find()) {
                seen++;
                if (!m.group(1).contains("@ApiStatus.AvailableSince") && !m.group(1).contains("@ApiStatus.Internal")) bad.add(m.group(2));
            }
        }
        assertTrue(seen > 25, "型の宣言を読めていない: " + seen);
        assertEquals(List.of(), bad);
    }

    @Test
    void theApiHasNoFieldsThatOthersCanWriteOrInherit() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path file : sources(API)) {
            String code = code(file);
            Matcher m = WRITABLE_STATIC.matcher(code);
            while (m.find()) if (!m.group(1).contains("@ApiStatus.Internal")) bad.add(API.relativize(file) + "#" + m.group(2));
            m = PROTECTED_FIELD.matcher(code);
            while (m.find()) bad.add(API.relativize(file) + "#" + m.group(1));
        }
        assertEquals(List.of(), bad, "static は登録と取り消しの口に、protected の欄はメソッドにする（公開した欄は名前も型も変えられない）");
    }

    private static List<Path> sources(Path root) throws IOException {
        try (Stream<Path> w = Files.walk(root)) {
            return w.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    /** コメントを除いた本文（Javadoc は実装の型に触れてよい）。 */
    private static String code(Path file) throws IOException {
        return Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }
}
