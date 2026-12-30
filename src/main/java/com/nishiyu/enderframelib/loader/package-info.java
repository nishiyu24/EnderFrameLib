/**
 * MOD ローダー（NeoForge）に触る唯一のパッケージ（EF10-3）。登録・知らせ・通信・設定・ローダーへの問い合わせの口を持ち、ほかのパッケージは、
 * ここの型だけを使う（{@code LoaderBoundaryTest}）。口の引数と戻り値は、ローダーの型を含まない。
 *
 * <p>別のローダーでは、{@code src/mc} が Minecraft の版で違う型を差し替えるのと同じやり方で、このパッケージの同じ名前の型を差し替える。
 * そのため、ここには「ローダーに頼む」ことだけを書き、判断はほかのパッケージに置く。</p>
 */
@ApiStatus.Internal
package com.nishiyu.enderframelib.loader;

import org.jetbrains.annotations.ApiStatus;
