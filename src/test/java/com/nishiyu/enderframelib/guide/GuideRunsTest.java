package com.nishiyu.enderframelib.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.ApiTesting;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.TestBlockEntityHelper;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.InvalidVersionSpecificationException;
import org.apache.maven.artifact.versioning.VersionRange;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 手引きの例を、書いてあるとおりに組んで動かす（EF6-6）。組めるだけでは分からない誤り（サーバーを起動し直すと効かなくなるボタン、ほかの MOD まで止める検査など）を見る。
 */
class GuideRunsTest {
    private static final BlockPos AT = new BlockPos(3, 64, 5);

    @TempDir static Path folder;
    private static List<GuideJava> examples;
    private static URLClassLoader loaded;
    private static RegistryAccess registries;

    /** 例が呼ぶ API。本物に渡し、試験が決めることだけを差し替える。 */
    private final List<EnderFrameAPI.SubscriptionCheck> checks = new ArrayList<>();
    private final List<ServerPlayer> withTheMod = new ArrayList<>();
    private EnderFrameAPI before, api;

    /** チャットに届いた文を覚える人。 */
    private static class Person extends ServerPlayer {
        private boolean operator;
        private List<String> told;

        private Person() { super(null, null, null, null); }

        @Override public void sendSystemMessage(Component text, boolean overlay) { told.add(text.getString()); }

        @Override public boolean hasPermissions(int level) { return operator; }
    }

    private static Person person(String name, boolean operator) {
        Person person = TestServerPlayerHelper.withInventory(TestServerPlayerHelper.createMockPlayer(Person.class, name));
        person.operator = operator;
        person.told = new ArrayList<>();
        return person;
    }

    @BeforeAll
    static void compile() throws IOException {
        examples = GuideJava.all().stream().filter(e -> e.code().contains("class PanelEntity") || e.code().contains(".addSubscriptionCheck(")
                || Set.of("Shop", "WarpForm", "RecipePage").contains(e.type())).toList();
        loaded = GuideJava.load(folder, examples);
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    @AfterAll
    static void close() throws IOException { loaded.close(); }

    @BeforeEach
    void start() {
        EnderFrameServerState.clearAll();
        before = EnderFrameAPI.isAvailable() ? EnderFrameAPI.get() : null;
        EnderFrameAPI real = ApiTesting.create();
        api = (EnderFrameAPI) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {EnderFrameAPI.class}, (proxy, method, args) -> {
            if (method.getName().equals("isInstalledFor")) return withTheMod.contains((ServerPlayer) args[0]);
            if (!method.getName().equals("addSubscriptionCheck")) return call(method, real, args);
            checks.add((EnderFrameAPI.SubscriptionCheck) args[0]);
            return null;
        });
        EnderFrameAPI.setInstance(api);
    }

    @AfterEach
    void stop() {
        EnderFrameServerState.clearAll();
        EnderFrameAPI.setInstance(before);
    }

