package com.nishiyu.enderframelib.devtools.game;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.renderer.SurfaceHitResolver;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.PageKey;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import io.github.bulixengine.host.KeyMods;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Minecraft を、プレイヤーと同じ入力の口から操作する（裏のスレッドで使う。1 組の手順ごとに作る）。ワールドの削除・ほかのサーバー・アカウント・終了の画面は操作
 * しない（{@link GameScreen#closed}）。できなければ {@link PageHands.Missed}。
 */
public final class GameHands {
    /** 1 組の手順にかけてよい時間。 */
    private static final int MOST_MS = 50_000;
    /** 押したまま動かすときに、途中で知らせる回数。 */
    private static final int DRAG_MOVES = 12;
    /** ツールが作るワールドのフォルダーと、ツールが作った印のファイル。 */
    private static final String WORLD = "ai-test-world", MARK = "enderframelib-ai.txt";
    /** Minecraft の名前が、DOM の名前と違うキー。 */
    private static final Map<String, String> KEYS = Map.of("PageUp", "page.up", "PageDown", "page.down", "ArrowUp", "up", "ArrowDown", "down", "ArrowLeft", "left", "ArrowRight", "right", " ", "space");

    private final GameSettings settings;
    private final Predicate<String> onPages;
    private final long end = System.currentTimeMillis() + MOST_MS;
    /** 始めたときの、いちばん新しいチャットの行。 */
    private final @Nullable Object chat;

    /** @param onPages 画面かワールドに出ているページに、その文があるか */
    public GameHands(GameSettings settings, Predicate<String> onPages) {
        this.settings = settings;
        this.onPages = onPages;
        chat = OnGame.call(() -> {
            settings.keepRunning();
            return GameState.newest();
        });
    }

    /** 窓の絵（長い辺が {@code side} まで）の 1 画素が、GUI のいくつか。Minecraft のスレッドで。 */
    public static double unit(int side) {
        var window = Minecraft.getInstance().getWindow();
        int most = Math.max(window.getWidth(), window.getHeight());
        return window.getGuiScaledWidth() / (window.getWidth() * Math.min(1.0, (double) side / most));
    }

    // ------------------------------------------------------------------ 画面

    /** 文が {@code text} の部品の、{@code nth} 番目（1 から。0 なら、1 つだけのはず）を、左（{@code right} なら右）のボタンで押す。押した点（GUI の座標）を返す。 */
    public double[] press(String text, int nth, boolean right) {
        double[] at = OnGame.call(() -> {
            Screen screen = open();
            List<GameScreen.Part> found = GameScreen.named(screen, text);
            if (found.isEmpty()) throw new PageHands.Missed("The screen " + GameScreen.name(screen) + " has nothing named \"" + text + "\". It has: " + GameScreen.parts(screen).stream().filter(p -> !p.plain()).map(p -> "\"" + GameScreen.label(p) + "\"").distinct().limit(40).collect(Collectors.joining(", ")));
            if (nth == 0 && found.size() > 1) throw new PageHands.Missed(found.size() + " things are named \"" + text + "\". Say which with \"nth\", from 1.");
            if (nth > found.size()) throw new PageHands.Missed("Only " + found.size() + " things are named \"" + text + "\"");
            GameScreen.Part part = found.get(Math.max(nth, 1) - 1);
            if (!part.usable()) throw new PageHands.Missed("\"" + GameScreen.label(part) + "\" is disabled");
            return new double[] {part.x(), part.y()};
        });
        click(at[0], at[1], at[0], at[1], right);
        return at;
    }

    /** 押さずに、点の上へカーソルを動かす（指しただけで動く要素もある）。 */
    public void point(double x, double y) {
        OnGame.run(() -> {
            open();
            OsInput.move(x, y);
        });
        frames(2);
    }

    /** 開いている画面の、GUI の座標の点を押し、点 {@code toX}・{@code toY} で離す（違う点なら、押したまま動かす）。 */
    public void click(double x, double y, double toX, double toY, boolean right) {
        int button = right ? InputConstants.MOUSE_BUTTON_RIGHT : InputConstants.MOUSE_BUTTON_LEFT; // 番号は版で違う
        Screen was = OnGame.call(() -> {
            Screen screen = open();
            refuse(GameScreen.kept(GameScreen.at(screen, x, y)));
            OsInput.move(x, y);
            return screen;
        });
        frames(2);
        OnGame.run(() -> OsInput.mouse(button, true));
        frames(2);
        for (int i = 1; i <= DRAG_MOVES && (toX != x || toY != y); i++) {
            double part = (double) i / DRAG_MOVES;
            OnGame.run(() -> OsInput.move(x + (toX - x) * part, y + (toY - y) * part));
            frames(1);
        }
        OnGame.run(() -> OsInput.mouse(button, false));
        settle(was);
    }

    /** 持ち物の枠 {@code slot} を押す。 */
    public void slot(int slot, boolean right, boolean shift) {
        Screen was = OnGame.call(() -> {
            Screen screen = open();
            if (!(screen instanceof AbstractContainerScreen<?> container)) throw new PageHands.Missed("The screen " + GameScreen.name(screen) + " has no slots");
            var slots = container.getMenu().slots;
            if (slot >= slots.size()) throw new PageHands.Missed("The screen has the slots 0-" + (slots.size() - 1));
            Inside.call(AbstractContainerScreen.class, container, "slotClicked", new Class<?>[] {Slot.class, int.class, int.class, ClickType.class}, slots.get(slot), slot, right ? 1 : 0, shift ? ClickType.QUICK_MOVE : ClickType.PICKUP);
            return screen;
        });
        settle(was);
    }

    public void type(String text) {
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) key(PageKey.of("Enter"));
            String line = lines[i];
            OnGame.run(() -> {
                open();
                line.codePoints().forEach(OsInput::typed);
            });
        }
        frames(2);
    }

    public void key(PageKey key) {
        int mods = key.mods();
        if ((mods & KeyMods.META) != 0) throw new PageHands.Missed("The game has no use for the key Meta");
        int code = InputConstants.getKey("key.keyboard." + KEYS.getOrDefault(key.key(), key.key().toLowerCase(Locale.ROOT))).getValue();
        Screen was = OnGame.call(() -> {
            Screen screen = GameScreen.now();
            refuse(GameScreen.closed(screen));
            if (mods != 0 && !OsInput.SHIFT && GameScreen.page(screen) == null) throw new PageHands.Missed("In this version of Minecraft, Ctrl, Shift and Alt reach only screens that are pages");
            if (screen != null && (key.key().equals("Enter") || key.key().equals(" "))) refuse(GameScreen.kept(GameScreen.focused(screen)));
            if (key.key().equals("Enter")) allowed(GameScreen.chatLine(screen));
            OsInput.key(code, InputConstants.PRESS, mods);
            if (screen != null && key.key().length() == 1 && (mods & ~KeyMods.SHIFT) == 0) OsInput.typed(key.key().charAt(0));
            return screen;
        });
        frames(1);
        OnGame.run(() -> OsInput.key(code, InputConstants.RELEASE, mods));
        settle(was);
    }

    /** ホイールを、下へ {@code notches} 目盛り（負なら上へ）。 */
    public void wheel(double notches) {
        OnGame.run(() -> {
            refuse(GameScreen.closed(GameScreen.now()));
            OsInput.wheel(-notches);
        });
        frames(2);
    }

    /** 入力の後の画面を見る。操作しない画面が開いたら、前の画面 {@code was} に戻す。 */
    private void settle(@Nullable Screen was) {
        frames(3);
        OnGame.run(() -> {
            Screen now = GameScreen.now();
            String closed = now == was ? null : GameScreen.closed(now);
            if (closed == null) return;
            Minecraft.getInstance().setScreen(was);
            throw new PageHands.Missed(closed + " It was closed again.");
        });
    }

    private static Screen open() {
        Screen screen = GameScreen.now();
        if (screen == null) throw new PageHands.Missed("No screen is open");
        refuse(GameScreen.closed(screen));
        return screen;
    }

    private static void refuse(@Nullable String why) { if (why != null) throw new PageHands.Missed(why); }

    // ------------------------------------------------------------------ ワールド

    /** 操作 {@code names}（キーの割り当ての名前。{@code forward}・{@code attack}・{@code hotbar.2}）を、同時に {@code ms} ミリ秒押す。 */
    public void control(List<String> names, int ms) {
        List<InputConstants.Key> keys = OnGame.call(() -> {
            player();
            if (GameScreen.now() != null) throw new PageHands.Missed("The screen " + GameScreen.name(GameScreen.now()) + " is open. Close it first, with the key Escape.");
            return names.stream().map(GameHands::bound).toList();
        });
        boolean grabbed = OnGame.call(() -> {
            boolean before = Minecraft.getInstance().mouseHandler.isMouseGrabbed();
            OsInput.grab(true);
            keys.forEach(key -> hold(key, true));
            return before;
        });
        try {
            pause(ms);
        } finally {
            OnGame.run(() -> {
                keys.forEach(key -> hold(key, false));
                if (GameScreen.now() == null) OsInput.grab(grabbed);
            });
        }
        pause(100); // 次の tick が受ける
        settle(null);
    }

    private static InputConstants.Key bound(String name) {
        KeyMapping[] all = Minecraft.getInstance().options.keyMappings;
        KeyMapping mapping = Arrays.stream(all).filter(m -> m.getName().equals("key." + name) || m.getName().equals(name)).findFirst().orElseThrow(() -> new PageHands.Missed(
                "There is no control \"" + name + "\". There are: " + Arrays.stream(all).map(m -> m.getName().startsWith("key.") ? m.getName().substring(4) : m.getName()).sorted().collect(Collectors.joining(", "))));
        InputConstants.Key key = InputConstants.getKey(mapping.saveString());
        if (key.equals(InputConstants.UNKNOWN)) throw new PageHands.Missed("The user has no key for \"" + name + "\"");
        return key;
    }

    private static void hold(InputConstants.Key key, boolean down) {
        if (key.getType() == InputConstants.Type.MOUSE) OsInput.mouse(key.getValue(), down);
        else OsInput.key(key.getValue(), down ? InputConstants.PRESS : InputConstants.RELEASE);
    }

    /** 点 {@code at} を見る。 */
    public void look(Vec3 at) {
        Vec3 d = at.subtract(OnGame.call(() -> player().getEyePosition()));
        turn((float) Math.toDegrees(Mth.atan2(-d.x, d.z)), (float) -Math.toDegrees(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z))));
    }

    public void turn(float yaw, float pitch) {
        OnGame.run(() -> {
            LocalPlayer player = player();
            player.setYRot(yaw);
            player.yRotO = yaw;
            player.setXRot(pitch);
            player.xRotO = pitch;
        });
        frames(3);
        pause(100);
    }

    /** ワールドに貼ったページの点（CSS px）を見る。 */
    public void look(String page, double x, double y) {
        look(OnGame.call(() -> {
            LocalPlayer player = player();
            Vec3 at = SurfaceHitResolver.pointAt(Minecraft.getInstance(), page, x, y);
            if (at == null) throw new PageHands.Missed("The page " + page + " is not on blocks near the player");
            double away = at.distanceTo(player.getEyePosition());
            if (away > player.blockInteractionRange()) throw new PageHands.Missed(String.format(Locale.ROOT, "The page is %.1f blocks away, and the player reaches %.1f. Go closer.", away, player.blockInteractionRange()));
            return at;
        }));
    }

    /** コマンドを、プレイヤーが打ったのと同じに実行し、答えの行を待つ（何も言わないコマンドもある）。 */
    public void command(String line) {
        String command = line.strip().startsWith("/") ? line.strip().substring(1) : line.strip();
        Object before = OnGame.call(() -> {
            allowed("/" + command);
            Object newest = GameState.newest();
            player().connection.sendCommand(command);
            return newest;
        });
        until(() -> GameState.newest() != before, 1000);
        frames(3);
    }

    private static void allowed(String chat) { if (publishes(chat)) throw new PageHands.Missed("Opening the world to LAN is only for the user."); }

    /** チャットの行 {@code chat} が、ワールドを LAN に公開するコマンドか（{@code execute … run} の後も見る）。 */
    static boolean publishes(String chat) { return chat.strip().matches("(?s)/\\s*(.*\\srun\\s+)?(minecraft:)?publish(\\s.*)?"); }

    private static LocalPlayer player() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) throw new PageHands.Missed("There is no world. The step {\"world\": \"new\"} makes one for tests.");
        return player;
    }

    // ------------------------------------------------------------------ 待つ

    public void pause(int ms) {
        if (System.currentTimeMillis() + ms > end) throw late();
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted");
        }
    }

    private static PageHands.Missed late() { return new PageHands.Missed("The steps take longer than " + MOST_MS / 1000 + " seconds. Send fewer at once."); }

    /** ゲームが {@code count} フレームを描くまで。 */
    private void frames(int count) {
        CompletableFuture<Void> drawn = new CompletableFuture<>();
        int[] left = {count};
        OnGame.run(() -> new ClientEvents().frameEndUntil(() -> {
            if (--left[0] > 0) return false;
            drawn.complete(null);
            return true;
        }));
        OnGame.await(drawn);
    }

    /** Minecraft のスレッドで {@code done} を聞き続ける。{@code ms} の間に真にならなければ false。 */
    private boolean until(BooleanSupplier done, int ms) {
        for (long stop = Math.min(end, System.currentTimeMillis() + ms); ; pause(20)) {
            if (OnGame.call(done::getAsBoolean)) return true;
            if (System.currentTimeMillis() + 20 > stop) return false;
        }
    }

    /** 文 {@code text} が、画面かページか、手順を始めた後のチャットに出るまで。 */
    public void waitFor(String text, int ms) {
        for (long stop = Math.min(end, System.currentTimeMillis() + ms); ; pause(50)) {
            boolean there = OnGame.call(() -> {
                Screen screen = GameScreen.now();
                return GameState.said(chat, text) || screen != null && (GameScreen.name(screen).contains(text) || GameScreen.parts(screen).stream().anyMatch(p -> p.text().contains(text)));
            });
            if (there || onPages.test(text)) return;
            if (System.currentTimeMillis() + 50 > stop) throw new PageHands.Missed("\"" + text + "\" did not appear in " + ms + " ms");
        }
    }

    /** 名前に {@code name} を含む画面が開くまで（空なら、画面が無くなるまで）。 */
    public void waitForScreen(String name, int ms) {
        boolean there = until(() -> {
            Screen screen = GameScreen.now();
            return screen == null ? name.isEmpty() : !name.isEmpty() && GameScreen.name(screen).contains(name);
        }, ms);
        if (!there) throw new PageHands.Missed((name.isEmpty() ? "A screen is still open" : "No screen named \"" + name + "\" opened") + " after " + ms + " ms");
        frames(2);
    }

    // ------------------------------------------------------------------ 場面

    /** 確認用の平らなワールドを、新しく作って入る。前にツールが作ったものは、消して作り直す。 */
    public void newWorld() {
        leave();
        OnGame.run(() -> {
            refuse(GameScreen.closed(GameScreen.now()));
            clear();
            Worlds.create(WORLD);
        });
        Minecraft mc = Minecraft.getInstance();
        if (!until(() -> mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null, MOST_MS)) throw new PageHands.Missed("The world is not ready yet. Call \"game\" to see how far it is.");
        frames(5);
    }

    /** ツールが前に作ったワールドを消し、これから作るワールドに印を付ける準備をする。印の無い同じ名前のワールドは、プレイヤーのものなので触らない。 */
    private static void clear() {
        Path world = Minecraft.getInstance().getLevelSource().getLevelPath(WORLD);
        try {
            if (Files.exists(world)) {
                if (!Files.isRegularFile(world.resolve(MARK))) throw new PageHands.Missed("There is a world in the folder saves/" + WORLD + " that these tools did not make. Ask the user to rename it.");
                try (var old = Minecraft.getInstance().getLevelSource().createAccess(WORLD)) {
                    old.deleteLevel();
                }
            }
            Files.createDirectories(world);
            Files.writeString(world.resolve(MARK), "The AI tools of EnderFrameLib DevTools made this world for tests. They delete it when they make the next one.\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** ワールドを離れて、タイトルの画面へ戻る（ワールドは保存される）。 */
    public void leave() {
        if (OnGame.call(() -> Minecraft.getInstance().level == null)) return;
        OnGame.run(Worlds::leave);
        if (!until(() -> Minecraft.getInstance().level == null && GameScreen.now() instanceof TitleScreen, 30_000)) throw new PageHands.Missed("The world is still closing");
    }

    /** 資源（ページ・言語・絵）を読み直す。 */
    public void reload() {
        OnGame.await(OnGame.call(() -> Minecraft.getInstance().reloadResourcePacks()));
        until(() -> Minecraft.getInstance().getOverlay() == null, 10_000);
        frames(3);
    }

    /** 設定を変える（つながりが終わったら戻る）。窓は 0、GUI の大きさは負、言語は空なら変えない。変えた後の値を返す（窓に入らない大きさは、Minecraft が下げる）。 */
    public String set(int guiScale, int width, int height, String language) {
        if (width > 0) {
            OnGame.run(() -> settings.window(width, height));
            frames(3); // 窓が新しい大きさになってから、入る大きさを決める
        }
        OnGame.run(() -> {
            if (guiScale >= 0) settings.guiScale(guiScale);
            if (!language.isEmpty()) settings.language(language);
        });
        if (!language.isEmpty()) reload();
        frames(5);
        return OnGame.call(() -> {
            var window = Minecraft.getInstance().getWindow();
            return "Now GUI scale " + (int) window.getGuiScale() + ", " + GameState.window() + ", language " + Minecraft.getInstance().getLanguageManager().getSelected() + ".";
        });
    }
}
