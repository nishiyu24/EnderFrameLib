package com.nishiyu.enderframelib;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * MOD の構造のラチェット（{@link ModHealthRatchetTest}）が使う走査と表の読み書きの補助。
 * M6f-7T で :core の {@code testFixtures}（{@code RatchetSupport}）への依存を外すため MOD 側に持つ。
 */
final class ModRatchetSupport {
    private ModRatchetSupport() {}

    static final boolean UPDATE = Boolean.getBoolean("ratchet.update");

    static int codeLines(Path file) throws IOException {
        String code = stripCommentsAndStrings(Files.readString(file, StandardCharsets.UTF_8), true);
        int n = 0;
        for (String line : code.split("\\R", -1)) if (!line.isBlank()) n++;
        return n;
    }

    static List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
    }

    static String rel(Path root, Path p) {
        return root.relativize(p).toString().replace('\\', '/');
    }

    static Map<String, String[]> read(Path file, int columns) throws IOException {
        Map<String, String[]> out = new LinkedHashMap<>();
        if (!Files.exists(file)) return out;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] f = line.split("\\|", columns);
            if (f.length != columns) throw new IllegalStateException(file + ": 「" + columns + " 欄」でない行: " + line);
            String[] rest = new String[columns - 1];
            for (int i = 1; i < columns; i++) rest[i - 1] = f[i].trim();
            if (out.put(f[0].trim(), rest) != null) throw new IllegalStateException(file + ": 鍵が重複: " + f[0].trim());
        }
        return out;
    }

    static void write(Path file, String defaultHeader, List<String> rows) throws IOException {
        List<String> header = new ArrayList<>();
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.startsWith("#")) header.add(line);
                else if (!line.isBlank()) break;
            }
        }
        if (header.isEmpty()) header.addAll(List.of(defaultHeader.split("\n")));
        StringBuilder sb = new StringBuilder();
        for (String h : header) sb.append(h).append('\n');
        for (String r : rows) sb.append(r).append('\n');
        Files.createDirectories(file.getParent());
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    static String stripCommentsAndStrings(String src, boolean keepStrings) {
        StringBuilder out = new StringBuilder(src.length());
        int n = src.length();
        for (int i = 0; i < n; ) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') { out.append(' '); i++; }
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                out.append("  ");
                i += 2;
                while (i < n && !(src.charAt(i) == '*' && i + 1 < n && src.charAt(i + 1) == '/')) {
                    out.append(src.charAt(i) == '\n' ? '\n' : ' ');
                    i++;
                }
                if (i < n) { out.append("  "); i += 2; }
            } else if (c == '"' && i + 2 < n && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"') {
                out.append("\"\"\"");
                i += 3;
                while (i < n && !src.startsWith("\"\"\"", i)) {
                    char d = src.charAt(i);
                    out.append(keepStrings || d == '\n' ? d : ' ');
                    i++;
                }
                if (i < n) { out.append("\"\"\""); i += 3; }
            } else if (c == '"' || c == '\'') {
                out.append(c);
                i++;
                while (i < n && src.charAt(i) != c && src.charAt(i) != '\n') {
                    if (src.charAt(i) == '\\' && i + 1 < n) {
                        out.append(keepStrings ? src.substring(i, i + 2) : "  ");
                        i += 2;
                        continue;
                    }
                    out.append(keepStrings ? src.charAt(i) : ' ');
                    i++;
                }
                if (i < n && src.charAt(i) == c) { out.append(c); i++; }
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    static List<String> codeLineHits(Path path, Pattern p) throws IOException {
        List<String> bad = new ArrayList<>();
        if (!Files.exists(path)) return bad;
        Path base = Files.isDirectory(path) ? path : path.getParent();
        try (Stream<Path> files = Files.walk(path)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (line.startsWith("*") || line.startsWith("//") || line.startsWith("/*")) continue;
                    if (p.matcher(line).find()) bad.add(base.relativize(f) + ":" + (i + 1) + ": " + line);
                }
            }
        }
        return bad;
    }

    static List<String> typeNameHits(Path base, List<String> names) throws IOException {
        Pattern p = Pattern.compile("\\b(" + String.join("|", names) + ")\\b");
        List<String> bad = new ArrayList<>();
        if (!Files.isDirectory(base)) return bad;
        for (Path f : javaFiles(base)) {
            Matcher m = p.matcher(stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false));
            if (m.find()) bad.add(base.relativize(f).toString().replace('\\', '/') + ": " + m.group(1));
        }
        return bad;
    }

    private static final Pattern ABSTRACT_CLASS = Pattern.compile("\\babstract\\s+(?:static\\s+)?(?:sealed\\s+|non-sealed\\s+)?class\\s+(\\w+)");
    private static final Pattern EXTENDS_TYPE = Pattern.compile("\\bextends\\s+((?:\\w+\\.)*\\w+)");
    private static final Pattern ANONYMOUS_SUBCLASS = Pattern.compile("\\bnew\\s+(\\w+)\\s*(?:<[^>]*>)?\\s*\\([^;{]*?\\)\\s*\\{");

    /**
     * {@code codeByFile} の抽象の型のうち、子が 1 つだけのもの。{@code users} は、子だけを数える（サンプルの MOD。{@code api} の基底の型は、
     * ほかの MOD が継ぐ）。
     */
    static List<String> singleChildSuperclasses(Map<String, String> codeByFile, Map<String, String> users) {
        Map<String, String> abstracts = new TreeMap<>();
        for (var e : codeByFile.entrySet()) {
            Matcher m = ABSTRACT_CLASS.matcher(e.getValue());
            while (m.find()) abstracts.put(m.group(1), e.getKey());
        }
        Map<String, List<String>> children = new TreeMap<>();
        Map<String, String> all = new TreeMap<>(codeByFile);
        all.putAll(users);
        for (var e : all.entrySet()) {
            String file = e.getKey().substring(e.getKey().lastIndexOf('/') + 1);
            for (Pattern p : List.of(EXTENDS_TYPE, ANONYMOUS_SUBCLASS)) {
                Matcher m = p.matcher(e.getValue());
                while (m.find()) {
                    String name = m.group(1).substring(m.group(1).lastIndexOf('.') + 1);
                    if (abstracts.containsKey(name)) children.computeIfAbsent(name, k -> new ArrayList<>()).add(file);
                }
            }
        }
        List<String> out = new ArrayList<>();
        for (var e : children.entrySet()) if (e.getValue().size() == 1) out.add(e.getKey() + " ← " + e.getValue().get(0));
        return out;
    }
}
