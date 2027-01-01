package com.nishiyu.enderframelib.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.lang.model.element.Modifier;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * API の一覧（{@code docs/api.html}）と、公開の API（{@code api/} の、{@code @ApiStatus.Internal} の無い型と口）が、過不足なく合う（EF13-6）。口は、名前と
 * 引数の数で見る。上の型の口を上書きした物（{@code @Override}）は、一覧に無くてもよい。
 */
class ApiListTest {
    private static final Path API = Path.of("src/main/java/com/nishiyu/enderframelib/api");
    /** 見出しに型の名前がある節の、表の 1 列目。{@code open(player, ui)}・{@code new Hologram(…)}・{@code BUCKET} の形。 */
    private static final Pattern ENTRY = Pattern.compile("(?:new )?(\\w+)(?:\\((.*)\\))?");

    /** 上の型の口を上書きした物の印。一覧に書いてもよいが、無くてもよい。 */
    private static final String OPTIONAL = "~";

    /** 型の名前 → その口（{@code 名前/引数の数}。定数は名前だけ）。 */
    private static Map<String, Set<String>> written() throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager files = javac.getStandardFileManager(null, null, null); Stream<Path> sources = Files.walk(API)) {
            List<Path> all = sources.filter(p -> p.toString().endsWith(".java") && !p.endsWith("package-info.java")).toList();
            JavacTask task = (JavacTask) javac.getTask(null, files, null, List.of("-proc:none"), null, files.getJavaFileObjectsFromPaths(all));
            for (CompilationUnitTree file : task.parse()) for (Tree type : file.getTypeDecls()) if (type instanceof ClassTree c) add(c, false, "", out);
        }
        return out;
    }

    private static boolean has(ModifiersTree modifiers, String annotation) { return modifiers.getAnnotations().stream().anyMatch(a -> a.getAnnotationType().toString().endsWith(annotation)); }

    private static boolean isOpen(ModifiersTree modifiers, boolean open) {
        return !has(modifiers, "Internal") && (modifiers.getFlags().contains(Modifier.PUBLIC) || modifiers.getFlags().contains(Modifier.PROTECTED) || open && !modifiers.getFlags().contains(Modifier.PRIVATE));
    }

    /** @param open 書かなくても公開になる所（インターフェースの中）か */
    private static void add(ClassTree type, boolean open, String outer, Map<String, Set<String>> out) {
        if (!isOpen(type.getModifiers(), open)) return;
        String name = outer + type.getSimpleName();
        boolean inside = type.getKind() == Tree.Kind.INTERFACE || type.getKind() == Tree.Kind.ANNOTATION_TYPE, record = type.getKind() == Tree.Kind.RECORD;
        Set<String> entries = new TreeSet<>();
        List<String> parts = new ArrayList<>();
        for (Tree member : type.getMembers()) {
            if (member instanceof ClassTree c) add(c, inside, name + ".", out);
            if (member instanceof MethodTree m && isOpen(m.getModifiers(), inside)) {
                boolean constructor = m.getName().contentEquals("<init>");
                entries.add((has(m.getModifiers(), "Override") ? OPTIONAL : "") + (constructor ? type.getSimpleName() : m.getName()) + "/" + m.getParameters().size());
            }
            if (member instanceof VariableTree v) {
                if (record && !v.getModifiers().getFlags().contains(Modifier.STATIC)) parts.add(v.getName().toString());
                else if (type.getKind() == Tree.Kind.ENUM ? v.getInitializer() != null : isOpen(v.getModifiers(), inside)) entries.add(v.getName().toString());
            }
        }
        if (record) { // 部品は、作るときの引数の並びで 1 行に書く
            entries.remove(type.getSimpleName() + "/0"); // 引数を書かない形のコンストラクター
            entries.add(type.getSimpleName() + "/" + parts.size());
        }
        out.put(name, entries);
    }

    /** 一覧の節（見出しの型の名前 → 表の 1 列目）。 */
    private static List<Map.Entry<Set<String>, Set<String>>> listed() throws IOException {
        List<Map.Entry<Set<String>, Set<String>>> out = new ArrayList<>();
        for (String section : Guides.read("api.html").split("(?=<h3)")) {
            if (!section.startsWith("<h3")) continue;
            Set<String> types = code(section.substring(0, section.indexOf("</h3>"))).collect(Collectors.toCollection(TreeSet::new)), entries = new TreeSet<>();
            for (MatchResult row : Pattern.compile("<tr><td>(.*?)</td>", Pattern.DOTALL).matcher(section).results().toList()) {
                code(row.group(1)).forEach(entry -> {
                    Matcher m = ENTRY.matcher(entry);
                    if (!m.matches()) throw new AssertionError("読めない行: " + entry);
                    entries.add(m.group(2) == null ? m.group(1) : m.group(1) + "/" + (m.group(2).isBlank() ? 0 : m.group(2).split(",").length));
                });
            }
            out.add(Map.entry(types, entries));
        }
        return out;
    }

    private static Stream<String> code(String html) { return Pattern.compile("<code>(.*?)</code>").matcher(html).results().map(m -> Guides.text(m.group(1))); }

    @Test
    @DisplayName("公開の型と口は、全て一覧にあり、一覧の物は、全て公開の口にある")
    void theListIsThePublicApi() throws IOException {
        Map<String, Set<String>> written = written(), missing = new TreeMap<>(), unknown = new TreeMap<>(), seen = new TreeMap<>();
        for (Map.Entry<Set<String>, Set<String>> section : listed()) {
            for (String type : section.getKey()) {
                Set<String> wrong = new TreeSet<>(section.getValue());
                written.getOrDefault(type, Set.of()).forEach(e -> wrong.remove(e.replace(OPTIONAL, "")));
                if (!wrong.isEmpty() || !written.containsKey(type)) unknown.put(type, wrong);
                seen.computeIfAbsent(type, t -> new TreeSet<>()).addAll(section.getValue());
            }
        }
        written.forEach((type, entries) -> {
            Set<String> left = new TreeSet<>(entries);
            left.removeAll(seen.getOrDefault(type, Set.of()));
            left.removeIf(e -> e.startsWith(OPTIONAL));
            if (!left.isEmpty() || !seen.containsKey(type)) missing.put(type, left);
        });
        assertEquals("", lines(missing), "docs/api.html に無い、公開の口（足したら 3 つの言語に書く。外から使わない口なら @ApiStatus.Internal を付ける）");
        assertEquals("", lines(unknown), "docs/api.html にあって、公開の口に無い");
    }

    private static String lines(Map<String, Set<String>> each) { return each.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("\n")); }
}
