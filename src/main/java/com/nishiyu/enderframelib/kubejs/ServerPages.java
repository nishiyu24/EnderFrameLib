package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.network.StateNbtConverter;
import com.nishiyu.enderframelib.server.BlockScreens;
import com.nishiyu.enderframelib.server.Holograms;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import dev.latvian.mods.kubejs.level.LevelBlock;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** サーバーのスクリプトの {@code EnderFrame}。使い方は docs/kubejs.html。 */
public final class ServerPages {
    private static final String DEFAULT_HUD = "main", NOTICE = "notice";
    private static final Set<String> HOLOGRAM_KEYS = Set.of("width", "height", "yaw", "pitch", "roll", "follow", "interactive");
    private static final float MAX_HOLOGRAM = 32;
    private static final String HOW_TO_REGISTER = "Register one in kubejs/startup_scripts with StartupEvents.registry('block', event => event.create('mypack:screen', 'enderframelib:screen')), "
            + "start the game again, and write placeScreen('mypack:screen', block, facing, width, height, page)";

    ServerPages() {}

    // ------------------------------------------------------------------ 画面と HUD

    @Info("Whether this player has EnderFrameLib. Pages are not shown to others, and nothing happens then.")
    public boolean has(ServerPlayer player) { return EnderFrameAPI.get().isInstalledFor(player); }

    @Info("Opens a page as a screen: EnderFrame.open(player, 'mypack:shop').set('coins', 12). The page is 'mypack:shop', '<p>some HTML</p>' or {page: 'mypack:shop', width: 300, height: 200, id: 'shop'}. With an id, everyone who opens it sees the same values; without, each player has a page of their own. With zoom: true the player can zoom it with Ctrl and the wheel.")
    public ServerScriptPage open(KubeJSContext cx, ServerPlayer player, Object page) {
        return ScriptCall.checked(cx, () -> page(EnderFrameAPI.get().open(player, PageRef.of(cx, page).ui())));
    }

    @Info("Opens a page with item slots: EnderFrame.open(player, 'mypack:box', menu => menu.slots(items)).")
    public ServerScriptPage open(KubeJSContext cx, ServerPlayer player, Object page, Consumer<ScriptMenu> menu) {
        ScriptMenu slots = new ScriptMenu();
        menu.accept(slots);
        return ScriptCall.checked(cx, () -> page(EnderFrameAPI.get().open(player, PageRef.of(cx, page).ui(), slots.menu)));
    }

    @Info("Shows a page as the HUD of a player. It replaces the one that was shown.")
    public ServerScriptPage hud(KubeJSContext cx, ServerPlayer player, Object page) { return hud(cx, player, page, DEFAULT_HUD); }

    @Info("Shows a page as a HUD with a name, so that a player can have several: EnderFrame.hud(player, 'mypack:mana', 'mana').")
    public ServerScriptPage hud(KubeJSContext cx, ServerPlayer player, Object page, String name) { return hud(cx, player, page, name, Map.of()); }

    @Info("Shows a page as a HUD in front of the open screen: EnderFrame.hud(player, 'mypack:quest', 'quest', {front: true}). With seconds it goes away by itself: {front: true, seconds: 10}. It never takes the mouse.")
    public ServerScriptPage hud(KubeJSContext cx, ServerPlayer player, Object page, String name, Map<String, Object> options) {
        PageRef ref = PageRef.of(cx, page);
        return ScriptCall.checked(cx, () -> page(UiOpener.showHud(player, ref.ui(), hudName(name), ScriptOptions.hud(options))));
    }

    @Info("Shows a page for some seconds, also in front of the open screen: EnderFrame.notice(player, '<p>Saved</p>', 4). It replaces the last notice. Use hud with a name and seconds to show several at a time.")
    public ServerScriptPage notice(KubeJSContext cx, ServerPlayer player, Object page, double seconds) {
        return hud(cx, player, page, NOTICE, Map.of("front", true, "seconds", ScriptCall.checked(cx, () -> HudOptions.notice(seconds)).seconds()));
    }

    @Info("Takes the HUD of a player away.")
    public void clearHud(KubeJSContext cx, ServerPlayer player) { clearHud(cx, player, DEFAULT_HUD); }

    @Info("Takes the HUD with this name away.")
    public void clearHud(KubeJSContext cx, ServerPlayer player, String name) {
        EnderFrameAPI.get().clearHud(player, UiIds.personal(ScriptCall.checked(cx, () -> hudName(name)), player));
    }

    private static String hudName(String name) { return "kubejs_hud_" + PageRef.id(name); }

    // ------------------------------------------------------------------ 何人かで見るページ

