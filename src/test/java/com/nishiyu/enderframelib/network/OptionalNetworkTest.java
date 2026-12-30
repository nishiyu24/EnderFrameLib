package com.nishiyu.enderframelib.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.loader.Channels;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.network.protocol.PacketFlow;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** 通信は、相手に EnderFrameLib が無くてもよい形で登録する（EF10-1）。 */
@ExtendWith(MinecraftTestBootstrap.class)
class OptionalNetworkTest {
    private static boolean registered;

    /** NeoForge の登録簿はプロセスに 1 つで、同じものは 2 度登録できない。 */
    static synchronized void register() {
        if (registered) return;
        registered = true;
        EnderFrameNetwork.register(new Channels(new RegisterPayloadHandlersEvent(), EnderFrameLib.MODID, "1.2.3"),
                new EnderFrameNetwork.ServerHandlers((p, c) -> {}, (p, c) -> {}, (p, c) -> {}, (p, c) -> {}, (p, c) -> {}, (p, c) -> {}));
    }

    private static Set<String> optional(PacketFlow flow) {
        return NetworkRegistry.getCommonPlayChannels(flow).stream().filter(id -> id.getNamespace().equals(EnderFrameLib.MODID))
                .map(id -> id.getPath()).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("全てのパケットが、相手に無くてもよい登録になっている（1 つでも要ると、素の Minecraft のサーバーに入れない）")
    void everyPacketIsOptional() throws IOException {
        register();
        int toClient, toServer;
        try (Stream<Path> files = Files.list(Path.of("src/main/java/com/nishiyu/enderframelib/network"))) {
            Set<String> names = files.map(f -> f.getFileName().toString()).collect(Collectors.toSet());
            toClient = (int) names.stream().filter(n -> n.endsWith("S2CPacket.java")).count();
            toServer = (int) names.stream().filter(n -> n.endsWith("C2SPacket.java")).count();
        }
        assertTrue(toClient >= 8 && toServer >= 5, "パケットが見つからない: " + toClient + "・" + toServer);
        assertEquals(toClient, optional(PacketFlow.CLIENTBOUND).size(), "クライアントへ: " + optional(PacketFlow.CLIENTBOUND));
        assertEquals(toServer, optional(PacketFlow.SERVERBOUND).size(), "サーバーへ: " + optional(PacketFlow.SERVERBOUND));
    }
}