    private static Object call(Method method, Object on, Object... args) throws Throwable {
        method.setAccessible(true);
        try {
            return method.invoke(on, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    /** {@code text} のある例の型。 */
    private static Class<?> example(String text) throws ClassNotFoundException {
        List<GuideJava> found = examples.stream().filter(e -> e.code().contains(text)).toList();
        assertEquals(1, found.stream().map(GuideJava::file).distinct().count(), text + " のある例の数");
        return loaded.loadClass("com.example.mymod." + found.getFirst().type());
    }

    private static void open(String type, Object... args) throws Throwable {
        Method open = List.of(example("public final class " + type + " ").getDeclaredMethods()).stream().filter(m -> m.getName().equals("open")).findFirst().orElseThrow();
        call(open, null, args);
    }

    private static void press(UIState page, ServerPlayer player, String action, String value) {
        CompoundTag data = new CompoundTag();
        data.putString("Value", value);
        page.dispatchAction(action, player, data);
    }

    /** {@link #AT} に置いた、手引きの {@code PanelEntity}。{@code saved} はワールドに保存してあったデータ。 */
    private static EnderScreenBlockEntity panel(CompoundTag saved) throws Throwable {
        Class<?> example = example("class PanelEntity");
        Field type = example.getSuperclass().getDeclaredField("TYPE");
        type.setAccessible(true);
        type.set(null, (Supplier<BlockEntityType<?>>) () -> BlockEntityType.FURNACE); // 向きのあるブロックの種類なら、何でもよい
        Constructor<?> made = loaded.loadClass(example.getName() + "$PanelEntity").getDeclaredConstructor(BlockPos.class, BlockState.class);
        made.setAccessible(true);
        EnderScreenBlockEntity panel = (EnderScreenBlockEntity) made.newInstance(AT, Blocks.FURNACE.defaultBlockState());
        panel.loadWithComponents(saved, registries);
        TestBlockEntityHelper.placeAlone(panel);
        return panel;
    }

    /** サーバーを起動し直した後は、値が戻り、{@code onScreenState} だけが呼ばれる（{@code SurfaceViewers#makePage} は、テンプレートの画面では何もしない）。 */
    @Test
    @DisplayName("ワールドの画面の例のボタンは、置いたときも、サーバーを起動し直した後も効く。値も残る")
    void theButtonOfAScreenWorksAfterARestart() throws Throwable {
        Person player = person("Alice", false);
        CompoundTag drawn = new CompoundTag();
        drawn.putBoolean("Drawn", true);
        EnderScreenBlockEntity panel = panel(drawn);
        panel.formScreenAgain(); // 置いて、draw を呼んだとき
        UIState state = api.stateOf(panel, "mymod:panel");
        assertEquals("idle", state.get("status"));
        press(state, player, "toggle", "");
        assertEquals("running", state.get("status"));
        CompoundTag saved = panel.saveWithoutMetadata(registries);

        EnderFrameServerState.clearAll();
        UIState again = api.stateOf(panel(saved), "mymod:panel");
        assertEquals("running", again.get("status"), "保存した値");
        again.set("status", "idle");
        press(again, player, "toggle", "");
        assertEquals("running", again.get("status"), "起動し直した後のボタン");
    }

    @Test
    @DisplayName("ページを開く例は、EnderFrameLib の無い人にはチャットで知らせ、だれも見ないページを残さない")
    void aPlayerWithoutTheModIsTold() throws Throwable {
        Person player = person("Alice", false);
        open("Shop", player);
        open("WarpForm", player);
        open("RecipePage", player, ResourceLocation.withDefaultNamespace("torch"));
        assertEquals(3, player.told.size(), "知らせ: " + player.told);
        assertTrue(player.told.stream().allMatch(text -> text.contains("EnderFrameLib")), player.told.toString());
        assertTrue(EnderFrameServerState.isEmpty(), "ページが残った: " + EnderFrameServerState.describeState());
    }

    @Test
    @DisplayName("ページを開く例は、EnderFrameLib のある人に開き、ほかの MOD が断った人では何もしない")
    void aPlayerWithTheModGetsThePage() throws Throwable {
        Person alice = person("Alice", false), bob = person("Bob", false);
        withTheMod.addAll(List.of(alice, bob));
        List<String> ids = new ArrayList<>();
        UiProvider notBob = new UiProvider() {
            @Override public boolean matches(String id) { return ids.add(id); }

            @Override public boolean allowsPlayer(ServerPlayer player, String id) { return player != bob; }
        };
        api.registerProvider(notBob);
        try {
            open("WarpForm", alice);
            UIState page = ids.stream().map(api::findState).filter(state -> state != null).findFirst().orElse(null);
            assertNotNull(page, "開いたページ: " + ids);
            press(page, alice, "save", "");
            assertFalse(page.getString("error").isEmpty(), "名前が無いのに、保存した");
            press(page, alice, "name", " home ");
            press(page, alice, "save", "");
            assertEquals(List.of("Saved home (red, shared: false)"), alice.told);
            assertTrue(page.isClosed());

            ids.clear();
            alice.getInventory().setItem(0, new ItemStack(Items.EMERALD, 12));
            open("Shop", alice);
            UIState shop = ids.stream().map(api::findState).filter(state -> state != null).findFirst().orElse(null);
            assertNotNull(shop, "開いたページ: " + ids);
            assertEquals(12, shop.getInt("money", 0));
            shop.close();

            open("Shop", bob);
            open("WarpForm", bob);
            assertEquals(List.of(), bob.told);
            assertTrue(EnderFrameServerState.isEmpty(), "断られた人のページが残った: " + EnderFrameServerState.describeState());
        } finally {
            api.unregisterProvider(notBob);
        }
    }

    @Test
    @DisplayName("チャンネルの検査の例は、自分の MOD のチャンネルだけを OP に限り、ほかの MOD のチャンネルを止めない")
    void theChannelCheckLeavesOtherModsAlone() throws Throwable {
        Class<?> example = example(".addSubscriptionCheck(");
        Constructor<?> made = example.getDeclaredConstructor();
        made.setAccessible(true);
        call(example.getDeclaredMethod("run"), made.newInstance());
        assertEquals(1, checks.size());
        EnderFrameAPI.SubscriptionCheck check = checks.getFirst();
        Person player = person("Alice", false), operator = person("Bob", true);
        assertFalse(check.allows(player, "mymod:stats"));
        assertTrue(check.allows(operator, "mymod:stats"));
        assertTrue(check.allows(player, "othermod:stats"), "OP でない人が、ほかの MOD のチャンネルを受け取れない");
    }

    @Test
    @DisplayName("neoforge.mods.toml の例の版の範囲は、beta も、正式な版も、いまの版も受け付ける")
    void theVersionRangeTakesTheBetas() throws IOException, InvalidVersionSpecificationException {
        Matcher written = Pattern.compile("versionRange = \"(.+?)\"").matcher(Guides.text(Guides.read("getting-started.html")));
        assertTrue(written.find());
        VersionRange range = VersionRange.createFromVersionSpec(written.group(1)); // NeoForge も、これで比べる
        Properties ours = new Properties();
        try (var in = Files.newBufferedReader(Path.of("gradle.properties"))) { ours.load(in); }
        for (String version : List.of("2.0.0-beta.1", "2.0.0-beta.12", "2.0.0", "2.1.0", ours.getProperty("mod_version"))) {
            assertTrue(range.containsVersion(new DefaultArtifactVersion(version)), range + " が " + version + " を断る");
        }
        assertFalse(range.containsVersion(new DefaultArtifactVersion("1.9.0")), "前の大きい版は受け付けない");
    }
}
