package com.nishiyu.enderframelib.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.ItemText;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.config.TestServerSettings;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * 全てのパケットを実際のバイト列に通す（EF1-3）。シングルプレイは直列化を通らないので、大きいページがマルチプレイでだけ切断になることに
 * 気づけなかった。
 */
@ExtendWith(MinecraftTestBootstrap.class)
class PacketWireTest {

    static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, packet);
            T decoded = codec.decode(buf);
            assertEquals(0, buf.readableBytes(), "読み残しが無いこと");
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static OpenUiS2CPacket open(PageContent page, StateNbtConverter.KeyTable keys, CompoundTag values) {
        return new OpenUiS2CPacket(page, "wire:1", 9001, keys, values, UiPlacement.HUD, 320, 200, true, 7);
    }

    private static void survives(PageContent page) {
        OpenUiS2CPacket packet = open(page, StateNbtConverter.KeyTable.EMPTY, new CompoundTag());
        assertEquals(packet, roundTrip(OpenUiS2CPacket.STREAM_CODEC, packet));
        StateNbtConverter.clearReceivedKeyTables();
    }

    @Test
    @DisplayName("70 KB の CSS・5,000 要素・深い入れ子を持つページが往復する")
    void largePagesSurvive() {
        String css = ".あ{color:red}".repeat(5000); // UTF-8 で 70 KB を超える
        survives(PageContent.html("<p>x</p>", css, "mymod:enderframe_ui/x.html"));
        survives(PageContent.html("<style>" + css + "</style><p>x</p>", "", null));
        StringBuilder html = new StringBuilder("<ul>");
        for (int i = 0; i < 5000; i++) html.append("<li id=r").append(i).append(" class='row odd'>row ").append(i).append("</li>");
        survives(PageContent.html(html + "</ul>", "", null));
        survives(PageContent.html("<div>".repeat(5000) + "deep", "", null));
        survives(PageContent.template("mymod:crusher"));
    }

    @Test
    @DisplayName("ページの本文は、書いたバイト数で上限を確かめられる")
    void theMeasuredPageIsTheWrittenPage() {
        PageContent page = PageContent.html("<p>日本語</p>", ".あ::before{content:'😀'}", null);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        page.write(buf);
        assertTrue(buf.readableBytes() >= page.bytes() && buf.readableBytes() <= page.bytes() + 16, buf.readableBytes() + " / " + page.bytes());
        buf.release();
    }

    @Test
    @DisplayName("Headless State の長い文字列・大きい表が往復する")
    void aLargeStateValueSurvives() {
        CompoundTag values = new CompoundTag();
        StateNbtConverter.putValue(values, "text", "あ".repeat(40_000));
        StateNbtConverter.putValue(values, "rows", java.util.stream.IntStream.range(0, 5000)
                .mapToObj(i -> Map.of("id", i, "name", "row " + i, "count", i * 2)).toList());
        StateNbtConverter.KeyTable keys = StateNbtConverter.KeyTable.of(List.of("text", "rows"));
        OpenUiS2CPacket open = roundTrip(OpenUiS2CPacket.STREAM_CODEC, open(PageContent.template("mymod:t"), keys, values));
        assertEquals(values, open.initialState());
        StateDeltaS2CPacket delta = roundTrip(StateDeltaS2CPacket.STREAM_CODEC,
                new StateDeltaS2CPacket(9001, "wire:1", keys, keys.size(), values, java.util.List.of(), false));
        assertEquals(values, delta.deltas());
        StateNbtConverter.clearReceivedKeyTables();
    }

    @Test
    @DisplayName("先に測った大きさは、実際に書いたバイト数と同じ")
    void theMeasuredSizeIsTheWrittenSize() {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", "<style>.あ::before{content:'😀'}</style>".repeat(20));
        tag.putIntArray("ints", new int[] {1, 2, 3});
        tag.putLongArray("longs", new long[] {1, 2});
        tag.putByteArray("bytes", new byte[] {1});
        tag.putDouble("d", 1.5);
        tag.putShort("s", (short) 1);
        tag.putLong("l", 1);
        tag.putFloat("f", 1);
        StateNbtConverter.putValue(tag, "mixed", List.of(1, "x", List.of()));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        WireTags.write(buf, tag);
        assertEquals(buf.readableBytes(), WireTags.measure(tag).bytes());
        assertEquals(tag, WireTags.read(buf, WireLimit.TO_CLIENT));
        buf.release();
    }

    @Test
    @DisplayName("上限を超える・壊れたバイト列は、場所を取る前に断る")
    void hostileBytesAreRejected() {
        CompoundTag big = new CompoundTag();
        big.putString("Value", "x".repeat(200_000));
        CompoundTag deep = new CompoundTag();
        for (int i = 0; i < 40; i++) {
            CompoundTag outer = new CompoundTag();
            outer.put("a", deep);
            deep = outer;
        }
        for (CompoundTag tag : List.of(big, deep)) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            WireTags.write(buf, tag);
            assertThrows(DecoderException.class, () -> WireTags.read(buf, WireLimit.TO_SERVER));
            buf.release();
        }
        // 型の後に、中身の無い大きな件数・長さ（文字列・表・一覧・int の配列）
        for (int type : new int[] {8, 10, 9, 11}) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeByte(type);
            if (type == 9) buf.writeByte(1);
            if (type == 11) buf.writeInt(Integer.MAX_VALUE);
            else buf.writeVarInt(Integer.MAX_VALUE);
            assertThrows(DecoderException.class, () -> WireTags.read(buf, WireLimit.TO_CLIENT), "type " + type);
            buf.release();
        }
    }

    @Test
    @DisplayName("ページを頼むパケットは、書ける長さかを先に答える（書けないものを書くと切断される。EF1-17）")
    void aRequestKnowsWhetherItCanBeWritten() {
        RequestUiC2SPacket longest = new RequestUiC2SPacket("あ".repeat(256)), tooLong = new RequestUiC2SPacket("x".repeat(257));
        assertTrue(longest.fits());
        assertEquals(longest, roundTrip(RequestUiC2SPacket.STREAM_CODEC, longest));
        assertThrows(EncoderException.class, () -> roundTrip(RequestUiC2SPacket.STREAM_CODEC, tooLong));
        assertFalse(tooLong.fits());
    }

    @Test
    @DisplayName("ほかのパケットも往復する")
    void everyOtherPacketSurvives() {
        UiActionC2SPacket action = new UiActionC2SPacket("block:1,2,3", "go", "button", "onclick", "日本語");
        assertEquals(action, roundTrip(UiActionC2SPacket.STREAM_CODEC, action));
        assertEquals(new RequestUiC2SPacket("s"), roundTrip(RequestUiC2SPacket.STREAM_CODEC, new RequestUiC2SPacket("s")));
        assertEquals(new StopViewingC2SPacket("s", 9), roundTrip(StopViewingC2SPacket.STREAM_CODEC, new StopViewingC2SPacket("s", 9)));
        HudOptionsS2CPacket notice = new HudOptionsS2CPacket("mymod:saved", HudOptions.notice(2.5));
        assertEquals(notice, roundTrip(HudOptionsS2CPacket.STREAM_CODEC, notice));
        assertEquals(new ClearHudS2CPacket(""), roundTrip(ClearHudS2CPacket.STREAM_CODEC, new ClearHudS2CPacket("")));
        assertEquals(new RemoveHologramS2CPacket("h"), roundTrip(RemoveHologramS2CPacket.STREAM_CODEC, new RemoveHologramS2CPacket("h")));
        ShowRecipesS2CPacket recipes = new ShowRecipesS2CPacket("#minecraft:planks|" + "x".repeat(ItemText.MAX_LENGTH - 20));
        assertEquals(recipes, roundTrip(ShowRecipesS2CPacket.STREAM_CODEC, recipes));
        Hologram sign = new Hologram("s", Level.NETHER, new Vec3(1.5, -2, 3), 2f, 1f, 90f, -60f, 15f, false, null, Double.POSITIVE_INFINITY, false);
        Hologram tag = new Hologram("s", null, new Vec3(0, 2.5, 0), 2f, 1f, 0f, 0f, 0f, true, new java.util.UUID(3, 4), 24, true);
        for (Hologram page : List.of(sign, tag)) assertEquals(new HologramS2CPacket("h", page), roundTrip(HologramS2CPacket.STREAM_CODEC, new HologramS2CPacket("h", page)));
        assertEquals(new SubscribeC2SPacket("mymod:stats", true), roundTrip(SubscribeC2SPacket.STREAM_CODEC, new SubscribeC2SPacket("mymod:stats", true)));
        WatchEntitiesC2SPacket watch = new WatchEntitiesC2SPacket(List.of("Health"), List.of(
                new EntitiesAround(TrackedKind.PLAYER, 8, List.of("Health", "XpLevel")), new EntitiesAround(TrackedKind.ANIMAL, 32.5, List.of("Age"))));
        assertEquals(watch, roundTrip(WatchEntitiesC2SPacket.STREAM_CODEC, watch));
        // 変わっていない（Optional が空）・見るものが無くなった（空の表）・もういない（空の表）を区別する
        for (Optional<Map<String, String>> target : List.<Optional<Map<String, String>>>of(Optional.empty(), Optional.of(Map.of()), Optional.of(Map.of("Health", "20.0f")))) {
            EntityValuesS2CPacket values = new EntityValuesS2CPacket(true, target, Map.of(7, Map.of("Age", "-24000"), 9, Map.of()));
            assertEquals(values, roundTrip(EntityValuesS2CPacket.STREAM_CODEC, values));
        }
        assertEquals(new RequestImageC2SPacket("s", "pages:a.png", 16384), roundTrip(RequestImageC2SPacket.STREAM_CODEC, new RequestImageC2SPacket("s", "pages:a.png", 16384)));
        byte[] file = new byte[ImageS2CPacket.PART_BYTES + 5];
        java.util.Arrays.fill(file, (byte) 7);
        for (ImageS2CPacket image : List.of(ImageS2CPacket.part("pages:a.png", file, -3L, 0), ImageS2CPacket.part("pages:a.png", file, 9L, ImageS2CPacket.PART_BYTES),
                ImageS2CPacket.none("pages:a.png", 32768), ImageS2CPacket.changed("pages:a.png"))) {
            ImageS2CPacket back = roundTrip(ImageS2CPacket.STREAM_CODEC, image);
            org.junit.jupiter.api.Assertions.assertArrayEquals(image.part(), back.part());
            assertEquals(new ImageS2CPacket(image.name(), image.total(), image.version(), image.from(), back.part()), back);
        }
        Map<String, Object> data = Map.of("a", 1, "b", 2.5, "c", List.of("x", true), "d", Map.of("e", 5L));
        PubSubUpdateS2CPacket pub = roundTrip(PubSubUpdateS2CPacket.STREAM_CODEC, new PubSubUpdateS2CPacket("mymod:stats", true, data));
        assertEquals(data, pub.diffData());
        assertTrue(pub.isFull());
        Map<String, Object> removed = new java.util.HashMap<>();
        removed.put("score", null); // 無くなった鍵。「届かなかった」と区別する
        PubSubUpdateS2CPacket gone = roundTrip(PubSubUpdateS2CPacket.STREAM_CODEC, new PubSubUpdateS2CPacket("mymod:stats", false, removed));
        assertTrue(gone.diffData().containsKey("score"));
    }

    @Test
    @DisplayName("運営がどんなに大きい数を書いても、エンティティの値は 1 つのパケットに入る（EF6-3）")
    void theSettingsCannotOverflowTheEntityValues() {
        try {
            TestServerSettings.write("[entities]\nmaxEntities = 1000000");
            int most = 2 * ServerSettings.now().maxEntities() * TrackedKind.values().length; // 新しく見えた分と、去った分
            Map<Integer, Map<String, String>> all = new java.util.HashMap<>();
            for (int i = 0; i < most; i++) all.put(i, Map.of("Health", "20.0f"));
            EntityValuesS2CPacket values = new EntityValuesS2CPacket(false, Optional.empty(), all);
            assertEquals(values, roundTrip(EntityValuesS2CPacket.STREAM_CODEC, values));
        } finally {
            TestServerSettings.defaults();
        }
    }

    /** 入れてよいアイテムの一覧は、アイテムの登録簿が要るので、ゲームの中で見る（{@code PageMenuGameTest#theClientKnowsTheSameAnswer}）。 */
    @Test
    @DisplayName("メニューは、クライアントが先に答えを出すのに要る枠の決まりだけを運び、サーバーの容れ物を渡さない（EF10-5）")
    void theMenuCarriesTheRulesButNotTheItems() {
        SimpleContainer items = new SimpleContainer(6);
        PageMenu menu = PageMenu.create().title(Component.literal("粉砕機")).slot(items, 0).slot(items, 1, s -> s.takeOnly()).slot(items, 2, s -> s.viewOnly())
                .slot(items, 3, s -> s.max(1).noShiftClick()).slot(items, 4, s -> s.acceptsIf(stack -> { throw new IllegalStateException("サーバーだけの決まり"); }))
                .slot(new Slot(items, 5, 0, 0) {
                    @Override public int getMaxStackSize() { return 3; }
                }).withoutInventory();
        OpenMenuS2CPacket sent = new OpenMenuS2CPacket(42, "menu_1", 176, 90, true, menu.forClient());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, ConnectionType.NEOFORGE);
        OpenMenuS2CPacket read;
        try {
            OpenMenuS2CPacket.STREAM_CODEC.encode(buf, sent);
            read = OpenMenuS2CPacket.STREAM_CODEC.decode(buf);
            assertEquals(0, buf.readableBytes(), "読み残しが無いこと");
        } finally {
            buf.release();
        }
        assertEquals("42 menu_1 176 90", read.containerId() + " " + read.sessionId() + " " + read.width() + " " + read.height());
        for (PageMenu client : List.of(sent.menu(), read.menu())) { // 1 人で遊ぶワールドでは、バイトにせずに前の方が届く
            List<Slot> slots = client.slots();
            assertEquals("粉砕機", client.title().getString());
            assertFalse(client.hasInventory());
            assertEquals(List.of(true, false, false, true, true, true), slots.stream().map(slot -> slot.mayPlace(ItemStack.EMPTY)).toList(), "入れられる");
            assertEquals(List.of(true, true, false, true, true, true), slots.stream().map(slot -> slot.mayPickup(null)).toList(), "取れる");
            assertEquals(List.of(true, true, true, false, true, true), slots.stream().map(PageMenu::fillsByShiftClick).toList(), "Shift＋クリック");
            assertEquals(List.of(99, 99, 99, 1, 99, 3), slots.stream().map(Slot::getMaxStackSize).toList(), "上限");
            slots.forEach(slot -> assertTrue(slot.container != items, "サーバーの容れ物が見えている"));
        }
    }

    /**
     * 中身の形の無い表（{@code CompoundTag}）を丸ごと運ぶパケットを増やさない（EF8-3）。運んでよいのは、鍵も値も利用者の MOD が決める
     * {@code UIState} の値だけ。以前は動作の名前と表の組で何でも送り、鍵の綴りを両側で合わせるだけだった。
     */
    @Test
    @DisplayName("パケットは型の付いた欄を持つ。表を運ぶのは状態の値だけで、全てのパケットをこの試験が往復させる")
    void packetsHaveTypedFields() throws IOException {
        List<String> carryingTags = new ArrayList<>(), untested = new ArrayList<>();
        String thisTest = Files.readString(Path.of("src/test/java/com/nishiyu/enderframelib/network/PacketWireTest.java"));
        try (Stream<Path> files = Files.list(Path.of("src/main/java/com/nishiyu/enderframelib/network"))) {
            for (Path file : files.filter(f -> f.toString().endsWith("Packet.java")).sorted().toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                Matcher fields = Pattern.compile("record \\w+\\((.*?)\\) implements", Pattern.DOTALL).matcher(Files.readString(file));
                assertTrue(fields.find(), name + " は record にする");
                if (fields.group(1).contains("CompoundTag")) carryingTags.add(name);
                if (!thisTest.contains(name + ".STREAM_CODEC")) untested.add(name);
            }
        }
        assertEquals(List.of("OpenUiS2CPacket", "StateDeltaS2CPacket"), carryingTags);
        assertEquals(List.of(), untested, "往復を確かめていないパケット");
    }
}
