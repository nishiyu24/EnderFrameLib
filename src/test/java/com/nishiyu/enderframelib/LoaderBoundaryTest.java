package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * MOD ローダー（NeoForge）に触るのは {@code loader} だけ（EF10-3）。別のローダーでは、このパッケージを同じ名前・同じ口の型で差し替える。ローダーの型が
 * 公開 API に出ると、使っている MOD のソースを別のローダーで使えず、後から外すとその MOD が動かなくなる（EF10-2）。
 *
 * <p>ゲームの中の試験（{@code gametest}）は除く。</p>
 */
class LoaderBoundaryTest {
    /** 本体と DevTools。 */
    private static final List<Path> CLASSES = List.of(Path.of("build/classes/java/main"), Path.of("build/classes/java/devtools"));
    private static final Pattern ALLOWED = Pattern.compile("com/nishiyu/enderframelib/(?:loader|gametest|devtools/loader)/.*");
    private static final Pattern LOADER = Pattern.compile("\\b(?:net[./]neoforged|cpw[./]mods|net[./]fabricmc|com[./]electronwill[./]nightconfig|mezz[./]jei[./]api[./](?:neoforge|fabric))\\b[\\w./]*");

    /** ローダーが足したメソッドのうち、上書きしてよいもの: 聞かないローダーでは、呼ばれないだけで済む。 */
    private static final Set<String> ASKED_BY_SOME_LOADERS = Set.of("api/client/EnderScreenRenderer が上書きする: getRenderBoundingBox");
    private static final Pattern MINECRAFT = Pattern.compile("^(?:net/minecraft|com/mojang)/");

    @Test
    @DisplayName("ソース: loader の外に、ローダーの型の名前が無い（版で差し替える src/mc も）")
    void sourcesNameTheLoaderOnlyInItsPackage() throws IOException {
        List<Path> roots = new ArrayList<>(List.of(Path.of("src/main/java"), Path.of("src/devtools/java")));
        try (Stream<Path> layers = Files.list(Path.of("src/mc"))) {
            layers.flatMap(l -> Stream.of(l.resolve("java"), l.resolve("devtools/java"))).filter(Files::isDirectory).forEach(roots::add);
        }
        Set<String> bad = new TreeSet<>();
        for (Path root : roots) {
            for (Path file : files(root, ".java")) {
                if (ALLOWED.matcher(slashes(root.relativize(file))).matches()) continue;
                Matcher m = LOADER.matcher(Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""));
                while (m.find()) bad.add(slashes(file) + " → " + m.group());
            }
        }
        assertEquals(Set.of(), bad);
    }

    /** NeoForge は Minecraft の型にもメソッドを足す（{@code connection.hasChannel(…)} など）。import には出ないので、呼んだ先の宣言を見る。 */
    @Test
    @DisplayName("クラス: loader の外から、ローダーが Minecraft の型に足したメソッドも、呼ばず、上書きしない")
    void classesUseNothingTheLoaderAdded() throws IOException {
        Set<String> bad = new TreeSet<>();
        int seen = 0;
        for (Path root : CLASSES) for (Path file : files(root, ".class")) {
            String name = slashes(root.relativize(file));
            if (ALLOWED.matcher(name).matches()) continue;
            seen++;
            ClassReader read = new ClassReader(Files.readAllBytes(file));
            String type = name.replaceAll("^com/nishiyu/enderframelib/|\\.class$", "");
            read.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                    if ((access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0 && !method.startsWith("<") && LOADER.matcher(inheritedFrom(read, method, descriptor)).find()) {
                        bad.add(type + " が上書きする: " + method);
                    }
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String called, String to, boolean isInterface) {
                            String from = LOADER.matcher(owner + to).find() ? "net/neoforged" : MINECRAFT.matcher(owner).find() ? declaredBy(owner, called, to) : "";
                            if (LOADER.matcher(from).find()) bad.add(type + " → " + owner.substring(owner.lastIndexOf('/') + 1) + "." + called);
                        }

                        @Override
                        public void visitFieldInsn(int opcode, String owner, String field, String to) {
                            if (LOADER.matcher(owner + to).find()) bad.add(type + " → " + owner.substring(owner.lastIndexOf('/') + 1) + "." + field);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        assertTrue(seen > 300, "クラスを読めていない: " + seen);
        assertEquals(ASKED_BY_SOME_LOADERS, bad);
    }

    /** メソッドを、親のどれから受け継いだか（内部名。無ければ空）。 */
    private static String inheritedFrom(ClassReader type, String method, String descriptor) {
        List<String> parents = new ArrayList<>();
        if (type.getSuperName() != null) parents.add(type.getSuperName());
        parents.addAll(List.of(type.getInterfaces()));
        return parents.stream().map(parent -> declaredBy(parent, method, descriptor)).filter(from -> !from.isEmpty()).findFirst().orElse("");
    }

    /** {@code owner} のメソッドを、実際に宣言している型（内部名）。親のクラス、次にインターフェースを見る。無ければ空。 */
    private static String declaredBy(String owner, String method, String type) {
        try {
            byte[] bytes;
            try (var in = LoaderBoundaryTest.class.getClassLoader().getResourceAsStream(owner + ".class")) {
                if (in == null) return "";
                bytes = in.readAllBytes();
            }
            ClassReader read = new ClassReader(bytes);
            boolean[] here = new boolean[1];
            read.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    here[0] |= name.equals(method) && descriptor.equals(type);
                    return null;
                }
            }, ClassReader.SKIP_CODE);
            return here[0] ? owner : inheritedFrom(read, method, type);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static List<Path> files(Path root, String end) throws IOException {
        try (Stream<Path> w = Files.walk(root)) {
            return w.filter(p -> p.toString().endsWith(end)).sorted().toList();
        }
    }

    private static String slashes(Path path) { return path.toString().replace('\\', '/'); }
}
