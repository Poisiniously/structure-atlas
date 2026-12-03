package com.structureatlas.client.ui;

import com.structureatlas.StructureAtlasMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves structure icons for the map pins and filter sidebar:
 * 1. Custom pixel-art icon at {@code assets/structureatlas/textures/map/icons/<name>.png} if present
 *    (automatically picks up newly added icons or resource-pack reloads via F3+T).
 * 2. Official built-in Vanilla explorer map decoration sprite for every structure that has one.
 * 3. Crisp Vanilla ItemStack icon fallback for structures that do not have a map icon yet.
 */
public final class VanillaStructureIcons {
    public record MapIconSprite(
        ResourceLocation texture,
        float u,
        float v,
        int regionWidth,
        int regionHeight,
        int textureWidth,
        int textureHeight
    ) {}

    private static final Map<String, ItemStack> ITEM_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Optional<MapIconSprite>> MAP_ICON_CACHE = new ConcurrentHashMap<>();
    private static volatile ResourceManager cachedResourceManager = null;

    private VanillaStructureIcons() {}

    public static MapIconSprite resolveMapIcon(String structureRegistryId) {
        String norm = normalizeStructurePath(structureRegistryId);
        if (norm.isEmpty()) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        ResourceManager rm = (mc != null) ? mc.getResourceManager() : null;
        if (rm != cachedResourceManager) {
            MAP_ICON_CACHE.clear();
            cachedResourceManager = rm;
        }
        return MAP_ICON_CACHE.computeIfAbsent(norm, key -> Optional.ofNullable(lookupMapIcon(key, rm))).orElse(null);
    }

    private static MapIconSprite lookupMapIcon(String norm, ResourceManager rm) {
        if (rm != null) {
            MapIconSprite custom = tryCustomIcon(norm, rm);
            if (custom != null) {
                return custom;
            }
        }
        return resolveVanillaDecoration(norm, rm);
    }

    private static MapIconSprite tryCustomIcon(String norm, ResourceManager rm) {
        ResourceLocation exact = StructureAtlasMod.id("textures/map/icons/" + norm + ".png");
        if (rm.getResource(exact).isPresent()) {
            return new MapIconSprite(exact, 0.0f, 0.0f, 8, 8, 8, 8);
        }
        String fallbackName = customFallbackName(norm);
        if (fallbackName != null) {
            ResourceLocation fallback = StructureAtlasMod.id("textures/map/icons/" + fallbackName + ".png");
            if (rm.getResource(fallback).isPresent()) {
                return new MapIconSprite(fallback, 0.0f, 0.0f, 8, 8, 8, 8);
            }
        }
        return null;
    }

    private static String customFallbackName(String norm) {
        if (norm.startsWith("ruined_portal_")) {
            return "ruined_portal";
        }
        if (norm.startsWith("shipwreck_")) {
            return "shipwreck";
        }
        return null;
    }

    private static MapIconSprite resolveVanillaDecoration(String norm, ResourceManager rm) {
        String name = vanillaDecorationName(norm);
        if (name == null) {
            return null;
        }
        ResourceLocation texture = mcId("textures/map/decorations/" + name + ".png");
        if (rm == null || rm.getResource(texture).isPresent()) {
            return new MapIconSprite(texture, 0.0f, 0.0f, 8, 8, 8, 8);
        }
        return null;
    }

    private static String vanillaDecorationName(String norm) {
        return switch (norm) {
            case "mansion" -> "woodland_mansion";
            case "monument" -> "ocean_monument";
            case "trial_chambers" -> "trial_chambers";
            case "village_plains", "village" -> "plains_village";
            case "village_desert" -> "desert_village";
            case "village_savanna" -> "savanna_village";
            case "village_snowy" -> "snowy_village";
            case "village_taiga" -> "taiga_village";
            case "jungle_pyramid" -> "jungle_temple";
            case "swamp_hut" -> "swamp_hut";
            // Included natively in Minecraft 26.3+ (and supported via resource packs on earlier versions)
            case "ancient_city" -> "ancient_city";
            case "desert_pyramid" -> "desert_pyramid";
            default -> null;
        };
    }

    private static ResourceLocation mcId(String path) {
        return ResourceLocation.withDefaultNamespace(path);
    }

    private static String normalizeStructurePath(String structureRegistryId) {
        if (structureRegistryId == null || structureRegistryId.isBlank()) {
            return "";
        }
        String lower = structureRegistryId.trim().toLowerCase();
        int colon = lower.indexOf(':');
        return (colon >= 0) ? lower.substring(colon + 1) : lower;
    }

    public static ItemStack resolveItem(String structureRegistryId) {
        String key = structureRegistryId == null ? "" : structureRegistryId.toLowerCase();
        return ITEM_CACHE.computeIfAbsent(key, VanillaStructureIcons::createItemForKey);
    }

    private static ItemStack createItemForKey(String path) {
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
