package com.nishiyu.enderframelib;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * コンパイル済みクラスファイルから実際の型参照（{@code CONSTANT_Class}・{@code CONSTANT_NameAndType} 記述子・
 * {@code CONSTANT_MethodType} 記述子・field/method 記述子および {@code Signature} 属性）を読む検査補助。
 * 任意の文字列リテラルは読まないため、規則チェックの自己試験に含まれる文字列を誤検知しない。
 * {@link ModHealthRatchetTest} がテスト・開発用コードのエンジン内部参照を検査するために使う（M6f-7T）。
 */
final class ModClassRefs {
    private static final String ENGINE_PREFIX = "io/github/bulixengine/";
    private static final Pattern DESCRIPTOR_ENGINE_CLASS = Pattern.compile("L(io/github/bulixengine/[^;<]+)");

    private ModClassRefs() {}

    /** {@code classesRoot} 配下の全 {@code .class} を外側のソースファイル相対パス（{@code a/b/Foo.java}）ごとに集める。 */
    static Map<String, Set<String>> scanEngineTypes(Path classesRoot) throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        if (!Files.isDirectory(classesRoot)) return out;
        List<Path> files;
        try (Stream<Path> s = Files.walk(classesRoot)) {
            files = s.filter(p -> p.toString().endsWith(".class")).sorted().toList();
        }
        for (Path f : files) {
            String rel = classesRoot.relativize(f).toString().replace('\\', '/');
            rel = rel.substring(0, rel.length() - ".class".length());
            int slash = rel.lastIndexOf('/');
            int dollar = rel.indexOf('$', slash + 1);
            String source = (dollar < 0 ? rel : rel.substring(0, dollar)) + ".java";
            if (source.startsWith("com/nishiyu/enderframelib/")) {
                source = source.substring("com/nishiyu/enderframelib/".length());
            }
            Set<String> found;
            try (InputStream in = Files.newInputStream(f)) {
                found = readEngineTypes(in);
            }
            out.computeIfAbsent(source, k -> new TreeSet<>()).addAll(found);
        }
        return out;
    }

    /** 1 つのクラスファイルの実際の型参照のうち、{@code io.github.bulixengine.} 配下の外側の型名（接頭辞を除く）を返す。 */
    static Set<String> readEngineTypes(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        if (in.readInt() != 0xCAFEBABE) throw new IOException("クラスファイルでない");
        in.readUnsignedShort(); // minor
        in.readUnsignedShort(); // major
        int count = in.readUnsignedShort();
        String[] utf8 = new String[count];
        int[] classNameIndex = new int[count];
        int[] nameAndTypeDescIndex = new int[count];
        int[] methodTypeDescIndex = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf8[i] = in.readUTF();
                case 3, 4 -> in.readInt();
                case 5, 6 -> {
                    in.readLong();
                    i++;
                }
                case 7 -> classNameIndex[i] = in.readUnsignedShort();
                case 8, 19, 20 -> in.readUnsignedShort();
                case 16 -> methodTypeDescIndex[i] = in.readUnsignedShort();
                case 9, 10, 11 -> {
                    in.readUnsignedShort();
                    in.readUnsignedShort();
                }
                case 12 -> {
                    in.readUnsignedShort();
                    nameAndTypeDescIndex[i] = in.readUnsignedShort();
                }
                case 15 -> {
                    in.readUnsignedByte();
                    in.readUnsignedShort();
                }
                case 17, 18 -> in.readInt();
                default -> throw new IOException("知らない定数の種類 " + tag);
            }
        }

        Set<String> out = new TreeSet<>();
        for (int i = 1; i < count; i++) {
            if (classNameIndex[i] != 0) collectInternalOrDescriptor(utf8[classNameIndex[i]], out);
            if (nameAndTypeDescIndex[i] != 0) collectDescriptor(utf8[nameAndTypeDescIndex[i]], out);
            if (methodTypeDescIndex[i] != 0) collectDescriptor(utf8[methodTypeDescIndex[i]], out);
        }

        // access_flags, this_class, super_class
        in.readUnsignedShort();
        in.readUnsignedShort();
        in.readUnsignedShort();
        int interfacesCount = in.readUnsignedShort();
        for (int i = 0; i < interfacesCount; i++) in.readUnsignedShort();

        readMembers(in, utf8, out); // fields
        readMembers(in, utf8, out); // methods
        readAttributes(in, utf8, out); // class attributes (Signature など)
        return out;
    }

    private static void readMembers(DataInputStream in, String[] utf8, Set<String> out) throws IOException {
        int memberCount = in.readUnsignedShort();
        for (int i = 0; i < memberCount; i++) {
            in.readUnsignedShort(); // access_flags
            in.readUnsignedShort(); // name_index
            int descIndex = in.readUnsignedShort();
            if (descIndex > 0 && descIndex < utf8.length) collectDescriptor(utf8[descIndex], out);
            readAttributes(in, utf8, out);
        }
    }

    private static void readAttributes(DataInputStream in, String[] utf8, Set<String> out) throws IOException {
        int attrCount = in.readUnsignedShort();
        for (int i = 0; i < attrCount; i++) {
            int nameIndex = in.readUnsignedShort();
            int len = in.readInt();
            String name = nameIndex > 0 && nameIndex < utf8.length ? utf8[nameIndex] : null;
            if ("Signature".equals(name) && len == 2) {
                int sigIndex = in.readUnsignedShort();
                if (sigIndex > 0 && sigIndex < utf8.length) collectDescriptor(utf8[sigIndex], out);
            } else {
                in.skipNBytes(len);
            }
        }
    }

    /** 内部クラス名（{@code io/github/bulixengine/...}）か配列記述子（{@code [Lio/github/bulixengine/...;}）から抽出。 */
    static void collectInternalOrDescriptor(String name, Set<String> out) {
        if (name == null) return;
        if (name.startsWith(ENGINE_PREFIX)) {
            addEngineType(name, out);
        } else if (name.startsWith("[")) {
            collectDescriptor(name, out);
        }
    }

    /** JVM 記述子・ジェネリクス署名文字列から {@code io/github/bulixengine/...} を抽出。 */
    static void collectDescriptor(String descriptor, Set<String> out) {
        if (descriptor == null) return;
        Matcher m = DESCRIPTOR_ENGINE_CLASS.matcher(descriptor);
        while (m.find()) {
            addEngineType(m.group(1), out);
        }
    }

    private static void addEngineType(String internalName, Set<String> out) {
        if (!internalName.startsWith(ENGINE_PREFIX)) return;
        String rel = internalName.substring(ENGINE_PREFIX.length());
        int slash = rel.lastIndexOf('/');
        int dollar = rel.indexOf('$', slash + 1);
        if (dollar >= 0) rel = rel.substring(0, dollar);
        if (!rel.isEmpty()) out.add(rel.replace('/', '.'));
    }

    /** {@code io.github.bulixengine.} を除いた型名が非公開（7 つの公開面の外）か。 */
    static boolean isNonPublicEngineType(String relEngineType, Set<String> publicFaces) {
        int dot = relEngineType.indexOf('.');
        String top = dot < 0 ? relEngineType : relEngineType.substring(0, dot);
        return !publicFaces.contains(top);
    }

    /** {@code classesRoot} に {@code .class} ファイルが 1 つ以上あるか。 */
    static int countClassFiles(Path classesRoot) throws IOException {
        if (!Files.isDirectory(classesRoot)) return 0;
        try (Stream<Path> s = Files.walk(classesRoot)) {
            return (int) s.filter(p -> p.toString().endsWith(".class")).count();
        }
    }
}
