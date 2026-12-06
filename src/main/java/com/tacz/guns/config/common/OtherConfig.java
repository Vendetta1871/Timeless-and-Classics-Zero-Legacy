package com.tacz.guns.config.common;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Lists;
import com.tacz.guns.legacy.config.ForgeConfigSpec;

import java.util.List;

public class OtherConfig {
    public static ForgeConfigSpec.BooleanValue DEFAULT_PACK_DEBUG;
    public static ForgeConfigSpec.IntValue TARGET_SOUND_DISTANCE;
    public static ForgeConfigSpec.DoubleValue SERVER_HITBOX_OFFSET;
    public static ForgeConfigSpec.BooleanValue SERVER_HITBOX_LATENCY_FIX;
    public static ForgeConfigSpec.DoubleValue SERVER_HITBOX_LATENCY_MAX_SAVE_MS;
    public static ForgeConfigSpec.ConfigValue<List<? extends String>> MATERIAL_OVERRIDES;

    /**
     * The default gun pack's shroomlight and crying obsidian recipes point at Unseen's Nether Backport's blocks.
     */
    private static final List<String> DEFAULT_MATERIAL_OVERRIDES = ImmutableList.of(
            "minecraft:crying_obsidian=nb:cry_obi",
            "minecraft:shroomlight=nb:shroom_light");

    public static void init(ForgeConfigSpec.Builder builder) {
        builder.push("other");

        builder.comment("Deprecated and ignored: use [gunpack].DefaultPackDebug in <game directory>/tacz/tacz-pre.toml.");
        DEFAULT_PACK_DEBUG = builder.define("DefaultPackDebug", false);

        builder.comment("The farthest sound distance of the target, including minecarts type");
        TARGET_SOUND_DISTANCE = builder.defineInRange("TargetSoundDistance", 128, 0, Integer.MAX_VALUE);

        builder.comment("Material overrides for gun pack recipes, advancements and loot: map a material that 1.12.2 does not have",
                "(an item id like minecraft:crying_obsidian, or a forge tag like forge:ingots/copper) to 1.12.2 items other",
                "mods add, as \"modid:name\", \"modid:name@meta\" (\"@*\" for any meta), or several of them separated by commas.",
                "The default gun pack's shroomlight and crying obsidian recipes use Unseen's Nether Backport (nb:cry_obi and",
                "nb:shroom_light) out of the box; edit these lines for other mods. A mapping to a mod that is not installed",
                "resolves to nothing. Applied when gun packs load: restart the game after changing it.");
        MATERIAL_OVERRIDES = builder.defineList("MaterialOverrides", Lists.newArrayList(DEFAULT_MATERIAL_OVERRIDES), value -> value instanceof String);

        serverConfig(builder);

        builder.pop();
    }

    /**
     * 这些配置不加入 cloth config api 中
     */
    private static void serverConfig(ForgeConfigSpec.Builder builder) {
        builder.comment("DEV: Server hitbox offset (If the hitbox is ahead, fill in a negative number)");
        SERVER_HITBOX_OFFSET = builder.defineInRange("ServerHitboxOffset", 3, -Double.MAX_VALUE, Double.MAX_VALUE);

        builder.comment("Server hitbox latency fix");
        SERVER_HITBOX_LATENCY_FIX = builder.define("ServerHitboxLatencyFix", true);

        builder.comment("The maximum latency (in milliseconds) for the server hitbox latency fix saved");
        SERVER_HITBOX_LATENCY_MAX_SAVE_MS = builder.defineInRange("ServerHitboxLatencyMaxSaveMs", 1000, 250, Double.MAX_VALUE);
    }
}