    @Info("A page that several players see with the same values: EnderFrame.page('mypack:board', 'board').set('round', 1). It stays until page.close().")
    public ServerScriptPage page(KubeJSContext cx, Object page, String id) {
        PageRef ref = PageRef.of(cx, page);
        return ScriptCall.checked(cx, () -> {
            if (ref.name() != null) ref.placed();
            return page(EnderFrameAPI.get().stateOf(ref.ui(PageRef.id(id))).setPinned(true));
        });
    }

    @Info("The page with this id, or null. Pages with an id, screens and holograms in the world can be found.")
    public @Nullable ServerScriptPage find(String id) {
        UIStateImpl state = UIStateManager.find(id);
        return state != null ? new ServerScriptPage(state) : null;
    }

    private static ServerScriptPage page(@Nullable Object state) { return new ServerScriptPage((UIStateImpl) state); }

    // ------------------------------------------------------------------ アイテムとデータ

    @Info("An item as text for the HTML: <img src=\"item:{{icon}}\">, with its count, name, enchantments and so on. Values of a page can also be items themselves.")
    public String item(ItemStack stack) { return String.valueOf(StateNbtConverter.snapshot(stack)); }

    @Info("A recipe for a page: const recipe = EnderFrame.recipe('minecraft:crafting_table'), then page.set('grid', recipe.grid).set('result', recipe.result). It has id, type, width, height, grid (rows with an item), inputs, shapeless, result, station, time (in ticks) and experience. Answers null when there is no such recipe.")
    public @Nullable Map<String, Object> recipe(ResourceLocation id) { return ScriptRecipe.of(Loader.server() != null ? Loader.server().overworld() : null, id); }

    @Info("Opens the recipes that make an item in the recipe viewer of the player, such as JEI: EnderFrame.showRecipes(player, 'minecraft:furnace'). Text of a page's value works too.")
    public void showRecipes(ServerPlayer player, String item) { EnderFrameAPI.get().showRecipes(player, item); }

    @Info("An inventory for the slots of a page. Its items are gone when the server stops; use the inventory of a block to keep them.")
    public Container inventory(KubeJSContext cx, int slots) {
        return ScriptCall.checked(cx, () -> {
            if (slots < 1 || slots > 256) throw new IllegalArgumentException("an inventory has 1 to 256 slots, not " + slots);
            return new SimpleContainer(slots);
        });
    }

