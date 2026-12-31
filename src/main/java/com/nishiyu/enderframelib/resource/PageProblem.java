package com.nishiyu.enderframelib.resource;

import org.jetbrains.annotations.Nullable;

/**
 * ページを作る人が直せる間違い 1 つ（{@link PageProblems}）。
 *
 * @param subject 何が（ファイル・動作・鍵の名前。無ければ空）
 * @param detail  どうなったか（例外の文など。無ければ空）
 * @param file    起きた所のファイル（分からなければ null）
 * @param line    その行（1 から。分からなければ 0）
 * @param count   起きた回数
 */
public record PageProblem(ProblemKind kind, String subject, String detail, @Nullable String file, int line, int count) {}
