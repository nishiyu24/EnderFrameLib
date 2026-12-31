package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SizeWait;
import com.nishiyu.enderframelib.client.PageTool;
import com.nishiyu.enderframelib.client.gui.PageTyping;
import com.nishiyu.enderframelib.client.renderer.PageCanvas;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.devtools.game.GamePart;
import com.nishiyu.enderframelib.devtools.game.GameTree;
import com.nishiyu.enderframelib.devtools.time.FrameSource;
import com.nishiyu.enderframelib.devtools.time.GameClock;
import com.nishiyu.enderframelib.devtools.window.WindowPaint;
import com.nishiyu.enderframelib.devtools.window.WindowSide;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import com.nishiyu.enderframelib.loader.client.ScreenInput;
import io.github.bulixengine.host.TextureHandle;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * F12 で窓の右に付くパネル（EF13-12）。本体が {@code META-INF/services} で見つける。{@link #start} までは何もせず、閉じている間は、エラーの数の
 * 印のほかに何も描かず、何も読まない。出している間は、ゲームの描く所そのものを左へ狭め、右に残った所へ描く（{@link WindowSide}）。重ねる形では、
 * 窓に出るどの物よりも手前に描く。どちらでも、押されたのは先に受ける。Minecraft のスレッドだけ。
 */
public final class DevPanel implements PageTool {
    /** パネルのページの、ファイルとセッションの名前。 */
    public static final String ID = "enderframelib_devtools:panel";
    private static final int BACK = 0xFF14181D, EDGE = 0xFF35C9A5;
    /** パネルを押した後に、画面でなくパネルのページが受けるキー。 */
    private static final Set<Integer> KEYS = Set.of(GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_LEFT,
            GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_END, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN);

    private final PageMarks marks = new PageMarks();
    private final SizeWait size = new SizeWait();
    private @Nullable PanelWindow window;
    private volatile @Nullable PanelContent content;
    private @Nullable PanelProblems problems;
    private @Nullable KeyMapping key;
    private @Nullable FrameSource clock;

    private boolean open, beside = true;
    /** 出している間に使う物（ページ・HUD の層の聞き手・計測の口）を、まだ片付けていないか。 */
    private boolean working;
    /** 使う人が決めた幅（CSS px。0 なら決めていない）。 */
    private int wanted;
    private boolean picking, focused, inside;
    /** 押している間のボタン（パネルの中で押したもの。無ければ −1）と、パネルが取った、ページの上での押下。 */
    private int held = -1, taken = -1;
    /** 端をつかんでいる間の、動かした先（GUI の単位。つかんでいなければ NaN）。 */
    private double edge = Double.NaN;

    /** ローダーが受け手を登録できるときに、1 度呼ぶ。 */
    public void start(ClientEvents events, KeyMapping key, PanelProblems problems, PanelTools tools) {
        start(new PanelWindow(), key, problems, tools, new GameClock());
        events.frameStart(this::frameStarts);
        events.aboveEverything(this::hasWork, this::draw);
        events.screenInputFirst(new Input());
        events.tooltip(tip -> covers(window.mouseX(), window.mouseY()));
        events.tickEnd(this::tick);
    }

    void start(PanelWindow window, @Nullable KeyMapping key, PanelProblems problems, PanelTools tools, FrameSource clock) {
        this.clock = clock;
        this.window = window;
        this.key = key;
        this.problems = problems;
        content = new PanelContent(problems, tools, window, clock, new PanelContent.Around() {
            @Override public void pick() { picking = !picking; }

            @Override
            public void side() {
                beside = !beside;
                arrange();
            }

            @Override public void hide() { close(); }
        });
    }

    private void tick() {
        while (key.consumeClick()) if (window.allowed() && window.screen() == null) openAlone();
        if (!showing()) putAway();
    }

    /** ワールドで押した: カーソルをパネルへ渡す（出ていなければ開く）。 */
    private void openAlone() {
        if (!open) content.openedAlone();
        open = true;
        window.openAlone();
    }

    /** 今、出しているか。開いたら、閉じるまでどの画面でも出す（遊んでいる間も。EF13-16）。 */
    boolean showing() { return open && content != null && window.allowed(); }

    private void close() {
        if (!open) return;
        open = false;
        putAway();
        arrange();
        window.closeAlone();
    }

    void frameStarts() {
        marks.clear();
        if (content == null) return;
        if (showing()) {
            working = true;
            window.watch(clock.times().sections());
            window.frameStarts();
        }
        arrange();
    }

    /**
     * 「並べて表示」の間の、窓の分け方。拡大率と、使う人が決めた幅は、作ったときの物を持ち続ける: ゲームは 1 フレームの間に何度も窓の幅を聞くので、途中で
     * 変わってはならない。
     */
    private record Beside(DevPanel panel, float density, int wanted) implements WindowSide {
        @Override public int gameWidth(int window) { return PanelPlace.left(window, density, wanted); }

        @Override public void paint(int game, int window, int height) { panel.paintBeside(game, window, height); }
    }

    private @Nullable WindowSide wantedSide() { return showing() && beside && window.divides() ? new Beside(this, window.density(), wanted) : null; }

    /** ゲームを、パネルの左の幅に組む（出していないか、重ねる形なら、窓の幅に戻す）。形が変わる所の全てで呼ぶ。 */
    private void arrange() {
        if (Objects.equals(window.side(), wantedSide())) return;
        window.later(() -> {
            WindowSide side = wantedSide();
            if (!Objects.equals(window.side(), side)) window.divide(side);
        });
    }

    /** 出していない間は、ページも持たず、ゲームに何も残さない（ワールドを離れて、ページだけが先に閉じていても）。 */
    private void putAway() {
        if (!working) return;
        working = false;
        picking = focused = inside = false;
        held = taken = -1;
        edge = Double.NaN;
        content.rest();
        window.unwatch();
        content.page.hide();
    }

    private PanelPlace place() { return PanelPlace.of(window.pixels(), window.tall(), window.density(), wanted, window.across(), window.down()); }

    // ------------------------------------------------------------------ 本体の口

    @Override
    public void opens(SessionContext session) {
        PanelContent content = this.content;
        if (content != null) content.opens(session);
    }

    @Override
    public void drawn(SessionContext session, double x, double y, float scale) { if (content != null && window.allowed()) marks.drawn(session, x, y, scale); }

    @Override
    public boolean covers(double x, double y) {
        if (!showing() || window.screen() == null) return false;
        PanelPlace at = place();
        return picking || held >= 0 || !Double.isNaN(edge) || at.over(x) || at.grip(x);
    }

    @Override
    public boolean key(KeyPress press) {
        if (content == null || !window.allowed()) return false;
        if (press.is(key) && !(press.screen() instanceof KeyBindsScreen) && !(press.code() < GLFW.GLFW_KEY_ESCAPE && (typing() || types(press.screen())))) {
            toggle();
            return true;
        }
        if (!showing()) return false;
        if (picking && press.code() == GLFW.GLFW_KEY_ESCAPE) {
            picking = false;
            return true;
        }
        if (!focused) return false;
        if (content.key(press.code(), press.modifiers())) return true;
        if (typing() && press.code() == GLFW.GLFW_KEY_ESCAPE) {
            content.leaveField();
            return true;
        }
        if (!typing() && !KEYS.contains(press.code())) return false;
        content.page.session().input().key(press.code(), press.scanCode(), press.modifiers(), true, false);
        return true;
    }

    /** パネルの欄に打っているか。その間のキーは、全てパネルが受ける。 */
    private boolean typing() {
        SessionContext page = focused && showing() ? content.page.session() : null;
        return page != null && page.inputState().editing();
    }

    /** 画面の欄に文字を打っているか（文字のキーに割り当てた人が、欄に打てなくならないように）。 */
    private static boolean types(@Nullable Screen screen) {
        return screen != null && screen.getFocused() instanceof EditBox || PageTyping.typing(screen);
    }

    void toggle() {
        if (showing()) {
            close();
            return;
        }
        open = true;
        arrange();
    }

    // ------------------------------------------------------------------ 描く

    private boolean hasWork() {
        marks.settle();
        return content != null && window.allowed() && (showing() || marks.any(problems::known));
    }

    /** パネル自身の時間は、ゲームの時間に入れない。 */
    private void draw(GuiGraphics graphics) {
        clock.times().sections().aside();
        try {
            drawAll(graphics);
        } finally {
            clock.times().sections().back();
        }
    }

    private void drawAll(GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        if (!showing()) {
            marks.problems(graphics, font, problems::known, key.getTranslatedKeyMessage());
            return;
        }
        PanelPlace at = place();
        double x = window.mouseX(), y = window.mouseY();
        PageMarks.Spot under = picking && !at.over(x) ? spot(x, y) : null;
        marks.frame(graphics, font, content.chosen(), PageMarks.CHOSEN, under == null, true);
        PageMarks.Spot pointed = under != null ? under : content.pointed();
        marks.frame(graphics, font, pointed, PageMarks.POINTED, true, !marks.parts(graphics, pointed));
        frame(at, x, y, System.currentTimeMillis());
        if (window.side() == null) paintOver(graphics, at);
    }

    /** 重ねる形: ゲームの絵の中の、一番手前に描く。 */
    private void paintOver(GuiGraphics graphics, PanelPlace at) {
        double unit = window.guiScale();
        graphics.fill((int) Math.ceil(at.left() / unit), 0, graphics.guiWidth(), graphics.guiHeight(), BACK);
        if (ready(at)) {
            PageCanvas canvas = PageCanvas.gui(graphics);
            canvas.push(at.left() / unit, 0, (float) (at.density() / unit));
            SurfaceRenderer.drawView(ID, SurfaceStyle.gui(true), canvas);
            canvas.flush();
            canvas.pop();
        }
        int line = (int) Math.round(line(at) / unit);
        if (line >= 0) graphics.fill(line - 1, 0, line + 1, graphics.guiHeight(), EDGE);
    }

    /** 並べて表示する形: ゲームの絵の右に残った所へ、窓に直に描く。読み込みの幕が出ている間も、残った所は必ず塗る。 */
    private void paintBeside(int game, int width, int height) {
        clock.times().sections().aside();
        try {
            PanelPlace at = place();
            TextureHandle[] page = new TextureHandle[1];
            if (ready(at)) SurfaceRenderer.drawView(ID, SurfaceStyle.gui(true), PageCanvas.picture(at.density(), picture -> page[0] = picture));
            try (WindowPaint paint = new WindowPaint(height)) {
                paint.fill(game, 0, width - game, height, BACK);
                if (page[0] != null) paint.picture(page[0], game, 0);
                int line = (int) Math.round(line(at)), half = Math.max(1, Math.round(at.density()));
                if (line >= 0) paint.fill(line - half, 0, 2 * half, height, EDGE);
            }
        } finally {
            clock.times().sections().back();
        }
    }

    /** パネルのページを、この大きさで描けるか。 */
    private boolean ready(PanelPlace at) {
        SessionContext page = content.page.session();
        return page != null && page.frame().hasScene() && !size.waits(page, at.width(), at.height());
    }

    /** 端に出す線の場所（窓の画素。出さないなら負）: つかんで動かしている先か、つかめる所を指しているとき。 */
    private double line(PanelPlace at) {
        if (!Double.isNaN(edge)) return edge / at.across();
        return window.screen() != null && held < 0 && at.grip(window.mouseX()) ? at.left() : -10_000;
    }

    /** 1 フレームの分の、描かない仕事: ページを開き、値を渡し、ポインターを届ける。 */
    void frame(PanelPlace at, double x, double y, long time) {
        working = true;
        SessionContext page = content.page.openForTool(at.size());
        page.stillInUse();
        page.seen();
        content.showState(picking, beside, window.screen() != null || key == null ? null : Component.translatable("enderframelib_devtools.panel.playing", key.getTranslatedKeyMessage()).getString());
        content.frame(time, front());
        boolean over = window.screen() != null && at.over(x) && Double.isNaN(edge);
        if (over || held >= 0) page.input().hover(at.pageX(x), at.pageY(y));
        else if (inside) page.input().leave();
        inside = over;
    }

    /** 一番手前のページ。ほかの画面を開いている間の HUD は、その後ろにある。 */
    private @Nullable SessionContext front() {
        SessionContext front = marks.front();
        return front != null && window.gameScreen() != null && window.isHud(front) ? null : front;
    }

    /** 点にある、一番手前の物: 画面のページの要素、画面の部品、HUD のページの要素、ワールドのページの要素の順。 */
    private @Nullable PageMarks.Spot spot(double x, double y) {
        PageMarks.OnPage flat = marks.at(x, y);
        Screen screen = window.gameScreen();
        if (flat != null && (screen == null || !window.isHud(flat.session()))) return flat;
        GamePart part = screen == null ? null : GameTree.at(GameTree.read(screen, List.of()), x, y);
        if (part != null && !(part.at() instanceof Screen && flat != null)) return new PageMarks.OnScreen(part);
        return flat != null ? flat : window.inWorld(x, y);
    }

    // ------------------------------------------------------------------ 押す

    /** 画面とほかの MOD より先に受ける入力。 */
    final class Input implements ScreenInput {
        @Override
        public boolean pressed(double x, double y, int button) {
            if (!showing()) return false;
            PanelPlace at = place();
            if (button == 0 && at.grip(x)) {
                edge = x;
                return true;
            }
            focused = at.over(x);
            if (focused) {
                held = button;
                content.pressed();
                SessionContext page = content.page.session();
                if (page != null) page.input().press(at.pageX(x), at.pageY(y), button);
                return true;
            }
            if (!picking) return false;
            taken = button;
            PageMarks.Spot spot = button == 0 ? spot(x, y) : null;
            if (spot != null) content.choose(spot);
            if (spot != null || button != 0) picking = false;
            return true;
        }

        @Override
        public boolean dragged(double x, double y) {
            if (!Double.isNaN(edge)) {
                edge = x;
                return true;
            }
            return held >= 0 || taken >= 0; // 動きは、毎フレームの hover が届ける
        }

        @Override
        public boolean released(double x, double y, int button) {
            if (!Double.isNaN(edge)) {
                wanted = Math.max(1, place().widthTo(edge)); // 離してから 1 度だけ変える（変えるたびに、ページとパネルを組み直す）
                edge = Double.NaN;
                arrange();
                return true;
            }
            if (button == taken) {
                taken = -1;
                return true;
            }
            if (button != held) return false;
            held = -1;
            PanelPlace at = place();
            SessionContext page = content.page.session();
            if (page != null) page.input().release(at.pageX(x), at.pageY(y), button);
            return true;
        }

        @Override
        public boolean wheel(double x, double y, double dx, double dy) {
            if (!showing() || !place().over(x)) return false;
            SessionContext page = content.page.session();
            if (page != null) page.input().wheel(place().pageX(x), place().pageY(y), dx, dy);
            return true;
        }

        @Override
        public boolean keyReleased(KeyPress press) {
            if (!focused || !showing() || !typing() && !KEYS.contains(press.code())) return false;
            content.page.session().input().key(press.code(), press.scanCode(), press.modifiers(), false, false);
            return true;
        }

        @Override
        public boolean typed(String text) {
            if (!focused || !showing()) return false;
            if (typing() && text.codePoints().noneMatch(Character::isISOControl)) content.page.session().input().text(text);
            return true;
        }
    }

    PanelContent content() { return content; }

    PageMarks marks() { return marks; }

    boolean picking() { return picking; }
}
