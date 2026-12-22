package com.nishiyu.enderframelib.devtest;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ブロックの命令の並びと、その文字の形（1 行 1 命令。{@code move 30}・{@code right 90}・{@code left 90}・
 * {@code repeat 4} … {@code end}・{@code pen}）。
 */
final class Program {
    private Program() {}

    record Command(String op, int arg) {
        Command {
            if (!isOp(op)) throw new IllegalArgumentException("知らない命令: " + op);
        }

        String text() {
            return switch (op) {
                case "end", "pen" -> op;
                default -> op + " " + arg;
            };
        }

        String label() {
            return switch (op) {
                case "move" -> arg + " 歩うごく";
                case "right" -> "右へ " + arg + "° まわる";
                case "left" -> "左へ " + arg + "° まわる";
                case "repeat" -> arg + " 回くりかえす";
                case "end" -> "ここまで";
                default -> "ペンの色を変える";
            };
        }
    }

    record Parsed(List<Command> commands, int skipped) {}

    static final int MAX_STEPS = 5000;

    static boolean isOp(String op) {
        return switch (op) {
            case "move", "right", "left", "repeat", "end", "pen" -> true;
            default -> false;
        };
    }

    static Parsed parse(String text) {
        List<Command> out = new ArrayList<>();
        int skipped = 0;
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] w = line.split("\\s+");
            String op = w[0].toLowerCase(Locale.ROOT);
            if (!isOp(op)) {
                skipped++;
                continue;
            }
            int arg = 0;
            if (!op.equals("end") && !op.equals("pen")) {
                if (w.length < 2) {
                    skipped++;
                    continue;
                }
                try {
                    arg = Integer.parseInt(w[1]);
                } catch (NumberFormatException e) {
                    skipped++;
                    continue;
                }
            }
            out.add(new Command(op, arg));
        }
        return new Parsed(out, skipped);
    }

    static String format(List<Command> commands) {
        StringBuilder sb = new StringBuilder();
        for (Command c : commands) sb.append(c.text()).append('\n');
        return sb.toString();
    }

    static List<Integer> expand(List<Command> commands) {
        List<Integer> out = new ArrayList<>();
        expand(commands, 0, commands.size(), out);
        return out;
    }

    private static void expand(List<Command> cs, int from, int to, List<Integer> out) {
        int i = from;
        while (i < to && out.size() < MAX_STEPS) {
            Command c = cs.get(i);
            if (c.op().equals("repeat")) {
                int close = matchingEnd(cs, i, to);
                for (int n = 0; n < c.arg() && out.size() < MAX_STEPS; n++) expand(cs, i + 1, close, out);
                i = close + 1;
            } else {
                if (!c.op().equals("end")) out.add(i);
                i++;
            }
        }
    }

    private static int matchingEnd(List<Command> cs, int repeat, int to) {
        int depth = 0;
        for (int i = repeat + 1; i < to; i++) {
            String op = cs.get(i).op();
            if (op.equals("repeat")) depth++;
            else if (op.equals("end") && depth-- == 0) return i;
        }
        return to;
    }
}
