package com.structureatlas.client.ui;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maps every world structure strictly to built-in Vanilla Minecraft ItemStack icons
 * rendered via GuiGraphicsExtractor.item(...).
 *
 * Using native Vanilla ItemStacks avoids broken map_decorations atlas paths in 26.2
 * (so Ocean Monument, Trial Chambers, Woodland Mansion, Villages, etc. ALWAYS render
 * crisply) and automatically inherits any installed resource pack.
 */
public final class VanillaStructureIcons {
    private static final Map<String, ItemStack> ICON_CACHE = new ConcurrentHashMap<>();

    private VanillaStructureIcons() {}

    public static ItemStack resolveItem(String structureRegistryId) {
        String key = structureRegistryId == null ? "" : structureRegistryId.toLowerCase();
        return ICON_CACHE.computeIfAbsent(key, VanillaStructureIcons::createItemForKey);
    }

    private static ItemStack createItemForKey(String path) {
        // Villages use the official Vanilla Emerald item icon
        if (path.contains("village")) {
            return new ItemStack(Items.EMERALD);
        }
        if (path.contains("monument")) {
            return new ItemStack(Items.PRISMARINE_CRYSTALS);
        }
        if (path.contains("trial_chambers")) {
            return new ItemStack(Items.TRIAL_KEY);
        }
        if (path.contains("mansion")) {
            return new ItemStack(Items.TOTEM_OF_UNDYING);
        }
        if (path.contains("jungle_pyramid")) {
            return new ItemStack(Items.MOSSY_COBBLESTONE);
        }
        if (path.contains("swamp_hut")) {
            return new ItemStack(Items.CAULDRON);
        }
        if (path.contains("ancient_city")) {
            return new ItemStack(Items.ECHO_SHARD);
        }
        if (path.contains("stronghold")) {
            return new ItemStack(Items.ENDER_EYE);
        }
        if (path.contains("pillager_outpost")) {
            return new ItemStack(Items.CROSSBOW);
        }
        if (path.contains("ruined_portal")) {
            return new ItemStack(Items.CRYING_OBSIDIAN);
        }
        if (path.contains("desert_pyramid")) {
            return new ItemStack(Items.CHISELED_SANDSTONE);
        }
        if (path.contains("trail_ruins")) {
            return new ItemStack(Items.BRUSH);
        }
        if (path.contains("shipwreck")) {
            return new ItemStack(Items.OAK_BOAT);
        }
        if (path.contains("fortress")) {
            return new ItemStack(Items.BLAZE_ROD);
        }
        if (path.contains("bastion")) {
            return new ItemStack(Items.GILDED_BLACKSTONE);
        }
        if (path.contains("fossil")) {
            return new ItemStack(Items.BONE_BLOCK);
        }
        if (path.contains("end_city")) {
            return new ItemStack(Items.SHULKER_SHELL);
        }
        return new ItemStack(Items.FILLED_MAP);
    }
}
