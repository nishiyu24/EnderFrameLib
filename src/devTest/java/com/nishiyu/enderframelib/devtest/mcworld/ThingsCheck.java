package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3f;

/**
 * 段 3 の試し（{@code mcworld.check=things}）: モブ・ブロックエンティティ・アイテムを並べて刻みを止め、同じ視点の本物の画面とコピーを撮る。続けて、登録された全ての種類を
 * 1 つずつ描かせ、頂点が 1 つも届かない種類と落ちる種類を数える。
 */
final class ThingsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int Y = 220;
    private static final String STILL = "NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[180f,0f]";

    private ThingsCheck() {}

    /** 手前から奥へ並べるエンティティ（種類と、足す NBT）。 */
    private static final List<List<String>> MOBS = List.of(
            List.of("chicken", "rabbit", "cat", "wolf", "bee", "allay", "fox", "frog", "slime|Size:1"),
            List.of("cow", "pig", "sheep|Color:14b", "villager|VillagerData:{type:\"plains\",profession:\"librarian\",level:3}", "zombie|equipment:1,ArmorItems:[{id:\"diamond_boots\",count:1},{id:\"iron_leggings\",count:1},{id:\"golden_chestplate\",count:1},{id:\"leather_helmet\",count:1}],HandItems:[{id:\"iron_sword\",count:1},{}]",
                    "skeleton|HandItems:[{id:\"bow\",count:1},{}]", "creeper", "witch", "blaze"),
            List.of("horse|Variant:3", "iron_golem", "enderman", "spider", "polar_bear", "llama", "camel", "warden", "ghast"));

    private static void clear() { command("kill @e[type=!minecraft:player]", "fill -16 " + (Y - 1) + " -4 16 " + (Y - 1) + " 28 minecraft:smooth_stone", "fill -16 " + Y + " -4 16 " + (Y + 9) + " 28 minecraft:air"); }

    static void run() {
        command("time set 6000", "weather clear", "difficulty easy", "gamerule doMobSpawning false", "tick unfreeze", "execute in minecraft:overworld run tp @a 0.5 " + (Y + 3) + " -3.5 0 18", "forceload add -16 -16 31 31");
        sleep(2500);
        clear();
        doing(() -> {
            MC.options.renderDistance().set(5); // 空の上の台だけを見る
            MC.options.glintSpeed().set(0.0); // 付呪の輝きの帯をそろえる
            MC.options.hideGui = true;
            MC.player.getAbilities().flying = true;
            MC.player.setDeltaMovement(0, 0, 0);
        });
        for (int row = 0; row < MOBS.size(); row++) for (int i = 0; i < MOBS.get(row).size(); i++) {
            String[] m = MOBS.get(row).get(i).split("\\|", 2);
            double gap = 2 + row * 1.2;
            command("summon minecraft:" + m[0] + " " + (0.5 + (i - 4) * gap) + " " + Y + " " + (3 + row * 5 + row * row) + " {" + STILL + (m.length > 1 ? "," + m[1] : "") + "}");
        }
        shoot("things-mobs", "0.5 " + (Y + 3) + " -3.5 0 14");
        shoot("things-mobs-near", "-2.5 " + (Y + 0.3) + " -0.5 -15 5");
        command("time set 18000", "setblock 0 " + Y + " 5 minecraft:torch");
        shoot("things-mobs-night", "0.5 " + (Y + 2) + " -2.5 0 14");
        command("time set 6000");

        clear();
        String[] blocks = {"chest", "ender_chest", "trapped_chest[type=single]", "red_shulker_box", "enchanting_table", "bell[attachment=floor]", "decorated_pot", "conduit", "lectern[has_book=true]",
                "oak_sign[rotation=8]{front_text:{messages:['\"Hello\"','\"World\"','{\"text\":\"red\",\"color\":\"red\"}','\"4\"']}}", "red_banner[rotation=8]{patterns:[{pattern:\"creeper\",color:\"white\"},{pattern:\"border\",color:\"black\"}]}",
                "skeleton_skull[rotation=8]", "creeper_head[rotation=8]", "dragon_head[rotation=8]", "campfire{Items:[{Slot:0b,id:\"beef\",count:1},{Slot:1b,id:\"cod\",count:1}]}", "spawner{SpawnData:{entity:{id:\"pig\"}}}", "end_portal", "end_gateway"};
        for (int i = 0; i < blocks.length; i++) command("setblock " + ((i % 9 - 4) * 2) + " " + Y + " " + (4 + i / 9 * 4) + " minecraft:" + blocks[i]);
        command("setblock -6 " + Y + " 13 minecraft:red_bed[part=foot,facing=south]", "setblock -6 " + Y + " 14 minecraft:red_bed[part=head,facing=south]", "fill 5 " + (Y - 2) + " 13 7 " + (Y - 2) + " 15 minecraft:iron_block",
                "setblock 6 " + (Y - 1) + " 14 minecraft:beacon", "fill 0 " + Y + " 14 3 " + (Y + 2) + " 14 minecraft:oak_planks", "setblock 0 " + (Y + 2) + " 13 minecraft:oak_wall_hanging_sign[facing=north]{front_text:{messages:['\"Hang\"','\"\"','\"\"','\"\"']}}",
                "setblock 2 " + (Y + 1) + " 13 minecraft:birch_wall_sign[facing=north]{front_text:{has_glowing_text:1b,color:\"orange\",messages:['\"glow\"','\"text\"','\"\"','\"\"']}}");
        sleep(2500); // 灯台の光が伸びるまで
        shoot("things-blocks", "0.5 " + (Y + 3) + " -3.5 0 20");
        shoot("things-signs", "0.5 " + (Y + 0.4) + " 8.5 0 0");

        clear();
        String[] items = {"diamond_sword", "apple", "grass_block|20", "golden_apple", "iron_pickaxe|1,components:{\"minecraft:enchantments\":{levels:{\"minecraft:efficiency\":3}}}", "shield", "trident", "chest", "potion"};
        for (int i = 0; i < items.length; i++) {
            String[] v = items[i].split("\\|", 2);
            command("summon minecraft:item " + (0.5 + (i - 4) * 1.2) + " " + Y + " 1.5 {PickupDelay:32767,Age:-32768,Item:{id:\"minecraft:" + v[0] + "\",count:" + (v.length > 1 ? v[1] : "1") + "}}");
        }
        command("fill -8 " + Y + " 10 8 " + (Y + 4) + " 10 minecraft:oak_planks", "summon item_frame -6 " + (Y + 1) + " 9 {Facing:2b,Item:{id:\"clock\",count:1}}", "summon item_frame -4 " + (Y + 1) + " 9 {Facing:2b,Item:{id:\"diamond_block\",count:1}}",
                "summon glow_item_frame -2 " + (Y + 1) + " 9 {Facing:2b,Item:{id:\"netherite_axe\",count:1}}", "summon painting 1 " + (Y + 1) + " 9 {facing:2b,variant:\"minecraft:kebab\"}",
                "summon armor_stand -5 " + Y + " 6 {ShowArms:1b,Rotation:[180f,0f],ArmorItems:[{id:\"netherite_boots\",count:1},{id:\"diamond_leggings\",count:1,components:{\"minecraft:enchantments\":{levels:{\"minecraft:protection\":1}}}},{id:\"elytra\",count:1},{id:\"turtle_helmet\",count:1}],HandItems:[{id:\"torch\",count:1},{}]}",
                "summon chest_minecart -2.5 " + Y + " 6 {Rotation:[90f,0f]}", "summon chest_boat 0.5 " + Y + " 6.5 {Type:\"cherry\",Rotation:[160f,0f]}", "summon tnt 3.5 " + Y + " 6 {fuse:200}",
                "summon falling_block 5 " + Y + " 6 {BlockState:{Name:\"anvil\"},Time:1,NoGravity:1b}", "summon experience_orb 6.5 " + (Y + 0.2) + " 5 {Value:100s,NoGravity:1b}", "summon end_crystal -7.5 " + Y + " 6 {ShowBottom:0b}",
                "summon arrow -1 " + (Y + 1.5) + " 5 {NoGravity:1b,Rotation:[60f,10f]}", "summon firework_rocket 2 " + (Y + 1.5) + " 5 {NoGravity:1b,LifeTime:9999}", "summon zombie 7 " + Y + " 3 {" + STILL + ",CustomName:'\"Name tag\"',CustomNameVisible:1b,HasVisualFire:1b}",
                "summon block_display -7 " + (Y + 2) + " 5 {block_state:{Name:\"glass\"}}", "summon text_display 3 " + (Y + 3) + " 7 {text:'\"text display\"',billboard:\"center\"}");
        shoot("things-items", "0.5 " + (Y + 1.6) + " -2.5 0 12");

        clear();
        String[] shown = {"golden_apple", "iron_pickaxe\",count:1,components:{\"minecraft:enchantments\":{levels:{\"minecraft:efficiency\":3}}},\"x\":\"", "potion", "diamond_chestplate\",count:1,components:{\"minecraft:enchantments\":{levels:{\"minecraft:protection\":1}}},\"x\":\"", "spyglass"};
        for (int i = 0; i < 10; i++) command("summon item_display " + (0.5 + (i % 5 - 2) * 1.3) + " " + (Y + 0.8 + i / 5 * 1.4) + " 0.5 {item:{id:\"minecraft:" + shown[i % 5] + "\"},transformation:{left_rotation:{axis:[0,1,0],angle:" + (i < 5 ? 1.2 : 2.6)
                + "},right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[1.2f,1.2f,1.2f]}}");
        shoot("things-close", "0.5 " + (Y + 0.1) + " -2.5 0 2");

        clear();
        for (int i = 0; i < 9; i++) command("particle minecraft:" + List.of("flame", "smoke", "cloud", "heart", "crit", "end_rod", "note", "happy_villager", "block{block_state:\"stone\"}").get(i) + " " + (0.5 + (i - 4) * 1.5) + " " + (Y + 1.5) + " 4 0.3 0.4 0.3 0 25 force");
        shoot("things-particles", "0.5 " + (Y + 1.6) + " -2.5 0 6");
        clear();
        command("weather rain");
        shoot("things-snow", "0.5 " + (Y + 1.6) + " -2.5 0 6");
        shoot("things-rain", McWorldCheck.near("forest", 2, 0, 5));
        command("weather clear", "tick unfreeze", "worldborder center 0 0", "worldborder set 40");
        shoot("things-border", "12.5 " + (Y + 1.6) + " 8.5 -60 5");
        command("worldborder set 59999968", "tick unfreeze", "execute in minecraft:overworld run tp @a 0.5 " + (Y + 3) + " -3.5 0 18");
        clear();
        census();
        command("difficulty peaceful", "forceload remove all");
        doing(McWorldCheck::settings);
    }

    /** 刻みを止めて、本物とコピーを撮る。 */
    private static void shoot(String name, String at) {
        String only = System.getProperty("mcworld.only", "");
        if (!only.isEmpty() && !List.of(only.split("\\+")).contains(name)) return;
        command("tick unfreeze", "execute in minecraft:overworld run tp @a " + at);
        sleep(name.equals("things-particles") ? 250 : 1500);
        command("tick freeze");
        sleep(name.equals("things-particles") ? 100 : 700);
        McWorldCheck.pair(name);
        McWorld.LOG.info("[things] 撮った: {} {}", name, at);
    }

    /** 全ての種類を 1 つずつ描かせる。 */
    private static void census() {
        Map<String, TreeSet<String>> found = new TreeMap<>();
        int[] drawn = {0, 0};
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) doing(() -> {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            try {
                Entity e = type.create(MC.level);
                if (e == null) {
                    note(found, "エンティティ: 作れない", id);
                    return;
                }
                e.moveTo(MC.player.getX(), MC.player.getY(), MC.player.getZ() + 5, 0, 0);
                int quads = quads(to -> MC.getEntityRenderDispatcher().render(e, 0, 0, 5, 0, 1, new PoseStack(), to, LightTexture.FULL_BRIGHT));
                if (quads == 0) note(found, "エンティティ: 頂点なし", id);
                else drawn[0]++;
            } catch (RuntimeException e) {
                note(found, "エンティティ: 落ちた", id + " " + e);
            }
        });
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof EntityBlock b)) continue;
            doing(() -> {
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                BlockEntity e = b.newBlockEntity(BlockPos.containing(MC.player.position()), block.defaultBlockState());
                if (e == null || MC.getBlockEntityRenderDispatcher().getRenderer(e) == null) return;
                try {
                    e.setLevel(MC.level);
                    int quads = quads(to -> MC.getBlockEntityRenderDispatcher().getRenderer(e).render(e, 1, new PoseStack(), to, LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY));
                    if (quads == 0) note(found, "ブロックエンティティ: 頂点なし", id);
                    else drawn[1]++;
                } catch (RuntimeException x) {
                    note(found, "ブロックエンティティ: 落ちた", id + " " + x);
                }
            });
        }
        McWorld.LOG.info("[things] 描けたエンティティ {} 種、ブロックエンティティのブロック {} 種", drawn[0], drawn[1]);
        found.forEach((what, ids) -> McWorld.LOG.info("[things] {} {} 種: {}", what, ids.size(), ids));
    }

    private static int quads(java.util.function.Consumer<Catcher> how) {
        Catcher to = new Catcher(null, Paint::of, Paint::matrix, (paint, uv) -> false);
        to.begin(new Vector3f(), new Vector3f(), new Vector3f(0, 0, 1), 0.01f);
        how.accept(to);
        return to.end().values().stream().mapToInt(b -> b.quads).sum();
    }

    private static void note(Map<String, TreeSet<String>> found, String what, String id) { found.computeIfAbsent(what, k -> new TreeSet<>()).add(id); }
}
