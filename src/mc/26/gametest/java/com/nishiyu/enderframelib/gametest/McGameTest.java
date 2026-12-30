package com.nishiyu.enderframelib.gametest;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 26 には無い、1.21.1 の {@code @GameTest}（改名の表 {@code src/mc/26.renames} が、ここへ替える）。{@link McGameTests} が登録する。 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface McGameTest {
    /** 置く構造物（{@code data/enderframelib/structure}）。 */
    String template();

    /** 同じ組の試験は同時に、違う組は順に流れる。 */
    String batch();

    int timeoutTicks() default 100;
}