    @Info("Sends data to all pages that follow this channel with data-channel.")
    public void publish(KubeJSContext cx, String channel, Map<String, Object> data) {
        EnderFrameAPI.get().publish(channel, ScriptCall.checked(cx, () -> asMap(StateNbtConverter.snapshot(ScriptValues.plain(channel, data)))));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(@Nullable Object plain) { return (Map<String, Object>) Objects.requireNonNull(plain); }

    // ------------------------------------------------------------------ ワールドの画面

    @Info("Builds a screen of blocks and shows a page on it: EnderFrame.placeScreen('mypack:screen', block, 'south', 3, 2, 'mypack:board'). 'mypack:screen' is a block that a startup script registers with the type 'enderframelib:screen'. The block is the lower left corner, seen from the front; facing is 'north', 'east', 'south' or 'west'. The size is in blocks, at most 16 by 16. The screen stays in the world.")
    public ServerScriptPage placeScreen(KubeJSContext cx, String screenBlock, LevelBlock block, Direction facing, int width, int height, Object page) {
        PageRef ref = PageRef.of(cx, page);
        return ScriptCall.checked(cx, () -> {
            EnderScreenBlock built = screenBlock(screenBlock);
            if (facing.getAxis().isVertical()) throw new IllegalArgumentException("a screen faces north, east, south or west, not " + facing.getSerializedName());
            int max = EnderScreenBlockEntity.MAX_SIZE;
            if (width < 1 || height < 1 || width > max || height > max) throw new IllegalArgumentException("a screen has 1 to " + max + " blocks on each side, not " + width + " by " + height);
            ResourceLocation name = ref.placed();
            EnderScreenBlockEntity master = BlockScreens.place(level(block), built, block.getPos(), facing, width, height);
            if (master == null) throw new IllegalStateException("no screen could be built at " + block.getPos().toShortString());
            return shown(master, ref, name);
        });
    }

    @Info("Write the block to build the screen of first: EnderFrame.placeScreen('mypack:screen', block, 'south', 3, 2, 'mypack:board').")
    public ServerScriptPage placeScreen(KubeJSContext cx, LevelBlock block, Direction facing, int width, int height, Object page) {
        return ScriptCall.checked(cx, () -> { throw new IllegalArgumentException("placeScreen needs a block to build the screen of. " + HOW_TO_REGISTER); });
    }

    private static EnderScreenBlock screenBlock(String name) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) throw new IllegalArgumentException("there is no block '" + name + "'. " + HOW_TO_REGISTER);
        if (BuiltInRegistries.BLOCK.get(id) instanceof EnderScreenBlock screen) return screen;
        throw new IllegalArgumentException("'" + name + "' is no screen block. " + HOW_TO_REGISTER);
    }

    @Info("Shows another page on the screen this block belongs to.")
    public ServerScriptPage showOnScreen(KubeJSContext cx, LevelBlock block, Object page) {
        PageRef ref = PageRef.of(cx, page);
        return ScriptCall.checked(cx, () -> {
            EnderScreenBlockEntity master = BlockScreens.masterAt(level(block), block.getPos());
            if (master == null) throw new IllegalArgumentException("there is no screen at " + block.getPos().toShortString());
            return shown(master, ref, ref.placed());
        });
    }

    private static ServerScriptPage shown(EnderScreenBlockEntity master, PageRef ref, ResourceLocation name) {
        if (!BlockScreens.show(master, name, ref.width(), ref.height(), ref.id() != null ? ref.id() : "")) {
            throw new IllegalStateException("the id '" + master.getSessionId() + "' already belongs to a page of a mod. Use another id");
        }
        return page(UIStateManager.find(master.getSessionId()));
    }

    @Info("The page on the screen this block belongs to, or null.")
    public @Nullable ServerScriptPage screenAt(LevelBlock block) {
        EnderScreenBlockEntity master = BlockScreens.masterAt(level(block), block.getPos());
        if (master == null) return null;
        BlockScreens.ensurePage(master);
        return find(master.getSessionId());
    }

    @Info("Takes the screen this block belongs to away, with its blocks. Answers false when there is none.")
    public boolean removeScreen(LevelBlock block) { return BlockScreens.clear(level(block), block.getPos(), true) != null; }

    @Info("Shows a page in the air: EnderFrame.hologram(level, 'sign', [0, 70, 0], 'mypack:sign'). It stays in the world. The same id replaces it.")
    public ServerScriptPage hologram(KubeJSContext cx, ServerLevel level, String id, Vec3 pos, Object page) { return hologram(cx, level, id, pos, page, Map.of()); }

    @Info("Shows a page in the air with options: {width: 3, height: 2, yaw: 90, pitch: -60, roll: 0, interactive: false}. The size is in blocks. Without yaw it always turns to the player. pitch tilts it: 90 faces down, -90 faces up. With {follow: entity} it moves with an entity, the position is counted from the feet of the entity, [0, 2.6, 0], and it is gone for good when the entity dies.")
    public ServerScriptPage hologram(KubeJSContext cx, ServerLevel level, String id, Vec3 pos, Object page, Map<String, Object> options) {
        PageRef ref = PageRef.of(cx, page);
        return ScriptCall.checked(cx, () -> {
            ScriptOptions given = new ScriptOptions("a hologram", HOLOGRAM_KEYS, options);
            float width = given.number("width", 3), height = given.number("height", 2);
            if (width < 0.1f || height < 0.1f || width > MAX_HOLOGRAM || height > MAX_HOLOGRAM) throw new IllegalArgumentException("a hologram is 0.1 to 32 blocks wide and high, not " + width + " by " + height);
            Hologram placed = Hologram.at(Holograms.ownSession(id), pos, width, height).withYaw(given.number("yaw", 0)).withTilt(given.number("pitch", 0), given.number("roll", 0));
            if (!given.has("yaw")) placed = placed.asBillboard();
            if (given.flag("interactive", true)) placed = placed.asInteractive();
            if (given.has("follow")) {
                if (!(given.get("follow") instanceof Entity entity)) throw new IllegalArgumentException("follow is an entity, such as player, not " + given.get("follow"));
                placed = placed.following(entity);
            }
            int pxWidth = ref.width() > 0 ? ref.width() : 512, pxHeight = ref.height() > 0 ? ref.height() : Math.max(32, Math.round(pxWidth * height / width));
            UIStateImpl state = Holograms.loadOwnPage(level.getServer(), PageRef.id(id), ref.placed(), pxWidth, pxHeight);
            Holograms.spawn(level, id, placed);
            return page(state);
        });
    }

    @Info("Takes the hologram with this id away. Answers false when there is none.")
    public boolean removeHologram(ServerLevel level, String id) { return Holograms.remove(level.getServer(), id); }

    private static ServerLevel level(LevelBlock block) {
        if (block.getLevel() instanceof ServerLevel level) return level;
        throw new IllegalArgumentException("this block is not on the server");
    }
}
