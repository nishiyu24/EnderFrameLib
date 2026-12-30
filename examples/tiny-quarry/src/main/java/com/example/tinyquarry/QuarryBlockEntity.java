package com.example.tinyquarry;

import com.example.tinyquarry.Quarry.Upgrade;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** One quarry in the world: keeps the game, saves it, and connects it with the page. */
public class QuarryBlockEntity extends BlockEntity {
    /** {@code assets/tinyquarry/enderframe_ui/quarry.html} */
    public static final String PAGE = TinyQuarry.ID + ":quarry";

    private final Quarry quarry = new Quarry();

    public QuarryBlockEntity(BlockPos pos, BlockState state) { super(TinyQuarry.QUARRY_ENTITY.get(), pos, state); }

    public Quarry quarry() { return quarry; }

    static void tick(Level level, BlockPos pos, BlockState state, QuarryBlockEntity entity) {
        if (level.getGameTime() % 20 != 0) return;
        entity.quarry.work();
        entity.changed();
    }

    // ------------------------------------------------------------------ what players do, in the world or on the page

    /** Shows the page to a player. EnderFrameLib closes it when the block is broken or the player walks away. */
    public void open(ServerPlayer player) {
        showValues(page());
        EnderFrameAPI.get().open(player, Ui.template(PAGE).at(this));
    }

    /** The values and the buttons of the page. All players who open this block share them. */
    UIState page() {
        // onclick="server:dig" and onclick="server:buy:miner". What a client sends can be anything: byId and buy check it.
        return EnderFrameAPI.get().stateOf(this, PAGE)
                .onAction("dig", (player, data) -> dig())
                .onAction("buy", (player, data) -> buy(Upgrade.byId(data.getString("Value"))));
    }

    public void dig() {
        quarry.dig();
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, worldPosition, Block.getId(oreOf(getBlockState())));
        changed();
    }

    /** Starts the game of this block again. */
    public void reset() {
        quarry.restore(0, Map.of());
        changed();
    }

    private void buy(Upgrade upgrade) {
        if (upgrade == null || !quarry.buy(upgrade)) return;
        level.playSound(null, worldPosition, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.4f, 1.4f);
        changed();
    }

    // ------------------------------------------------------------------ what players see

    /** The ore that floats above the block. */
    public static BlockState oreOf(BlockState quarry) {
        String id = Quarry.VEINS.get(quarry.getValue(QuarryBlock.VEIN));
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
    }

    private void changed() {
        setChanged();
        int vein = quarry.level(Upgrade.VEIN);
        if (getBlockState().getValue(QuarryBlock.VEIN) != vein) level.setBlockAndUpdate(worldPosition, getBlockState().setValue(QuarryBlock.VEIN, vein));
        UIState page = EnderFrameAPI.get().findState(Ui.Template.blockInstanceId(this)); // there once somebody has opened the page
        if (page != null) showValues(page);
    }

    /** Only the values that changed are sent, and only to players who look at the page. */
    private void showValues(UIState page) {
        List<Map<String, Object>> upgrades = new ArrayList<>();
        for (Upgrade upgrade : Upgrade.values()) {
            boolean maxed = quarry.isMaxed(upgrade);
            upgrades.add(Map.of(
                    "id", upgrade.id(),
                    "icon", upgrade.icon,
                    "name", "tinyquarry.upgrade." + upgrade.id(),
                    "about", "tinyquarry.upgrade." + upgrade.id() + ".about",
                    "level", quarry.level(upgrade),
                    "cost", maxed ? "" : Quarry.shorten(quarry.cost(upgrade)),
                    "look", maxed ? "maxed" : quarry.canBuy(upgrade) ? "ready" : "poor"));
        }
        page.set("ore", Quarry.shorten(quarry.ore()))
                .set("perHit", Quarry.shorten(quarry.perHit()))
                .set("perSecond", Quarry.shorten(quarry.perSecond()))
                .set("vein", quarry.vein())
                .set("blocks", quarry.blocks())
                .set("miners", quarry.level(Upgrade.MINER))
                .set("drills", quarry.level(Upgrade.DRILL))
                .set("upgrades", upgrades);
    }

    // ------------------------------------------------------------------ saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("ore", quarry.ore());
        for (Upgrade upgrade : Upgrade.values()) tag.putInt(upgrade.id(), quarry.level(upgrade));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        Map<Upgrade, Integer> levels = new EnumMap<>(Upgrade.class);
        for (Upgrade upgrade : Upgrade.values()) levels.put(upgrade, tag.getInt(upgrade.id()));
        quarry.restore(tag.getLong("ore"), levels);
    }

    /** The item keeps the game when the block is broken (see the loot table), and Minecraft puts it back when the item is placed. */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (level == null) return;
        CompoundTag tag = saveCustomOnly(level.registryAccess());
        BlockEntity.addEntityType(tag, getType());
        components.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
    }
}
