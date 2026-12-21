package com.nishiyu.enderframelib.devtest;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import java.util.List;

/**
 * ブロックを並べて亀に絵を描かせる試験用サイト {@code enderframelib:blocks_test} の本体。
 * 開発の起動（{@code mod/src/devTest}）の中だけで完結し、公開の {@code io.github.bulixengine.web} API だけを使う（M6f-7T）。
 */
public final class BlocksApp {
    /** 1 手の間（ミリ秒）。 */
    static final int STEP_MS = 120;

    private final BlockEditor editor;
    private final Turtle turtle;
    private final Window window;
    private final Element run;
    private int timer;

    private BlocksApp(Window window) {
        this.window = window;
        this.turtle = new Turtle(window.getDocument());
        this.editor = new BlockEditor(window, () -> { });
        this.run = window.getDocument().getElementById("run");
        run.addEventListener("click", e -> start());
        window.getDocument().getElementById("clear-stage").addEventListener("click", e -> {
            stop();
            turtle.reset();
        });
        window.getDocument().getElementById("clear-script").addEventListener("click", e -> {
            stop();
            editor.clear();
            editor.say("ブロックを全部消した");
        });
    }

    /** 頁の部品をつなぐ（論理の側から呼ぶ）。 */
    public static BlocksApp wire(Window window) {
        return new BlocksApp(window);
    }

    /** スクリプトを最初から動かす（亀は真ん中から）。 */
    void start() {
        stop();
        turtle.reset();
        List<Program.Command> commands = editor.commands();
        List<Element> blocks = editor.blocks();
        List<Integer> order = Program.expand(commands);
        if (order.isEmpty()) {
            editor.say("動かす命令が無い");
            return;
        }
        run.setAttribute("disabled", "");
        int[] at = {0};
        timer = window.setInterval(() -> {
            for (Element b : blocks) b.getClassList().remove("running");
            if (at[0] >= order.size()) {
                stop();
                editor.say(order.size() + " 手を動かした（線 " + turtle.segments() + " 本）"
                        + (order.size() >= Program.MAX_STEPS ? "。手が多すぎるので打ち切った" : ""));
                return;
            }
            int i = order.get(at[0]++);
            blocks.get(i).getClassList().add("running");
            turtle.step(commands.get(i));
        }, STEP_MS);
    }

    private void stop() {
        if (timer != 0) window.clearInterval(timer);
        timer = 0;
        run.removeAttribute("disabled");
        for (Element b : editor.blocks()) b.getClassList().remove("running");
    }

    BlockEditor editor() {
        return editor;
    }

    Turtle turtle() {
        return turtle;
    }
}
