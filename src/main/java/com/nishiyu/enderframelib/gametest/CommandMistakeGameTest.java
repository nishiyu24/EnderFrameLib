package com.nishiyu.enderframelib.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.RootCommandNode;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** 打ち間違えたコマンドは、できなかったと言い、世界にも状態にも触らない（EF6-2）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class CommandMistakeGameTest {
    private static final String PAGE = "enderframelib:showcase", OTHER = "enderframelib:hud_test", MISSING = "mymod:nothing";

    @GameTest(template = "empty_floor", batch = "command_mistakes", timeoutTicks = 100)
    public static void mistakesChangeNothing(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 1));
        String pos = at.getX() + " " + at.getY() + " " + at.getZ(), conflict = "already used by another kind of UI";

        BlockState before = helper.getLevel().getBlockState(at);
        fails(helper, bad, "ef screen place " + pos + " north 2 1 " + MISSING, "Datapack UI not found");
        if (helper.getLevel().getBlockState(at) != before) bad.add("screen place: 無い UI でもブロックを置いた: " + helper.getLevel().getBlockState(at));
        helper.destroyBlock(new BlockPos(2, 1, 1));
        helper.destroyBlock(new BlockPos(1, 1, 1));

        run(helper, "ef screen place " + pos + " north 1 1 " + PAGE + " 96 64 mistake_board");
        fails(helper, bad, "ef screen load " + pos + " " + MISSING, "Datapack UI not found");
        EnderScreenBlockEntity screen = (EnderScreenBlockEntity) helper.getLevel().getBlockEntity(at);
        if (!PAGE.equals(screen.getDatapackUiId())) bad.add("screen load: 無い UI で、画面の UI が " + screen.getDatapackUiId() + " に替わった");
        run(helper, "ef screen template " + pos + " mymod:panel");
        fails(helper, bad, "ef screen load " + pos + " " + MISSING, "Datapack UI not found");
        if (!"mymod:panel".equals(screen.getTemplateId())) bad.add("screen load: 無い UI で、画面のテンプレートが " + screen.getTemplateId() + " に替わった");

        run(helper, "ef screen place " + pos + " north 1 1 " + PAGE + " 96 64 mistake_board");
        if (screen.getTemplateId() != null) bad.add("screen place: テンプレートの画面に置き直しても、テンプレートのまま: " + screen.getTemplateId());

        // 頁を閉じた間に、同じ ID をほかのテンプレートが使った。画面を描き直しても、その状態を消さない
        run(helper, "ef session clear mistake_board");
        UIStateManager.getOrCreateState("mymod:panel", "mistake_board");
        run(helper, "ef screen draw " + pos);
        if (UIStateManager.findState("mistake_board") == null || UIStateManager.pageIds().contains("mistake_board")) bad.add("screen draw: ほかのテンプレートの状態を消して頁にした");
        // 画面に付いている ID がそのテンプレートのものなら、画面を替える前に断る
        fails(helper, bad, "ef screen load " + pos + " " + OTHER, conflict);
        fails(helper, bad, "ef screen place " + pos + " north 2 1 " + OTHER, conflict);
        if (!PAGE.equals(screen.getDatapackUiId())) bad.add("ID が使われていても、画面の UI が " + screen.getDatapackUiId() + " に替わった");
        if (!helper.getLevel().getBlockState(at.west()).isAir()) bad.add("screen place: 画面の ID が使われていても、ブロックを足した");
        run(helper, "ef state clear mistake_board");

        // 同じ ID が、もうテンプレートの状態のもの
        UIStateManager.getOrCreateState("mymod:panel", "holo_mistake");
        fails(helper, bad, "ef session load holo_mistake " + PAGE, conflict);
        fails(helper, bad, "ef hologram spawn mistake " + pos + " " + PAGE, conflict);
        fails(helper, bad, "ef screen load " + pos + " " + PAGE + " 96 64 holo_mistake", conflict);
        fails(helper, bad, "ef hologram remove mistake", "Hologram not found");
        if (UIStateManager.findState("holo_mistake") == null || !"mymod:panel".equals(UIStateManager.findState("holo_mistake").templateId())) {
            bad.add("ほかのテンプレートの状態を消した");
        }
        run(helper, "ef screen clear " + pos + " true");
        fails(helper, bad, "ef screen place " + pos + " north 1 1 " + PAGE + " 96 64 holo_mistake", conflict);
        if (!helper.getLevel().getBlockState(at).isAir()) bad.add("screen place: ID が使われていてもブロックを置いた");
        run(helper, "ef screen clear " + pos + " true");

        fails(helper, bad, "ef hologram spawn sideways " + pos + " " + PAGE + " 2 1 sideways", "Invalid orientation");
        if (UIStateManager.find("holo_sideways") != null) bad.add("hologram spawn: 向きを間違えると、映す所の無い頁が残る");
        fails(helper, bad, "ef session clear nobody_has_this", "Session not found");
        fails(helper, bad, "ef publish a+b {x:1}", "Invalid");
        fails(helper, bad, "ef publish a,b {x:1}", "Invalid channel name");

        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        String name = player.getGameProfile().getName();
        fails(helper, bad, "ef hud clear " + name + " nobody_has_this", "Session not found");
        fails(helper, bad, "ef item give " + name + " " + PAGE + " 96 64 holo_mistake", conflict);
        if (player.getInventory().contains(stack -> !stack.isEmpty())) bad.add("item give: できないのに渡した");
        fails(helper, bad, "ef item bind " + PAGE + " " + name + " 96 64 mistake_item", "not holding");
        if (UIStateManager.find("mistake_item") != null) bad.add("item bind: 何も持っていないのに、頁を作った");
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));

        run(helper, "ef state clear holo_mistake");
        run(helper, "ef hologram clear");
        run(helper, "ef session clear_all");
        if (!UIStateManager.pageIds().isEmpty() || !UIStateManager.stateIds().isEmpty()) bad.add("残った: " + UIStateManager.pageIds() + UIStateManager.stateIds());
        helper.assertTrue(bad.isEmpty(), bad.size() + " 件: " + String.join(" ／ ", bad));
        helper.succeed();
    }

    @GameTest(template = "empty_floor", batch = "command_ids", timeoutTicks = 100)
    public static void namesMayCarryTheModId(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 1));
        String pos = at.getX() + " " + at.getY() + " " + at.getZ();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        String name = player.getGameProfile().getName();
        for (String command : List.of("ef open " + name + " " + PAGE + " 96 64 mymod:menu", "ef hud set " + name + " " + PAGE + " mymod:hud",
                "ef hud clear " + name + " mymod:hud", "ef screen place " + pos + " north 1 1 " + PAGE + " 96 64 mymod:board/1", "ef state set mymod:board/1 hp 1",
                "ef hologram spawn mymod:sign " + pos + " " + PAGE, "ef state set holo_mymod:sign hp 2", "ef hologram remove mymod:sign",
                "ef screen template " + pos + " mymod:panel", "ef state open " + pos + " " + name, "ef state set " + Ui.Template.blockInstanceId(helper.getLevel().dimension(), at) + " hp 3",
                "ef screen clear " + pos + " true", "ef session clear mymod:board/1")) {
            String said = run(helper, command);
            if (!said.startsWith("成功")) bad.add(command + " → " + said);
        }
        // 打っている最中の誤りは、クライアントが、サーバーから届いたコマンドの木で見る
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        @SuppressWarnings("unchecked")
        RootCommandNode<SharedSuggestionProvider> root = (RootCommandNode<SharedSuggestionProvider>) (RootCommandNode<?>) helper.getLevel().getServer().getCommands().getDispatcher().getRoot();
        ClientboundCommandsPacket.STREAM_CODEC.encode(wire, new ClientboundCommandsPacket(root));
        CommandDispatcher<SharedSuggestionProvider> client = new CommandDispatcher<>(ClientboundCommandsPacket.STREAM_CODEC.decode(wire)
                .getRoot(CommandBuildContext.simple(helper.getLevel().registryAccess(), helper.getLevel().enabledFeatures())));
        if (client.parse("ef publish mymod:stats {kills:12}", null).getReader().canRead()) bad.add("クライアントが mymod:stats を誤りと見る");
        if (!client.parse("ef publish a+b {kills:12}", null).getReader().canRead()) bad.add("クライアントが a+b を誤りと見ない");

        run(helper, "ef session clear_all");
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        helper.assertTrue(bad.isEmpty(), bad.size() + " 件: " + String.join(" ／ ", bad));
        helper.succeed();
    }

    private static void fails(GameTestHelper helper, List<String> bad, String command, String reason) {
        String said = run(helper, command);
        if (!said.startsWith("失敗") || !said.contains(reason)) bad.add(command + " → " + said);
    }

    /** 打った結果と返事。 */
    private static String run(GameTestHelper helper, String command) {
        StringBuilder said = new StringBuilder();
        boolean[] done = new boolean[1];
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.append(message.getString()); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        }).withCallback((success, result) -> done[0] = success && result > 0), command);
        return (done[0] ? "成功: " : "失敗: ") + said;
    }
}
