package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 第三者の MOD は、この MOD を公開の依存として引くだけで、API が返すエンジンの型（{@code Document} ほか）を使える（M6f-7H-7B）。
 * 公開する POM が名指すエンジンの成果物と配布 JAR だけをクラスパスに置いて、第三者の MOD の典型のコードをコンパイルする。
 *
 * <p>画面を継ぐ・サーバーから出すコード（{@link #MOD_CODE}）は Minecraft の型も要るので、それだけは試験の JVM のクラスパスから足す。MOD は
 * {@code api/} の型だけを使う（EF8-4。以前は画面の基底の型と {@code Surfaces} が実装のパッケージにあった）。</p>
 */
class ThirdPartyModCompileTest {
    private static final String CONSUMER = """
            package example.thirdparty;

            import com.nishiyu.enderframelib.api.ClientSession;
            import io.github.bulixengine.web.Document;
            import io.github.bulixengine.web.Element;

            public final class UsesTheDocument {
                public static void greet(ClientSession hud) {
                    hud.post(() -> {
                        Document d = hud.document();
                        Element p = d.createElement("p");
                        p.setTextContent("hello");
                        d.getBody().appendChild(p);
                    });
                }
            }
            """;

    /** 典型の MOD: 画面・コンテナ・ワールドの面・設定・変数・サーバーの UI。 */
    private static final String MOD_CODE = """
            package example.thirdparty;

            import com.mojang.blaze3d.vertex.PoseStack;
            import com.nishiyu.enderframelib.api.EnderFrameAPI;
            import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
            import com.nishiyu.enderframelib.api.FluidAmount;
            import com.nishiyu.enderframelib.api.ItemText;
            import com.nishiyu.enderframelib.api.PageMenu;
            import com.nishiyu.enderframelib.api.Ui;
            import com.nishiyu.enderframelib.api.UiProvider;
            import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
            import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
            import com.nishiyu.enderframelib.api.client.ConfigScreens;
            import com.nishiyu.enderframelib.api.client.EnderPageWidget;
            import com.nishiyu.enderframelib.api.client.EnderScreen;
            import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
            import com.nishiyu.enderframelib.api.client.GhostDropTarget;
            import com.nishiyu.enderframelib.api.client.Hologram;
            import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
            import com.nishiyu.enderframelib.api.client.Surfaces;
            import com.nishiyu.enderframelib.api.client.TooltipPage;
            import com.nishiyu.enderframelib.api.config.ConfigEntry;
            import com.nishiyu.enderframelib.api.config.EnderConfig;
            import com.nishiyu.enderframelib.api.config.EnderConfigManager;
            import com.nishiyu.enderframelib.api.state.UIState;
            import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
            import com.nishiyu.enderframelib.api.template.EnderScreenItem;
            import io.github.bulixengine.extension.ElementBehavior;
            import io.github.bulixengine.web.Element;
            import java.util.List;
            import java.util.Map;
            import net.minecraft.client.gui.screens.Screen;
            import net.minecraft.client.gui.screens.inventory.InventoryScreen;
            import net.minecraft.client.renderer.MultiBufferSource;
            import net.minecraft.client.renderer.Rect2i;
            import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
            import net.minecraft.core.BlockPos;
            import net.minecraft.network.chat.Component;
            import net.minecraft.resources.ResourceLocation;
            import net.minecraft.server.level.ServerPlayer;
            import net.minecraft.world.SimpleContainer;
            import net.minecraft.world.entity.player.Inventory;
            import net.minecraft.world.inventory.AbstractContainerMenu;
            import net.minecraft.world.inventory.Slot;
            import net.minecraft.world.item.ItemDisplayContext;
            import net.minecraft.world.item.ItemStack;
            import net.minecraft.world.item.Items;
            import net.minecraft.world.item.crafting.Ingredient;
            import net.minecraft.world.level.Level;
            import net.minecraft.world.level.block.entity.BlockEntityType;
            import net.minecraft.world.level.block.state.BlockState;
            import net.minecraft.world.phys.Vec3;
            import net.neoforged.neoforge.client.event.ScreenEvent;
            import net.neoforged.neoforge.common.NeoForge;

            public final class TypicalMod {
                static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath("example", "ui/shop.html");
                static BlockEntityType<Monitor> MONITOR;

                public static class ShopScreen extends AbstractEnderScreen {
                    private int count;

                    public ShopScreen() {
                        super(Component.literal("Shop"), "example_shop", 640, 360);
                        setHtmlResource(PAGE);
                        setViewportMarginRatio(0.9f);
                    }

                    @Override
                    protected void registerWebActions() {
                        onAction("add", () -> state().set("count", ++count));
                        onActionPrefix("buy:", item -> sendServerAction("buy", Map.of("item", item)));
                        onAction("close", this::onClose);
                    }

                    @Override
                    protected void onWebInputSubmitted(String elementId, String text) {
                        readInputValue("name", value -> setElementText("greeting", value));
                        getCanvas("chart").clear().fillRect(0, 0, 10, 10, 0xffffffff);
                        getScene("scene").clear().setBlock(0, 0, 0, "minecraft:stone").setAutoRotate(true);
                    }

                    @Override
                    protected void updateViewportTransform() {
                        super.updateViewportTransform();
                    }
                }

                public static class MachineScreen<T extends AbstractContainerMenu> extends AbstractEnderContainerScreen<T> {
                    public MachineScreen(T menu, Inventory inventory, Component title, BlockPos pos) {
                        super(menu, inventory, title, "example:crusher", "crusher_" + pos.asLong(), 320, 200);
                    }

                    @Override
                    protected void onWebGhostDrop(String elementId, Object ingredient, String resourceId) {
                        sendServerAction("filter", resourceId);
                    }

                    @Override
                    protected void placeSlots() {
                        super.placeSlots();
                        moveSlot(menu.getSlot(0), 10, 10);
                    }

                    @Override
                    protected Slot slotAt(double mouseX, double mouseY) {
                        return state().getBoolean("dialog") ? null : super.slotAt(mouseX, mouseY);
                    }
                }

                /** Draws a page and its own model. */
                public static class MonitorRenderer extends EnderScreenRenderer<Monitor> {
                    public MonitorRenderer(BlockEntityRendererProvider.Context context) {
                        super(context);
                    }

                    @Override
                    public void render(Monitor monitor, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
                        boolean shown = facesCamera(monitor) && drawScreen(monitor, pose, buffer, light);
                        if (!shown) Surfaces.drawPage("example_idle", 1f, pose, buffer, light);
                        Surfaces.drawItem(ItemStack.EMPTY, ItemDisplayContext.FIXED, pose, buffer, light, ItemSurfaceSpec.centered(320, 240, 0.8f));
                    }
                }

                public static class Monitor extends EnderScreenBlockEntity {
                    public Monitor(BlockPos pos, BlockState state) {
                        super(MONITOR, pos, state);
                    }

                    @Override
                    protected void onScreenState(UIState state) {
                        state.set("progress", 0).onAction("start", (player, payload) -> state.set("progress", payload.getInt("value")));
                    }
                }

                @EnderConfig(title = "Example")
                public static class Config {
                    @ConfigEntry(min = 1, max = 10)
                    public static volatile int size = 3;
                }

                record Greeting(Element element) implements ElementBehavior {
                    @Override
                    public void connected() {
                        element.setTextContent("hello");
                    }
                }

                /** What a recipe viewer (JEI, EMI) plugin asks an open screen. */
                static List<Rect2i> recipeViewer(AbstractEnderContainerScreen<?> screen, Object stack) {
                    for (GhostDropTarget target : screen.getGhostTargets()) target.accept(stack);
                    if (screen.getHoveredWebIngredient(1, 2) instanceof FluidAmount fluid && !fluid.isEmpty()) {
                        screen.acceptGhostIngredientDrop("tank", new FluidAmount(fluid.fluid(), 2 * FluidAmount.BUCKET, fluid.components()));
                    }
                    return screen.getWebExclusionZones();
                }

                /** A page beside the inventory of Minecraft. */
                public static class Goals extends EnderPageWidget {
                    private int done;

                    public Goals(InventoryScreen screen) {
                        super(screen, "example:goals", screen.getGuiLeft() - 104, screen.getGuiTop(), 100, 120, PAGE);
                    }

                    @Override
                    protected void registerWebActions() {
                        onAction("next", () -> state().set("done", ++done));
                    }
                }

                static void inventory(ScreenEvent.Init.Post event) {
                    if (event.getScreen() instanceof InventoryScreen screen) event.addListener(new Goals(screen));
                }

                static void anyScreen(EnderScreen screen) {
                    screen.onView(window -> window.getDocument().getBody().setAttribute("data-ready", "1"));
                }

                static Screen client() {
                    EnderConfigManager.register("example", Config.class);
                    ConfigScreens.register("example");
                    Surfaces.block(() -> MONITOR);
                    Surfaces.item(() -> Items.PAPER, ItemSurfaceSpec.centered(320, 240, 0.8f));
                    Surfaces.map(stack -> stack.is(Items.FILLED_MAP), ItemSurfaceSpec.onTexture(320, 240, 128, 128, 8, 16, 112));
                    Surfaces.addItemSessionFinder(stack -> stack.is(Items.CLOCK) ? "example_clock" : null);
                    Surfaces.addItemCondition(stack -> stack.getCount() == 1);
                    Surfaces.hologram("lobby", Hologram.at("example_lobby", new Vec3(0, 80, 0), 2f, 1.5f).in(Level.OVERWORLD).asBillboard());
                    Surfaces.tooltip("swords", stack -> stack.is(Items.DIAMOND_SWORD), TooltipPage.whole("example:sword"));
                    Surfaces.tooltip("food", stack -> stack.is(Items.BREAD),
                            TooltipPage.within("example:food").withSize(120, 60).withValues(stack -> Map.of("left", stack.getCount())));
                    Surfaces.removeTooltip("food");
                    NeoForge.EVENT_BUS.addListener(TypicalMod::inventory);
                    EnderFrameClientAPI.get().registerVariable("example_mana", () -> EnderFrameClientAPI.get().isInstalledOnServer() ? "42" : "?");
                    EnderFrameClientAPI.get().unregisterVariable("example_mana");
                    EnderFrameClientAPI.get().addTemplateSource(id -> id.equals("example:made") ? "<p>made</p>" : null);
                    EnderFrameClientAPI.get().addPageExtension(id -> ctx -> ctx.behaviors().register("data-example", Greeting::new));
                    return ConfigScreens.create(new ShopScreen(), "example");
                }

                static void server(ServerPlayer player) {
                    EnderFrameAPI api = EnderFrameAPI.get();
                    api.allowTargetNbt("ExampleHeat");
                    UiProvider provider = id -> id.startsWith("example:");
                    api.registerProvider(provider);
                    api.unregisterProvider(provider);
                    if (!api.isInstalledFor(player)) return;
                    UIState state = api.open(player, Ui.html("<p data-bind='text: hp'></p>").session("example:stats"));
                    if (state != null) state.set("hp", 20).set("tool", player.getMainHandItem()).setAccessValidator(p -> p == player);
                    String tool = ItemText.of(player.getMainHandItem(), player.registryAccess());
                    if (tool.length() < ItemText.MAX_LENGTH) api.publish("example:tools", Map.of(player.getStringUUID(), tool));
                    SimpleContainer box = new SimpleContainer(3);
                    UIState crusher = api.open(player, Ui.template("example:crusher").instance("example_crusher"), PageMenu.create()
                            .slot(box, 0, slot -> slot.accepts(Ingredient.of(Items.COAL)).max(16).noShiftClick())
                            .slot(box, 1, slot -> slot.acceptsIf(stack -> !stack.isEmpty()))
                            .slot(box, 2, slot -> slot.takeOnly().onTake((by, taken) -> by.giveExperiencePoints(taken.getCount())))
                            .value("progress", () -> 42).size(176, 166).title(Component.literal("Crusher"))
                            .validWhile(by -> by.isAlive()).giveBack(box).onClose(by -> api.clearHud(by)));
                    if (crusher != null) crusher.onAction("start", (by, data) -> {});
                    api.open(player, Ui.html("<mc-slot-grid cols='1' rows='3'></mc-slot-grid>"), PageMenu.create().slots(box, slot -> slot.viewOnly()).withoutInventory());
                    api.hud(player, Ui.template("example:hud"));
                    api.clearHud(player);
                    new EnderScreenItem(new net.minecraft.world.item.Item.Properties()).createStack("example_tablet");
                }
            }
            """;

    private static Path modJar;
    private static String pom;
    private static Map<String, Path> inputs;

    @TempDir
    Path tmp;

    @BeforeAll
    static void readTheBuild() throws IOException {
        String jar = System.getProperty("modjar.path"), in = System.getProperty("modjar.inputs"), pomPath = System.getProperty("modpom.path");
        assertNotNull(jar, "modjar.path が無い（build.gradle の test が渡す）");
        assertNotNull(pomPath, "modpom.path が無い");
        modJar = Path.of(jar);
        pom = Files.readString(Path.of(pomPath));
        inputs = new TreeMap<>();
        for (String item : in.split("\\|")) {
            int eq = item.indexOf('=');
            inputs.put(item.substring(0, eq), Path.of(item.substring(eq + 1)));
        }
    }

    /** POM がコンパイルの範囲で名指すエンジンの成果物（座標 → 内包の入力の JAR）。 */
    private static List<Path> engineJarsThePomNames() {
        List<Path> jars = new ArrayList<>();
        Matcher m = Pattern.compile("<dependency>\\s*<groupId>io\\.github\\.bulixengine</groupId>\\s*<artifactId>([^<]+)</artifactId>\\s*"
                + "<version>([^<]+)</version>\\s*<scope>compile</scope>").matcher(pom);
        while (m.find()) {
            Path jar = inputs.get("io.github.bulixengine:" + m.group(1) + ":" + m.group(2));
            assertNotNull(jar, "POM の " + m.group(1) + ":" + m.group(2) + " が内包した版と違う: " + inputs.keySet());
            jars.add(jar);
        }
        return jars;
    }

    /** Minecraft・NeoForge とその依存（試験の JVM のクラスパスの JAR から、エンジンを除く。この MOD のクラスは JAR ではなくフォルダにある）。 */
    private static List<Path> minecraftJars() {
        List<Path> jars = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(Pattern.quote(java.io.File.pathSeparator))) {
            Path path = Path.of(entry);
            String name = path.getFileName().toString();
            if (name.endsWith(".jar") && !name.startsWith("bulix-") && !path.equals(modJar)) jars.add(path);
        }
        return jars;
    }

    private List<String> compile(String type, String code, List<Path> classpath) throws IOException {
        Path src = tmp.resolve("src/example/thirdparty/" + type + ".java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, code);
        Path out = Files.createDirectories(tmp.resolve("out"));
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = javac.getStandardFileManager(diagnostics, null, null)) {
            List<String> options = List.of("-proc:none", "-d", out.toString(), "-classpath",
                    String.join(java.io.File.pathSeparator, classpath.stream().map(Path::toString).toList()));
            javac.getTask(null, files, diagnostics, options, null, files.getJavaFileObjects(src)).call();
        }
        List<String> errors = new ArrayList<>();
        diagnostics.getDiagnostics().stream().filter(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
                .forEach(d -> errors.add(d.getMessage(null)));
        return errors;
    }

    @Test
    void thePublishedDependenciesAreEnoughToUseTheDocument() throws IOException {
        List<Path> engine = engineJarsThePomNames();
        assertEquals(3, engine.size(), "POM がコンパイルの範囲で 3 成果物を名指す: " + pom);
        List<Path> classpath = new ArrayList<>(engine);
        classpath.add(modJar);
        assertEquals(List.of(), compile("UsesTheDocument", CONSUMER, classpath));
    }

    @Test
    void aTypicalModCompilesAgainstTheApiAlone() throws IOException {
        Matcher outside = Pattern.compile("com\\.nishiyu\\.enderframelib\\.(?!api\\.)[\\w.]+").matcher(MOD_CODE);
        assertFalse(outside.find(), "api の外の型を使っている");
        List<Path> classpath = new ArrayList<>(engineJarsThePomNames());
        classpath.add(modJar);
        classpath.addAll(minecraftJars());
        assertEquals(List.of(), compile("TypicalMod", MOD_CODE, classpath));
    }

    @Test
    void withoutThePublishedDependenciesTheDocumentIsMissing() throws IOException {
        // 配布 JAR はエンジンを内包するが、根にクラスを展開しない: コンパイルの型は公開の依存から来る
        List<String> errors = compile("UsesTheDocument", CONSUMER, List.of(modJar));
        assertFalse(errors.isEmpty(), "エンジンの型が配布 JAR の根から見えた");
        assertTrue(errors.stream().anyMatch(e -> e.contains("io.github.bulixengine.web")), errors.toString());
    }
}
