package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Tab の候補から選んだコマンドが、そのまま打てる（EF6-2）。文書に書いたコマンドは、DevTools の {@code DocumentedCommandsTest} が見る。 */
class CommandLinesTest {
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    /** 失敗の返事の鍵。 */
    private final List<String> said = new ArrayList<>();
    private final CommandSourceStack admin = new CommandSourceStack(new CommandSource() {
        @Override public void sendSystemMessage(Component message) { // Minecraft が赤い空の文に包む
            said.add(((TranslatableContents) message.getSiblings().getFirst().getContents()).getKey());
        }
        @Override public boolean acceptsSuccess() { return false; }
        @Override public boolean acceptsFailure() { return true; }
        @Override public boolean shouldInformAdmins() { return false; }
    }, Vec3.ZERO, Vec2.ZERO, null, 2, "admin", Component.literal("admin"), null, null);

    @BeforeEach
    void register() {
        EnderFrameServerState.clearAll();
        EnderFrameDataPackManager.load(Map.of(ResourceLocation.parse("mymod:menu"), com.nishiyu.enderframelib.resource.SourcedText.own("<p>menu</p>")));
        EnderFrameCommands.register(dispatcher);
    }

    @AfterEach
    void clear() { EnderFrameServerState.clearAll(); }

    private String problem(String line) { return CommandLines.problem(dispatcher, admin, line); }

    private void allRun(List<String> lines) { CommandLines.allRun(dispatcher, admin, lines); }

    @Test
    @DisplayName("使えない字と長すぎる ID は、その ID の所で、理由を言って断る")
    void wrongIdsAreRefusedWhereTheyStand() {
        for (String id : List.of("a+b", "看板", "\"mymod:board\"", "x".repeat(129))) {
            CommandSyntaxException e = assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("ef session info " + id, admin), id);
            assertEquals("ef session info ".length(), e.getCursor(), id);
            assertEquals("commands.enderframelib.ui.invalid_id", ((TranslatableContents) ((Component) e.getRawMessage()).getContents()).getKey());
        }
        assertEquals(null, problem("ef session info " + "x".repeat(128)));
    }

    @Test
    @DisplayName("できない命令は、理由を言って 0 を返し、ページを作らず、ほかの状態を替えない")
    void impossibleCommandsChangeNothing() throws CommandSyntaxException {
        UIStateManager.getOrCreateState("mymod:panel", "holo_mymod:sign");
        String page = "mymod:menu";
        for (String[] c : new String[][] {{"ef session load mymod:board mymod:nothing", "ui.none"}, {"ef session load holo_mymod:sign " + page, "ui.conflict"},
                {"ef session clear mymod:nobody", "session.none"}, {"ef hologram spawn mymod:sign 0 0 0 " + page, "ui.conflict"},
                {"ef hologram spawn mymod:sign2 0 0 0 " + page + " 2 1 sideways", "hologram.orientation"},
                {"ef hologram remove mymod:sign", "hologram.none"}, {"ef publish mymod,stats {a:1}", "publish.invalid_channel"}}) {
            said.clear();
            assertEquals(0, dispatcher.execute(c[0], admin), c[0]);
            assertEquals(List.of("commands.enderframelib." + c[1]), said, c[0]);
        }
        assertEquals(Set.of(), UIStateManager.pageIds());
        assertEquals("mymod:panel", UIStateManager.findState("holo_mymod:sign").templateId());
        assertEquals(Set.of(), ServerPubSubManager.channelNames());
    }

    @Test
    @DisplayName("Tab の候補を選ぶと、そのまま打てる")
    void suggestionsRun() {
        UIStateManager.getOrCreatePage("mymod:board/1");
        UIStateManager.getOrCreateState("mymod:panel", "block:minecraft:overworld/1,64,-3");
        HologramRegistry.register(new ServerHologram("mymod:sign", Hologram.at("mymod:board/1", Vec3.ZERO, 1, 1).in(Level.OVERWORLD)));
        ServerPubSubManager.publish("mymod:stats", Map.of("kills", 1));
        List<String> lines = new ArrayList<>();
        for (String[] ask : new String[][] {{"ef session info ", ""}, {"ef session clear ", ""}, {"ef session load ", " mymod:menu"}, {"ef state info ", ""},
                {"ef state clear ", ""}, {"ef state set ", " hp 1"}, {"ef hologram remove ", ""}, {"ef hologram bind mymod:sign ~ ~ ~ ", ""},
                {"ef item session ", " @a"}, {"ef publish ", " {a:1}"}}) {
            List<Suggestion> offered = dispatcher.getCompletionSuggestions(dispatcher.parse(ask[0], admin)).join().getList();
            if (offered.isEmpty()) lines.add(ask[0] + "（候補が無い）");
            for (Suggestion s : offered) lines.add(s.apply(ask[0]) + ask[1]);
        }
        allRun(lines);
    }
}
