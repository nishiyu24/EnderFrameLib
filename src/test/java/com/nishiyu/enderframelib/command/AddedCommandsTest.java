package com.nishiyu.enderframelib.command;

import static com.nishiyu.enderframelib.command.CommandSide.CLIENT;
import static com.nishiyu.enderframelib.command.CommandSide.SERVER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ほかの MOD が /ef に足すコマンド（EF13-10）。 */
class AddedCommandsTest {
    private final AddedCommands added = new AddedCommands(EnderFrameCommands::ownWords);

    /** 続きの語 1 つだけの木。 */
    private static BiConsumer<LiteralArgumentBuilder<CommandSourceStack>, CommandBuildContext> tree(String next) {
        return (at, context) -> at.then(Commands.literal(next).executes(c -> 1));
    }

    /** 本体のコマンドが無い所に登録したときの {@code /ef}。何も足していなければ空。 */
    private CommandNode<CommandSourceStack> build(CommandSide side) {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        added.register(dispatcher, side, null);
        CommandNode<CommandSourceStack> root = dispatcher.getRoot().getChild("ef");
        return root != null ? root : Commands.literal("ef").build();
    }

    private String refused(CommandSide side, String mod, String word) {
        return assertThrows(IllegalArgumentException.class, () -> added.add(side, mod, word, tree("x"))).getMessage();
    }

    @Test
    @DisplayName("足した語が、足した側の木にだけ出る。作るたびに、木を作る関数を呼び直す")
    void theWordAppearsOnItsSide() {
        int[] built = {0};
        added.add(SERVER, "mymod", "mine", (at, context) -> at.then(Commands.literal("n" + ++built[0])));
        added.add(CLIENT, "mymod", "mine", tree("look"));
        added.add(CLIENT, "other", "second", tree("go"));
        assertEquals(Set.of("mine"), names(build(SERVER)));
        assertEquals(2, built[0], "/ef と /enderframe の 1 回ずつ");
        assertEquals(Set.of("mine", "second"), names(build(CLIENT)));
        assertEquals(Set.of("look"), names(build(CLIENT).getChild("mine")));
        assertEquals(Set.of("n4"), names(build(SERVER).getChild("mine")), "前の木を使い回さない");
    }

    private static Set<String> names(CommandNode<CommandSourceStack> node) {
        Set<String> out = new TreeSet<>();
        node.getChildren().forEach(child -> out.add(child.getName()));
        return out;
    }

    @Test
    @DisplayName("本体の語と、ほかの MOD の語は断り、両方の名前を言う")
    void aWordThatIsTakenIsRefused() {
        added.add(SERVER, "first", "tools", tree("a"));
        for (CommandSide side : CommandSide.values()) {
            assertEquals("second cannot add /ef tools: first has it already", refused(side, "second", "tools"));
            for (String own : List.of("open", "screen", "debug", "settings")) assertEquals("second cannot add /ef " + own + ": it is a command of enderframelib", refused(side, "second", own));
        }
        assertEquals("first adds /ef tools twice", refused(SERVER, "first", "tools"));
        added.add(CLIENT, "first", "tools", tree("b"));
        assertEquals(Set.of("a"), names(build(SERVER).getChild("tools")), "断ったものは残らない");
    }

    @Test
    @DisplayName("1 つの MOD が持つのは 1 語だけ。語に使えるのは、打ちやすい字だけ")
    void oneWordForEachMod() {
        added.add(SERVER, "mymod", "mine", tree("a"));
        assertEquals("mymod cannot add /ef more: it has /ef mine, put the command below that", refused(CLIENT, "mymod", "more"));
        for (String bad : List.of("", "Two", "a b", "a:b", "語")) assertTrue(refused(SERVER, "other", bad).contains("a-z"), bad);
        assertTrue(refused(SERVER, " ", "word").contains("mod id"));
    }

    @Test
    @DisplayName("1 つの MOD が木を作れなくても、ほかの MOD と本体のコマンドは使える")
    void oneBrokenTreeDoesNotTakeTheOthers() {
        added.add(SERVER, "broken", "bad", (at, context) -> { throw new IllegalStateException("on purpose"); });
        added.add(SERVER, "mymod", "mine", tree("a"));
        int[] built = {0};
        added.add(SERVER, "half", "once", (at, context) -> { if (++built[0] == 2) throw new IllegalStateException("on purpose"); });
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        added.register(dispatcher, SERVER, null);
        for (String root : AddedCommands.ROOTS) assertEquals(Set.of("mine"), names(dispatcher.getRoot().getChild(root)), root);
        assertEquals(Set.of(), names(build(CLIENT)), "クライアントには何も足していない");
    }

    @Test
    @DisplayName("/ef と /enderframe の両方に出て、本体の権限が下限になる。足した側は、上げることだけができる")
    void bothRootsHaveItBehindTheSamePermission() {
        added.add(SERVER, "mymod", "mine", (at, context) -> at.requires(source -> source.hasPermission(4)).executes(c -> 1));
        added.add(SERVER, "open", "for_all", (at, context) -> at.requires(source -> true).executes(c -> 1));
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        EnderFrameCommands.register(dispatcher);
        added.register(dispatcher, SERVER, null);
        for (String root : List.of("ef", "enderframe")) {
            assertEquals(List.of(false, false, true), List.of(0, 2, 4).stream().map(level -> runs(dispatcher, root + " mine", level)).toList(), root);
            assertEquals(List.of(false, true, true), List.of(0, 2, 4).stream().map(level -> runs(dispatcher, root + " for_all", level)).toList(), root);
        }
    }

    private static boolean runs(CommandDispatcher<CommandSourceStack> dispatcher, String line, int permission) {
        CommandSourceStack source = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, permission, "test", Component.literal("test"), null, null);
        try {
            return dispatcher.execute(line, source) == 1;
        } catch (CommandSyntaxException e) {
            return false;
        }
    }
}
