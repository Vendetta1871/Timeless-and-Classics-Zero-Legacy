package com.tacz.guns.config.util;

import com.tacz.guns.GunMod;
import com.tacz.guns.config.common.OtherConfig;
import com.tacz.guns.legacy.util.ResourceLocations;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.oredict.OreDictionary;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the {@code [other].MaterialOverrides} config into the lookup tables {@link com.tacz.guns.legacy.util.LegacyIngredients}
 * consults while gun packs load.
 * <p>
 * Gun pack recipes (and advancement and loot item references) name 1.20.1 materials; the ones 1.12.2 does not have
 * (the default gun pack's {@code minecraft:crying_obsidian} and {@code minecraft:shroomlight}, for example) resolve to
 * an empty ingredient and their recipes stay uncraftable. The config maps such a material — an item id or a forge tag —
 * to 1.12.2 items other mods add ({@code "modid:name"}, {@code "modid:name@meta"}, {@code "@*"} for any meta, several
 * separated by commas); the default gun pack's shroomlight and crying obsidian recipes point at Unseen's Nether
 * Backport ({@code nb:cry_obi}, {@code nb:shroom_light}) out of the box.
 * <p>
 * {@link #init()} only parses the config (the mod's constructor and the in-game config screen call it); the target
 * items are resolved lazily while gun packs load, when the registries are complete, so a mapping to a mod that is not
 * installed resolves to nothing and the material falls back to its normal resolution.
 */
public final class MaterialOverrideConfigRead {
    /**
     * normalized from id → the raw {@code id[@meta|*]} targets as configured, in order
     */
    private static volatile Map<String, List<String>> targets = Collections.emptyMap();
    /**
     * resolved ingredients (null when none of the targets resolve), filled while gun packs load; cleared by {@link #init()}
     */
    private static final Map<String, Ingredient> resolved = new HashMap<>();

    private MaterialOverrideConfigRead() {
    }

    public static void init() {
        Map<String, List<String>> parsed = new LinkedHashMap<>();
        for (String entry : OtherConfig.MATERIAL_OVERRIDES.get()) {
            String value = entry.trim();
            int separator = value.indexOf('=');
            if (separator <= 0 || separator == value.length() - 1) {
                GunMod.LOGGER.warn("Ignoring malformed material override '{}' in other.MaterialOverrides (expected missing=target)", entry);
                continue;
            }
            ResourceLocation from = ResourceLocations.tryParse(value.substring(0, separator).trim());
            if (from == null) {
                GunMod.LOGGER.warn("Ignoring material override '{}' with an invalid material id", entry);
                continue;
            }
            List<String> list = parsed.computeIfAbsent(from.toString(), key -> new ArrayList<>());
            for (String target : value.substring(separator + 1).split(",")) {
                String trimmed = target.trim();
                if (!trimmed.isEmpty()) {
                    list.add(trimmed);
                }
            }
        }
        targets = parsed;
        synchronized (resolved) {
            resolved.clear();
        }
    }

    /**
     * The ingredient {@code id} is overridden to, or {@code null} when the config does not map it or none of its
     * targets resolve to an item (the mod that adds them is not installed).
     */
    @Nullable
    public static Ingredient ingredient(String id) {
        ResourceLocation location = ResourceLocations.tryParse(id);
        if (location == null) {
            return null;
        }
        String key = location.toString();
        List<String> list = targets.get(key);
        if (list == null) {
            return null;
        }
        synchronized (resolved) {
            if (resolved.containsKey(key)) {
                return resolved.get(key);
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (String target : list) {
                ItemStack stack = parseStack(target);
                if (stack != null) {
                    stacks.add(stack);
                }
            }
            Ingredient ingredient = stacks.isEmpty() ? null : Ingredient.fromStacks(stacks.toArray(new ItemStack[0]));
            resolved.put(key, ingredient);
            return ingredient;
        }
    }

    /**
     * {@code modid:name@meta} or {@code modid:name@*} → the stack, or {@code null} when the item does not exist or the
     * meta is malformed.
     */
    @Nullable
    private static ItemStack parseStack(String spec) {
        String[] parts = spec.split("@", 2);
        ResourceLocation location = ResourceLocations.tryParse(parts[0]);
        if (location == null) {
            return null;
        }
        Item item = Item.REGISTRY.getObject(location);
        if (item == null) {
            return null;
        }
        int meta = 0;
        if (parts.length > 1) {
            if ("*".equals(parts[1])) {
                meta = OreDictionary.WILDCARD_VALUE;
            } else {
                try {
                    meta = Integer.parseInt(parts[1]);
                } catch (NumberFormatException exception) {
                    GunMod.LOGGER.warn("Ignoring material override target '{}' with an invalid meta", spec);
                    return null;
                }
            }
        }
        return new ItemStack(item, 1, meta);
    }
}
