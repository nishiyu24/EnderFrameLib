package com.example.tinyquarry;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The rules of the game: how much has been dug, what has been bought, and what that shows. It knows nothing about pages, players
 * or worlds, so everything that decides something is here and runs on the server.
 */
public final class Quarry {
    /** What the vein yields, from the first to the last level. */
    public static final List<String> VEINS = List.of("minecraft:coal_ore", "minecraft:copper_ore", "minecraft:iron_ore", "minecraft:gold_ore",
            "minecraft:diamond_ore", "minecraft:emerald_ore", "minecraft:ancient_debris");

    /** What can be bought. */
    public enum Upgrade {
        PICKAXE("minecraft:iron_pickaxe", 10, 1.2, 25),
        MINER("minecraft:barrel", 30, 1.25, 16),
        DRILL("minecraft:blast_furnace", 500, 1.35, 16),
        VEIN("minecraft:spyglass", 400, 9, VEINS.size() - 1);

        /** The item on the page. */
        public final String icon;
        public final int maxLevel;
        private final double firstCost, growth;

        Upgrade(String icon, double firstCost, double growth, int maxLevel) {
            this.icon = icon;
            this.firstCost = firstCost;
            this.growth = growth;
            this.maxLevel = maxLevel;
        }

        /** The name in actions, saved data and translation keys. */
        public String id() { return name().toLowerCase(Locale.ROOT); }

        /** The upgrade with this id, or {@code null}. The id may come from a client, so it can be anything. */
        public static Upgrade byId(String id) {
            for (Upgrade upgrade : values()) if (upgrade.id().equals(id)) return upgrade;
            return null;
        }
    }

    private long ore;
    private final Map<Upgrade, Integer> levels = new EnumMap<>(Upgrade.class);

    // ------------------------------------------------------------------ playing

    public void dig() { ore += perHit(); }

    /** One second of work of the miners and the drills. */
    public void work() { ore += perSecond(); }

    /** Buys one level. Returns {@code false}, and changes nothing, when there is not enough ore or nothing left to buy. */
    public boolean buy(Upgrade upgrade) {
        if (!canBuy(upgrade)) return false;
        ore -= cost(upgrade);
        levels.merge(upgrade, 1, Integer::sum);
        return true;
    }

    // ------------------------------------------------------------------ numbers

    public long ore() { return ore; }

    public int level(Upgrade upgrade) { return levels.getOrDefault(upgrade, 0); }

    public String vein() { return VEINS.get(level(Upgrade.VEIN)); }

    public long perHit() { return (1 + level(Upgrade.PICKAXE)) * richness(); }

    public long perSecond() { return (level(Upgrade.MINER) + 10L * level(Upgrade.DRILL)) * richness(); }

    private long richness() { return (long) Math.pow(3, level(Upgrade.VEIN)); }

    public boolean isMaxed(Upgrade upgrade) { return level(upgrade) >= upgrade.maxLevel; }

    public long cost(Upgrade upgrade) { return (long) Math.ceil(upgrade.firstCost * Math.pow(upgrade.growth, level(upgrade))); }

    public boolean canBuy(Upgrade upgrade) { return !isMaxed(upgrade) && ore >= cost(upgrade); }

    /** Restores saved values. */
    void restore(long ore, Map<Upgrade, Integer> levels) {
        this.ore = Math.max(0, ore);
        this.levels.clear();
        levels.forEach((upgrade, level) -> this.levels.put(upgrade, Math.clamp(level, 0, upgrade.maxLevel)));
    }

    // ------------------------------------------------------------------ the picture

    /**
     * The quarry as blocks, in the form that {@code <mc-scene data-blocks>} reads: {@code x,y,z:block;x,y,z:block}. Each upgrade adds to it:
     * ore in the floor for the pickaxe, barrels around it for the miners, furnaces on top of them for the drills, and a higher pile
     * in the middle for the vein.
     */
    public String blocks() {
        List<String> blocks = new ArrayList<>();
        int size = 5, floor = size * size;
        for (int i = 0; i < floor; i++) {
            // 7 and 25 have no common factor, so this visits every cell once, but not in rows
            int cell = i * 7 % floor;
            blocks.add(cell % size + ",0," + cell / size + ":" + (i < level(Upgrade.PICKAXE) ? vein() : "minecraft:deepslate"));
        }
        for (int y = 1; y <= 1 + level(Upgrade.VEIN) / 2; y++) blocks.add("2," + y + ",2:" + vein());
        int edge = 0;
        for (int cell = 0; cell < floor; cell++) {
            int x = cell % size, z = cell / size;
            if (x > 0 && x < size - 1 && z > 0 && z < size - 1) continue;
            if (edge < level(Upgrade.MINER)) blocks.add(x + ",1," + z + ":" + Upgrade.MINER.icon);
            if (edge < level(Upgrade.DRILL)) blocks.add(x + "," + (edge < level(Upgrade.MINER) ? 2 : 1) + "," + z + ":" + Upgrade.DRILL.icon);
            edge++;
        }
        return String.join(";", blocks);
    }

    /** 950, 1.25K, 3.4M … */
    public static String shorten(long number) {
        if (number < 1000) return Long.toString(number);
        double value = number;
        int unit = -1;
        while (value >= 1000 && unit < 5) {
            value /= 1000;
            unit++;
        }
        String digits = String.format(Locale.ROOT, "%.2f", Math.floor(value * 100) / 100); // never more than there is
        return digits.replaceAll("\\.?0+$", "") + "KMBTQE".charAt(unit);
    }
}
