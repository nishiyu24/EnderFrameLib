package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.loader.Registration;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.world.flag.FeatureFlagSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** コマンドは、EnderFrameLib の無いクライアントも知っている型だけで送り、打っている間の確かめ方は変わらない（EF10-5）。 */
@ExtendWith(MinecraftTestBootstrap.class)
class IdArgumentWireTest {
    private static CommandDispatcher<SharedSuggestionProvider> client;

    /** 本体の全てのコマンドを、パケットのバイト列に通した、クライアントの側。 */
    @BeforeAll
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void sendToTheClient() {
        var types = BuiltInRegistries.COMMAND_ARGUMENT_TYPE;
        if (types.size() == 0) ArgumentTypeInfos.bootstrap(types); // ゲームの外では、Minecraft の起動が途中（ブロックの用意）で止まり、ここまで来ない
        IdArgument.register(new Registration(null, null));
        CommandDispatcher<CommandSourceStack> server = new CommandDispatcher<>();
        EnderFrameCommands.register(server);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ClientboundCommandsPacket.STREAM_CODEC.encode(buf, new ClientboundCommandsPacket((RootCommandNode) server.getRoot()));
            ClientboundCommandsPacket received = ClientboundCommandsPacket.STREAM_CODEC.decode(buf);
            assertEquals(0, buf.readableBytes());
            client = new CommandDispatcher<>(received.getRoot(CommandBuildContext.simple(RegistryAccess.EMPTY, FeatureFlagSet.of())));
        } finally {
            buf.release();
        }
    }

    @Test
    @DisplayName("送る引数の型は、全て Minecraft のもの")
    void onlyTypesOfMinecraftAreSent() {
        Set<String> types = new TreeSet<>();
        collect(client.getRoot(), types, Collections.newSetFromMap(new IdentityHashMap<>()));
        assertTrue(types.contains("minecraft:score_holder"), "ID の引数が無い: " + types);
        assertEquals(List.of(), types.stream().filter(id -> !id.startsWith("minecraft:") && !id.startsWith("brigadier:")).toList());
    }

    private static void collect(CommandNode<?> node, Set<String> into, Set<CommandNode<?>> seen) {
        if (!seen.add(node)) return;
        if (node instanceof ArgumentCommandNode<?, ?> argument) {
            var id = BuiltInRegistries.COMMAND_ARGUMENT_TYPE.getKey(ArgumentTypeInfos.byClass(argument.getType()));
            assertNotNull(id, "登録されていない型: " + argument.getName());
            into.add(id.toString());
        }
        node.getChildren().forEach(child -> collect(child, into, seen));
    }

    @Test
    @DisplayName("クライアントは、使える ID を全て受け、その後の引数まで読む（赤くならず、後の引数の Tab の候補も出る）")
    void theClientReadsEveryIdAndWhatFollows() {
        for (String id : IdArgument.id().getExamples()) {
            for (String line : List.of("ef session info " + id, "ef state set " + id + " score 12", "ef hologram bind " + id + " ~ ~1 ~ " + id + " 2.4 1.5")) {
                var parsed = client.parse(line, null);
                assertTrue(parsed.getExceptions().isEmpty() && !parsed.getReader().canRead(), line + " → " + parsed.getExceptions() + "、残り「" + parsed.getReader().getRemaining() + "」");
            }
        }
    }

    @Test
    @DisplayName("サーバーは、使えない字の ID を今までどおり断る")
    void theServerStillRefuses() throws CommandSyntaxException {
        assertEquals("mymod:stats", IdArgument.id().parse(new StringReader("mymod:stats 1")));
        for (String bad : List.of("a;b", "@p", "日本", "")) assertThrows(CommandSyntaxException.class, () -> IdArgument.id().parse(new StringReader(bad)), bad);
    }
}
