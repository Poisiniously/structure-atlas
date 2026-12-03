package com.structureatlas.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class StructureAtlasConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH =
        FabricLoader.getInstance().getConfigDir().resolve("structureatlas.json");

    public boolean requireShiftModifier = true;
    public int scanRadiusChunks = 96;
    public String copyFormat = "xyz"; // "xyz", "tp", or "xaero"
    public String worldGenMode = "auto"; // "auto", "default", "large_biomes", "amplified", or "single_biome"
    public boolean autoDetectDarkModeResourcePack = true;
    public boolean temporaryXaeroWaypoints = false;
    public boolean showChunkGrid = true;
    public boolean shareLootedToServer = false;
    public boolean hideLootedStructures = false;
    public Map<String, String> worldSeeds = new LinkedHashMap<>();
    public Set<String> hiddenStructureTypes = new LinkedHashSet<>();
    public Map<String, Map<String, String>> lootedStructures = new LinkedHashMap<>();

    private static StructureAtlasConfig instance = new StructureAtlasConfig();

    public static StructureAtlasConfig get() {
        return instance;
    }

    public String getSeedForWorld(String worldKey) {
        if (this.worldSeeds == null) {
            this.worldSeeds = new LinkedHashMap<>();
        }
        String seed = this.worldSeeds.get(worldKey);
        if (seed != null && !seed.isBlank()) {
            return seed;
        }
        // Fallback for seeds saved under the legacy shared "singleplayer" key
        if (worldKey != null && worldKey.startsWith("singleplayer:")) {
            return this.worldSeeds.getOrDefault("singleplayer", "");
        }
        return "";
    }

    public void setSeedForWorld(String worldKey, String rawSeed) {
        if (this.worldSeeds == null) {
            this.worldSeeds = new LinkedHashMap<>();
        }
        String trimmed = rawSeed == null ? "" : rawSeed.trim();
        if (trimmed.isEmpty()) {
            this.worldSeeds.remove(worldKey);
        } else {
            this.worldSeeds.put(worldKey, trimmed);
        }
        save();
    }

    public boolean isStructureEnabled(String filterKey) {
        if (this.hiddenStructureTypes == null) {
            this.hiddenStructureTypes = new LinkedHashSet<>();
        }
        return !this.hiddenStructureTypes.contains(filterKey);
    }

    public void toggleStructureType(String filterKey) {
        if (this.hiddenStructureTypes == null) {
            this.hiddenStructureTypes = new LinkedHashSet<>();
        }
        if (!this.hiddenStructureTypes.remove(filterKey)) {
            this.hiddenStructureTypes.add(filterKey);
        }
        save();
    }

    public void setStructureTypesEnabled(Collection<String> keys, boolean enabled) {
        if (this.hiddenStructureTypes == null) {
            this.hiddenStructureTypes = new LinkedHashSet<>();
        }
        if (enabled) {
            this.hiddenStructureTypes.removeAll(keys);
        } else {
            this.hiddenStructureTypes.addAll(keys);
        }
        save();
    }

    public boolean isLooted(String worldKey, String lootKey) {
        if (this.lootedStructures == null || worldKey == null || lootKey == null) {
            return false;
        }
        Map<String, String> map = this.lootedStructures.get(worldKey);
        return map != null && map.containsKey(lootKey);
    }

    public String getLootedBy(String worldKey, String lootKey) {
        if (this.lootedStructures == null || worldKey == null || lootKey == null) {
            return "";
        }
        Map<String, String> map = this.lootedStructures.get(worldKey);
        return map == null ? "" : map.getOrDefault(lootKey, "");
    }

    public boolean setLooted(String worldKey, String lootKey, boolean looted, String markedBy) {
        if (worldKey == null || lootKey == null || lootKey.isBlank()) {
            return false;
        }
        if (this.lootedStructures == null) {
            this.lootedStructures = new LinkedHashMap<>();
        }
        Map<String, String> map = this.lootedStructures.computeIfAbsent(worldKey, k -> new LinkedHashMap<>());
        boolean changed;
        if (looted) {
            String by = (markedBy == null || markedBy.isBlank()) ? "Player" : markedBy.trim();
            String prev = map.put(lootKey, by);
            changed = prev == null || !prev.equals(by);
        } else {
            changed = map.remove(lootKey) != null;
            if (map.isEmpty()) {
                this.lootedStructures.remove(worldKey);
            }
        }
        if (changed) {
            save();
        }
        return changed;
    }

    public Set<String> getLootedKeys(String worldKey) {
        if (this.lootedStructures == null || worldKey == null) {
            return Set.of();
        }
        Map<String, String> map = this.lootedStructures.get(worldKey);
        return map == null ? Set.of() : new LinkedHashSet<>(map.keySet());
    }

    public void toggleHideLooted() {
        this.hideLootedStructures = !this.hideLootedStructures;
        save();
    }

    public void toggleShareLootedToServer() {
        this.shareLootedToServer = !this.shareLootedToServer;
        save();
    }

    public void resetDefaults() {
        this.requireShiftModifier = true;
        this.scanRadiusChunks = 96;
        this.copyFormat = "xyz";
        this.worldGenMode = "auto";
        this.autoDetectDarkModeResourcePack = true;
        this.temporaryXaeroWaypoints = false;
        this.showChunkGrid = true;
        this.shareLootedToServer = false;
        this.hideLootedStructures = false;
        save();
    }

    public static void load() {
        if (Files.exists(CONFIG_PATH)) {
            try {
                instance = GSON.fromJson(Files.readString(CONFIG_PATH), StructureAtlasConfig.class);
                if (instance == null) {
                    instance = new StructureAtlasConfig();
                }
                sanitize(instance);
            } catch (Exception e) {
                com.structureatlas.StructureAtlasMod.LOGGER.warn(
                    "Failed to parse structureatlas.json; resetting to defaults: {}", e.getMessage()
                );
                instance = new StructureAtlasConfig();
            }
        } else {
            save();
        }
    }

    private static void sanitize(StructureAtlasConfig cfg) {
        cfg.scanRadiusChunks = Math.max(16, Math.min(1024, cfg.scanRadiusChunks));
        if (cfg.copyFormat == null || cfg.copyFormat.isBlank()) {
            cfg.copyFormat = "xyz";
        }
        if (cfg.worldGenMode == null || cfg.worldGenMode.isBlank()) {
            cfg.worldGenMode = "auto";
        }
        if (cfg.worldSeeds == null) {
            cfg.worldSeeds = new LinkedHashMap<>();
        }
        if (cfg.hiddenStructureTypes == null) {
            cfg.hiddenStructureTypes = new LinkedHashSet<>();
        }
        if (cfg.lootedStructures == null) {
            cfg.lootedStructures = new LinkedHashMap<>();
        }
    }

    public static void save() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Files.writeString(CONFIG_PATH, GSON.toJson(instance));
        } catch (IOException e) {
            com.structureatlas.StructureAtlasMod.LOGGER.warn(
                "Failed to save structureatlas.json: {}", e.getMessage()
            );
        }
    }
}
