package com.nishiyu.enderframelib.loader.client;

/**
 * 開いている画面へのマウスと文字を、画面とほかの MOD のどれよりも先に受ける側（{@link ClientEvents#screenInputFirst}）。座標は GUI の単位、ボタンと
 * キーは GLFW の番号。真を返したものは、画面にもほかの MOD にも届かない。
 */
public interface ScreenInput {
    boolean pressed(double x, double y, int button);

    /** ボタンを押したまま動いた。 */
    boolean dragged(double x, double y);

    boolean released(double x, double y, int button);

    boolean wheel(double x, double y, double dx, double dy);

    /** キーを離した（押したのは、文字の欄よりも先に {@code PageTool} が受ける）。 */
    boolean keyReleased(KeyPress key);

    boolean typed(String text);
}
