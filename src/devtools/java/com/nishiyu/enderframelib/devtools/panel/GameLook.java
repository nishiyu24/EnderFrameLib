package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.devtools.game.GamePart;
import com.nishiyu.enderframelib.devtools.game.GameTree;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/** ゲームの画面を見る（EF13-16）: 開いている画面の部品とアイテムの枠（どの MOD の画面でも）と、HUD の層。 */
final class GameLook implements Look {
    static final String ID = "game:";
    /** 初めに開いておく深さ。 */
    private static final int OPEN_DEPTH = 2;
    private final PanelWindow window;
    private final Branches<Object> tree = new Branches<>();
    private List<GamePart> parts = List.of();
    private WeakReference<Screen> of = new WeakReference<>(null);
    private long readAt = Long.MIN_VALUE / 2;
    private @Nullable Object pointed;

    GameLook(PanelWindow window) { this.window = window; }

    @Override public String id() { return ID; }

    @Override public Branches<Object> tree() { return tree; }

    void show(GamePart part) { tree.show(part.at()); }

    @Override
    public void read(long time) {
        Screen screen = window.gameScreen();
        if (screen != of.get()) { // 前の画面の部品は、もう無い
            of = new WeakReference<>(screen);
            tree.forgetOpen();
            readAt = Long.MIN_VALUE / 2;
        }
        if (!tree.takeChange() && time - readAt < EVERY_MS) return;
        readAt = time;
        parts = GameTree.read(screen, window.layers());
        Object to = tree.takeReveal();
        tree.read(Outline.of(parts, new Shape(), tree.open(), (part, depth) -> depth < OPEN_DEPTH && !part.at().equals(GameTree.SLOTS) && !(screen != null && part.at().equals(GameTree.HUD)), to), tree.folds(), to);
        if (tree.chosen() != null && GameTree.find(parts, tree.chosen()) == null) tree.choose(null);
    }

    @Override
    @SuppressWarnings("unchecked") // この木の行は、全てゲームの部品
    public void press(Outline.Row<?> row, boolean fold) { tree.press((Outline.Row<Object>) row, fold); }

    @Override public void over(@Nullable Object at) { pointed = at; }

    @Override public @Nullable PageMarks.Spot chosen() { return spot(tree.chosen()); }

    @Override public @Nullable PageMarks.Spot pointed() { return pointed == null || pointed.equals(tree.chosen()) ? null : spot(pointed); }

    private @Nullable PageMarks.Spot spot(@Nullable Object at) {
        GamePart part = at == null || of.get() != window.gameScreen() ? null : GameTree.find(parts, at);
        return part == null ? null : new PageMarks.OnScreen(part);
    }

    @Override
    public List<Map<String, String>> details(String part) {
        GamePart chosen = GameTree.find(parts, tree.chosen());
        return chosen == null ? Details.note("enderframelib_devtools.panel.choose") : Details.game(chosen.type(), GameTree.facts(chosen, window::modOf));
    }

    @Override public @Nullable Map<String, String> box() { return null; }

    @Override
    public void rest() {
        pointed = null;
        parts = List.of();
        of = new WeakReference<>(null);
    }

    /** 部品の行: 種類の名前と、書いてある字。 */
    private record Shape() implements Outline.Shape<Object, GamePart> {
        @Override public Object key(GamePart part) { return part.at(); }

        @Override public List<GamePart> inside(GamePart part) { return part.inside(); }

        @Override
        public List<Outline.Piece> pieces(GamePart part) {
            Outline.Piece type = new Outline.Piece("t", part.type());
            return part.text().isEmpty() ? List.of(type) : List.of(type, new Outline.Piece("v", " \"" + part.text() + "\""));
        }
    }
}
