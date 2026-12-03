package com.structureatlas.client.world;

import net.minecraft.data.worldgen.TerrainProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.BoundedFloatFunction;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 100% client-side seed-based structure locator for Minecraft 26.3.
 *
 * Supports Default, Large Biomes, Amplified, and Single Biome (FixedBiomeSource)
 * Overworld world generation alongside Nether and End dimensions using Vanilla
 * Minecraft's exact placement formulas, noise channels, and depth splines.
 */
public final class ClientSeedStructureLocator {
    public enum WorldGenMode {
        DEFAULT,
        LARGE_BIOMES,
        AMPLIFIED,
        SINGLE_BIOME
    }

    private static final Set<ResourceKey<Biome>> DEEP_OCEAN_BIOMES = Set.of(
        Biomes.DEEP_OCEAN,
        Biomes.DEEP_COLD_OCEAN,
        Biomes.DEEP_FROZEN_OCEAN,
        Biomes.DEEP_LUKEWARM_OCEAN
    );

    private static final Set<ResourceKey<Biome>> OCEAN_BIOMES = Set.of(
        Biomes.OCEAN,
        Biomes.DEEP_OCEAN,
        Biomes.COLD_OCEAN,
        Biomes.DEEP_COLD_OCEAN,
        Biomes.FROZEN_OCEAN,
        Biomes.DEEP_FROZEN_OCEAN,
        Biomes.LUKEWARM_OCEAN,
        Biomes.DEEP_LUKEWARM_OCEAN,
        Biomes.WARM_OCEAN
    );

    private static final Set<ResourceKey<Biome>> MONUMENT_SURROUNDING_BIOMES = Set.of(
        Biomes.OCEAN,
        Biomes.DEEP_OCEAN,
        Biomes.COLD_OCEAN,
        Biomes.DEEP_COLD_OCEAN,
        Biomes.FROZEN_OCEAN,
        Biomes.DEEP_FROZEN_OCEAN,
        Biomes.LUKEWARM_OCEAN,
        Biomes.DEEP_LUKEWARM_OCEAN,
        Biomes.WARM_OCEAN,
        Biomes.RIVER,
        Biomes.FROZEN_RIVER
    );

    private static final Set<ResourceKey<Biome>> PILLAGER_OUTPOST_BIOMES = Set.of(
        Biomes.DESERT,
        Biomes.PLAINS,
        Biomes.SAVANNA,
        Biomes.SNOWY_PLAINS,
        Biomes.TAIGA,
        Biomes.GROVE,
        Biomes.MEADOW,
        Biomes.FROZEN_PEAKS,
        Biomes.JAGGED_PEAKS,
        Biomes.STONY_PEAKS,
        Biomes.SNOWY_SLOPES,
        Biomes.CHERRY_GROVE
    );

    private static final Set<ResourceKey<Biome>> TRAIL_RUINS_BIOMES = Set.of(
        Biomes.TAIGA,
        Biomes.SNOWY_TAIGA,
        Biomes.OLD_GROWTH_PINE_TAIGA,
        Biomes.OLD_GROWTH_SPRUCE_TAIGA,
        Biomes.OLD_GROWTH_BIRCH_FOREST,
        Biomes.JUNGLE
    );

    private static final Set<ResourceKey<Biome>> SHIPWRECK_BIOMES = Set.of(
        Biomes.OCEAN,
        Biomes.DEEP_OCEAN,
        Biomes.COLD_OCEAN,
        Biomes.DEEP_COLD_OCEAN,
        Biomes.FROZEN_OCEAN,
        Biomes.DEEP_FROZEN_OCEAN,
        Biomes.LUKEWARM_OCEAN,
        Biomes.DEEP_LUKEWARM_OCEAN,
        Biomes.WARM_OCEAN,
        Biomes.BEACH,
        Biomes.SNOWY_BEACH
    );

    private static final Set<ResourceKey<Biome>> STRONGHOLD_BIASED_BIOMES = Set.of(
        Biomes.PLAINS,
        Biomes.SUNFLOWER_PLAINS,
        Biomes.SNOWY_PLAINS,
        Biomes.ICE_SPIKES,
        Biomes.DESERT,
        Biomes.FOREST,
        Biomes.FLOWER_FOREST,
        Biomes.BIRCH_FOREST,
        Biomes.DARK_FOREST,
        Biomes.OLD_GROWTH_BIRCH_FOREST,
        Biomes.OLD_GROWTH_PINE_TAIGA,
        Biomes.OLD_GROWTH_SPRUCE_TAIGA,
        Biomes.TAIGA,
        Biomes.SNOWY_TAIGA,
        Biomes.SAVANNA,
        Biomes.SAVANNA_PLATEAU,
        Biomes.WINDSWEPT_HILLS,
        Biomes.WINDSWEPT_GRAVELLY_HILLS,
        Biomes.WINDSWEPT_FOREST,
        Biomes.WINDSWEPT_SAVANNA,
        Biomes.JUNGLE,
        Biomes.SPARSE_JUNGLE,
        Biomes.BAMBOO_JUNGLE,
        Biomes.BADLANDS,
        Biomes.ERODED_BADLANDS,
        Biomes.WOODED_BADLANDS,
        Biomes.MEADOW,
        Biomes.GROVE,
        Biomes.SNOWY_SLOPES,
        Biomes.FROZEN_PEAKS,
        Biomes.JAGGED_PEAKS,
        Biomes.STONY_PEAKS,
        Biomes.MUSHROOM_FIELDS,
        Biomes.DRIPSTONE_CAVES,
        Biomes.LUSH_CAVES
    );

    private static volatile WorldGenMode activeWorldGenMode = WorldGenMode.DEFAULT;
    private static volatile ResourceKey<Biome> activeSingleBiome = null;

    private static long cachedClimateSeed = Long.MIN_VALUE;
    private static WorldGenMode cachedClimateMode = null;
    private static ResourceKey<Biome> cachedClimateSingleBiome = null;
    private static OverworldClimate cachedClimate = null;
    private static long cachedNetherSeed = Long.MIN_VALUE;
    private static NetherClimate cachedNetherClimate = null;
    private static long cachedEndSeed = Long.MIN_VALUE;
    private static EndTerrain cachedEndTerrain = null;

    private ClientSeedStructureLocator() {}

    public static void setActiveWorldGen(WorldGenMode mode, ResourceKey<Biome> singleBiome) {
        activeWorldGenMode = (mode == null) ? WorldGenMode.DEFAULT : mode;
        activeSingleBiome = (activeWorldGenMode == WorldGenMode.SINGLE_BIOME)
            ? (singleBiome != null ? singleBiome : Biomes.PLAINS)
            : null;
    }

    public static WorldGenMode getActiveWorldGenMode() {
        return activeWorldGenMode;
    }

    public static ResourceKey<Biome> getActiveSingleBiome() {
        return activeSingleBiome;
    }

    public static long parseSeed(String rawSeed) {
        String trimmed = rawSeed == null ? "" : rawSeed.trim();
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ignored) {
            return (long) trimmed.hashCode();
        }
    }

    public static List<StructureEntry> locateAround(
        long worldSeed,
        String dimensionId,
        int centerBlockX,
        int centerBlockZ,
        int chunkRadius
    ) {
        return locateAround(worldSeed, dimensionId, centerBlockX, centerBlockZ, chunkRadius, null, null);
    }

    public static List<StructureEntry> locateAround(
        long worldSeed,
        String dimensionId,
        int centerBlockX,
        int centerBlockZ,
        int chunkRadius,
        BooleanSupplier cancelled,
        Consumer<List<StructureEntry>> onProgress
    ) {
        int clampedRadius = Math.clamp(chunkRadius, 16, 1024);

        try {
            List<StructureEntry> vanilla = VanillaStructureEngine.locateAround(
                worldSeed,
                dimensionId,
                activeWorldGenMode,
                activeSingleBiome,
                centerBlockX,
                centerBlockZ,
                clampedRadius,
                cancelled,
                onProgress
            );
            if (vanilla != null) {
                return vanilla;
            }
        } catch (Throwable t) {
            org.slf4j.LoggerFactory.getLogger("StructureAtlas/Locator")
                .warn("VanillaStructureEngine failed, falling back to fast client locator", t);
        }

        int centerChunkX = centerBlockX >> 4;
        int centerChunkZ = centerBlockZ >> 4;
        long maxDistSq = (long) (clampedRadius * 16) * (long) (clampedRadius * 16);

        Map<String, StructureEntry> unique = new LinkedHashMap<>();
        String dim = dimensionId == null ? "minecraft:overworld" : dimensionId.toLowerCase();

        if (dim.contains("nether")) {
            scanNether(worldSeed, centerChunkX, centerChunkZ, clampedRadius, centerBlockX, centerBlockZ, maxDistSq, unique);
        } else if (dim.contains("end")) {
            scanEnd(worldSeed, centerChunkX, centerChunkZ, clampedRadius, centerBlockX, centerBlockZ, maxDistSq, unique);
        } else {
            scanOverworld(worldSeed, centerChunkX, centerChunkZ, clampedRadius, centerBlockX, centerBlockZ, maxDistSq, unique);
        }

        List<StructureEntry> sorted = new ArrayList<>(unique.values());
        sorted.sort(Comparator.comparingLong(e -> {
            long dx = e.x() - centerBlockX;
            long dz = e.z() - centerBlockZ;
            return dx * dx + dz * dz;
        }));
        return sorted;
    }

    private static void scanOverworld(
        long seed,
        int centerChunkX,
        int centerChunkZ,
        int chunkRadius,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        OverworldClimate climate = getClimate(seed);
        Random featureSeedRng = new Random(seed);
        long featMulA = featureSeedRng.nextLong();
        long featMulB = featureSeedRng.nextLong();

        // 1. Villages (spacing 34, separation 8, salt 10387312, linear — exact BiomeTags.HAS_VILLAGE_*)
        scanRandomSpread(seed, 34, 8, 10387312, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ResourceKey<Biome> biome = climate.sampleBiome(bx, bz);
            String id;
            String name;
            if (biome == Biomes.DESERT) {
                id = "minecraft:village_desert";
                name = "Desert Village";
            } else if (biome == Biomes.SAVANNA) {
                id = "minecraft:village_savanna";
                name = "Savanna Village";
            } else if (biome == Biomes.SNOWY_PLAINS) {
                id = "minecraft:village_snowy";
                name = "Snowy Village";
            } else if (biome == Biomes.TAIGA) {
                id = "minecraft:village_taiga";
                name = "Taiga Village";
            } else if (biome == Biomes.PLAINS || biome == Biomes.MEADOW) {
                id = "minecraft:village_plains";
                name = "Plains Village";
            } else {
                return;
            }
            putUnique(out, id, name, "settlement", bx, 68, bz, "V", 10);
        });

        // Trial Chambers (spacing 34, separation 12, salt 94251327, linear — UniformHeight(-40, -20), excluded from Deep Dark)
        scanRandomSpread(seed, 34, 12, 94251327, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int minX = cx << 4;
            int minZ = cz << 4;
            if (!withinRadius(minX + 8, minZ + 8, centerBlockX, centerBlockZ, maxDistSq)) return;
            Random tcRng = new Random(((long) cx * featMulA) ^ ((long) cz * featMulB) ^ seed);
            int startY = -40 + tcRng.nextInt(21);
            if (climate.sampleBiomeAtY(minX, startY, minZ) == Biomes.DEEP_DARK) return;
            putUnique(out, "minecraft:trial_chambers", "Trial Chambers", "dungeon", minX + 8, startY, minZ + 8, "TC", 6);
        });

        // Ancient Cities (spacing 24, separation 8, salt 20083232, linear — exact Deep Dark check at Y=-27)
        scanRandomSpread(seed, 24, 8, 20083232, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int minX = cx << 4;
            int minZ = cz << 4;
            Random rotRng = new Random(((long) cx * featMulA) ^ ((long) cz * featMulB) ^ seed);
            int rot = rotRng.nextInt(4);
            int checkX;
            int checkZ;
            switch (rot) {
                case 0 -> { // NONE
                    checkX = (minX - 13 + minX + 4) / 2;
                    checkZ = minZ;
                }
                case 1 -> { // CLOCKWISE_90
                    checkX = minX;
                    checkZ = (minZ - 13 + minZ + 4) / 2;
                }
                case 2 -> { // CLOCKWISE_180
                    checkX = (minX - 4 + minX + 13) / 2;
                    checkZ = minZ;
                }
                default -> { // COUNTERCLOCKWISE_90
                    checkX = minX;
                    checkZ = (minZ - 4 + minZ + 13) / 2;
                }
            }
            if (!withinRadius(checkX, checkZ, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiomeAtY(checkX, -27, checkZ) == Biomes.DEEP_DARK) {
                putUnique(out, "minecraft:ancient_city", "Ancient City", "dungeon", checkX, -51, checkZ, "AC", 3);
            }
        });

        // Ocean Monuments (spacing 32, separation 5, salt 10387313, triangular — Deep Ocean center + 29-block ocean/river surrounding)
        scanRandomSpread(seed, 32, 5, 10387313, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (!DEEP_OCEAN_BIOMES.contains(climate.sampleBiome(bx, bz))) return;
            if (!hasOceanMonumentSurrounding(climate, (cx << 4) + 9, (cz << 4) + 9)) return;
            putUnique(out, "minecraft:monument", "Ocean Monument", "monument", bx, 52, bz, "OM", 11);
        });

        // Woodland Mansions (spacing 80, separation 20, salt 10387319, triangular — Dark Forest only)
        scanRandomSpread(seed, 80, 20, 10387319, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 7;
            int bz = (cz << 4) + 7;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.DARK_FOREST) {
                putUnique(out, "minecraft:mansion", "Woodland Mansion", "monument", bx, 74, bz, "WM", 4);
            }
        });

        // Pillager Outposts (spacing 32, separation 8, salt 165745296, linear — LEGACY_TYPE_1 0.2F + 10-chunk Village ExclusionZone + HAS_PILLAGER_OUTPOST)
        scanRandomSpread(seed, 32, 8, 165745296, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            int i = cx >> 4;
            int j = cz >> 4;
            Random freqRng = new Random((long) (i ^ (j << 4)) ^ seed);
            freqRng.nextInt();
            if (freqRng.nextInt(5) != 0) return;
            if (hasVillagePlacementInRange(seed, cx, cz, 10)) return;
            if (PILLAGER_OUTPOST_BIOMES.contains(climate.sampleBiome(bx, bz))) {
                putUnique(out, "minecraft:pillager_outpost", "Pillager Outpost", "settlement", bx, 72, bz, "PO", 8);
            }
        });

        // Desert Pyramids (spacing 32, separation 8, salt 14357617, linear — Desert only)
        scanRandomSpread(seed, 32, 8, 14357617, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.DESERT) {
                putUnique(out, "minecraft:desert_pyramid", "Desert Pyramid", "ruin", bx, 66, bz, "DP", 14);
            }
        });

        // Jungle Temples (spacing 32, separation 8, salt 14357619, linear — Jungle / Bamboo Jungle)
        scanRandomSpread(seed, 32, 8, 14357619, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ResourceKey<Biome> biome = climate.sampleBiome(bx, bz);
            if (biome == Biomes.JUNGLE || biome == Biomes.BAMBOO_JUNGLE) {
                putUnique(out, "minecraft:jungle_pyramid", "Jungle Temple", "ruin", bx, 70, bz, "JT", 2);
            }
        });

        // Swamp Huts (spacing 32, separation 8, salt 14357620, linear — Swamp only)
        scanRandomSpread(seed, 32, 8, 14357620, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.SWAMP) {
                putUnique(out, "minecraft:swamp_hut", "Swamp Hut", "ruin", bx, 64, bz, "SW", 2);
            }
        });

        // Trail Ruins (spacing 34, separation 8, salt 83469867, linear — exact BiomeTags.HAS_TRAIL_RUINS)
        scanRandomSpread(seed, 34, 8, 83469867, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (TRAIL_RUINS_BIOMES.contains(climate.sampleBiome(bx, bz))) {
                putUnique(out, "minecraft:trail_ruins", "Trail Ruins", "ruin", bx, 60, bz, "TR", 6);
            }
        });

        // Shipwrecks (spacing 24, separation 4, salt 165745295, linear — exact IS_OCEAN / IS_BEACH)
        scanRandomSpread(seed, 24, 4, 165745295, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (SHIPWRECK_BIOMES.contains(climate.sampleBiome(bx, bz))) {
                putUnique(out, "minecraft:shipwreck", "Shipwreck", "ruin", bx, 58, bz, "SW", 9);
            }
        });

        // Ruined Portals (spacing 40, separation 15, salt 34222645, linear)
        scanRandomSpread(seed, 40, 15, 34222645, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.mode == WorldGenMode.SINGLE_BIOME && climate.singleBiome == Biomes.DEEP_DARK) return;
            putUnique(out, "minecraft:ruined_portal", "Ruined Portal", "ruin", bx, 66, bz, "RP", 5);
        });

        // Strongholds (exact vanilla 128 concentric rings + findBiomeHorizontal, lazy-snapped & cached per seed)
        scanStrongholds(climate, centerBlockX, centerBlockZ, maxDistSq, out);
    }

    private static boolean hasOceanMonumentSurrounding(OverworldClimate climate, int blockX, int blockZ) {
        if (climate.mode == WorldGenMode.SINGLE_BIOME) {
            return MONUMENT_SURROUNDING_BIOMES.contains(climate.singleBiome);
        }
        int minQx = (blockX - 29) >> 2;
        int maxQx = (blockX + 29) >> 2;
        int minQz = (blockZ - 29) >> 2;
        int maxQz = (blockZ + 29) >> 2;

        for (int qx = minQx; qx <= maxQx; qx++) {
            if (!MONUMENT_SURROUNDING_BIOMES.contains(climate.sampleBiome(qx << 2, minQz << 2))) return false;
            if (!MONUMENT_SURROUNDING_BIOMES.contains(climate.sampleBiome(qx << 2, maxQz << 2))) return false;
        }
        for (int qz = minQz + 1; qz < maxQz; qz++) {
            if (!MONUMENT_SURROUNDING_BIOMES.contains(climate.sampleBiome(minQx << 2, qz << 2))) return false;
            if (!MONUMENT_SURROUNDING_BIOMES.contains(climate.sampleBiome(maxQx << 2, qz << 2))) return false;
        }
        for (int qz = minQz + 1; qz < maxQz; qz++) {
            for (int qx = minQx + 1; qx < maxQx; qx++) {
                if (!MONUMENT_SURROUNDING_BIOMES.contains(climate.sampleBiome(qx << 2, qz << 2))) return false;
            }
        }
        return true;
    }

    private static boolean hasVillagePlacementInRange(long worldSeed, int cx, int cz, int chunkRange) {
        final int spacing = 34;
        final int bound = 34 - 8;
        final int salt = 10387312;
        int minRx = Math.floorDiv(cx - chunkRange, spacing);
        int maxRx = Math.floorDiv(cx + chunkRange, spacing);
        int minRz = Math.floorDiv(cz - chunkRange, spacing);
        int maxRz = Math.floorDiv(cz + chunkRange, spacing);

        for (int rx = minRx; rx <= maxRx; rx++) {
            for (int rz = minRz; rz <= maxRz; rz++) {
                long regionSeed = (long) rx * 341873128712L
                    + (long) rz * 132897987541L
                    + worldSeed
                    + (long) salt;
                Random rng = new Random(regionSeed);
                int vx = rx * spacing + rng.nextInt(bound);
                int vz = rz * spacing + rng.nextInt(bound);
                if (Math.abs(vx - cx) <= chunkRange && Math.abs(vz - cz) <= chunkRange) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void scanNether(
        long seed,
        int centerChunkX,
        int centerChunkZ,
        int chunkRadius,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        NetherClimate netherClimate = getNetherClimate(seed);
        Random baseSeedRng = new Random(seed);
        long mulA = baseSeedRng.nextLong();
        long mulB = baseSeedRng.nextLong();

        // Nether Complexes: spacing 27, separation 4, salt 30084232 (weight 2 Fortress, weight 3 Bastion)
        scanRandomSpread(seed, 27, 4, 30084232, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            Random typeRng = new Random(((long) cx * mulA) ^ ((long) cz * mulB) ^ seed);
            if (typeRng.nextInt(5) < 2) {
                putUnique(out, "minecraft:fortress", "Nether Fortress", "nether", bx, 64, bz, "NF", 4);
            } else if (!netherClimate.isBasaltDeltas(bx, bz)) {
                putUnique(out, "minecraft:bastion_remnant", "Bastion Remnant", "nether", bx, 64, bz, "BR", 6);
            } else {
                putUnique(out, "minecraft:fortress", "Nether Fortress", "nether", bx, 64, bz, "NF", 4);
            }
        });

        // Nether Ruined Portals: BuiltinStructureSets.RUINED_PORTALS (spacing 40, separation 15, salt 34222645)
        scanRandomSpread(seed, 40, 15, 34222645, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            putUnique(out, "minecraft:ruined_portal_nether", "Ruined Portal", "nether", bx, 60, bz, "RP", 5);
        });
    }

    private static void scanEnd(
        long seed,
        int centerChunkX,
        int centerChunkZ,
        int chunkRadius,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        EndTerrain endTerrain = getEndTerrain(seed);

        // End Cities: spacing 20, separation 11, salt 10387313, triangular (outer islands > 1024 blocks)
        scanRandomSpread(seed, 20, 11, 10387313, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            if ((long) cx * cx + (long) cz * cz <= 4096L) return;
            int bx = (cx << 4) + 7;
            int bz = (cz << 4) + 7;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (!endTerrain.canSpawnEndCity(cx, cz)) return;
            putUnique(out, "minecraft:end_city", "End City", "end", bx, 64, bz, "EC", 13);
        });
    }

    private static void scanStrongholds(
        OverworldClimate climate,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        climate.visitStrongholdsInRange(centerBlockX, centerBlockZ, maxDistSq, (bx, bz) -> {
            putUnique(out, "minecraft:stronghold", "Stronghold", "dungeon", bx, 24, bz, "SH", 5);
        });
    }

    @FunctionalInterface
    private interface ChunkVisitor {
        void visit(int chunkX, int chunkZ);
    }

    private static void scanRandomSpread(
        long worldSeed,
        int spacing,
        int separation,
        int salt,
        boolean triangular,
        int centerChunkX,
        int centerChunkZ,
        int chunkRadius,
        ChunkVisitor visitor
    ) {
        int minRegionX = Math.floorDiv(centerChunkX - chunkRadius, spacing);
        int maxRegionX = Math.floorDiv(centerChunkX + chunkRadius, spacing);
        int minRegionZ = Math.floorDiv(centerChunkZ - chunkRadius, spacing);
        int maxRegionZ = Math.floorDiv(centerChunkZ + chunkRadius, spacing);
        int bound = Math.max(1, spacing - separation);

        for (int rx = minRegionX; rx <= maxRegionX; rx++) {
            for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
                long regionSeed = (long) rx * 341873128712L
                    + (long) rz * 132897987541L
                    + worldSeed
                    + (long) salt;
                Random rng = new Random(regionSeed);
                int ox;
                int oz;
                if (triangular) {
                    ox = (rng.nextInt(bound) + rng.nextInt(bound)) / 2;
                    oz = (rng.nextInt(bound) + rng.nextInt(bound)) / 2;
                } else {
                    ox = rng.nextInt(bound);
                    oz = rng.nextInt(bound);
                }
                visitor.visit(rx * spacing + ox, rz * spacing + oz);
            }
        }
    }

    private static boolean withinRadius(int bx, int bz, int centerX, int centerZ, long maxDistSq) {
        long dx = bx - centerX;
        long dz = bz - centerZ;
        return dx * dx + dz * dz <= maxDistSq;
    }

    private static void putUnique(
        Map<String, StructureEntry> out,
        String registryId,
        String displayName,
        String category,
        int x,
        int y,
        int z,
        String symbol,
        int xaeroColorIndex
    ) {
        String key = registryId + "@" + (x >> 4) + "," + (z >> 4);
        out.putIfAbsent(key, new StructureEntry(
            registryId, displayName, category, x, y, z, symbol, xaeroColorIndex
        ));
    }

    private static synchronized OverworldClimate getClimate(long seed) {
        WorldGenMode mode = activeWorldGenMode;
        ResourceKey<Biome> single = activeSingleBiome;
        if (cachedClimate == null
            || cachedClimateSeed != seed
            || cachedClimateMode != mode
            || !Objects.equals(cachedClimateSingleBiome, single)) {
            cachedClimate = new OverworldClimate(seed, mode, single);
            cachedClimateSeed = seed;
            cachedClimateMode = mode;
            cachedClimateSingleBiome = single;
        }
        return cachedClimate;
    }

    private static synchronized NetherClimate getNetherClimate(long seed) {
        if (cachedNetherClimate == null || cachedNetherSeed != seed) {
            cachedNetherClimate = new NetherClimate(seed);
            cachedNetherSeed = seed;
        }
        return cachedNetherClimate;
    }

    private static synchronized EndTerrain getEndTerrain(long seed) {
        if (cachedEndTerrain == null || cachedEndSeed != seed) {
            cachedEndTerrain = new EndTerrain(seed);
            cachedEndSeed = seed;
        }
        return cachedEndTerrain;
    }

    private record ClimateSample(
        double temperature,
        double vegetation,
        double continentalness,
        double erosion,
        double ridge
    ) {}

    private static final class NetherClimate {
        private static final Climate.ParameterList<ResourceKey<Biome>> NETHER_BIOMES =
            MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.NETHER);

        private final Noise shift;
        private final Noise temperature;
        private final Noise vegetation;

        NetherClimate(long worldSeed) {
            PositionalRandomFactory factory = new XoroshiroRandomSource(worldSeed).forkPositional();
            this.shift = NormalNoise.createParity(-3, 1.0, 1.0, 1.0, 0.0).create(factory.fromHashOf("minecraft:offset"));
            this.temperature = NormalNoise.createParity(-10, 1.5, 0.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:temperature"));
            this.vegetation = NormalNoise.createParity(-8, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:vegetation"));
        }

        ResourceKey<Biome> sampleBiome(int blockX, int blockZ, float[] heights, int idx) {
            double qx = blockX >> 2;
            double qz = blockZ >> 2;
            double wx = qx + this.shift.get(qx, 0.0, qz) * 4.0;
            double wz = qz + this.shift.get(qz, qx, 0.0) * 4.0;
            double t = this.temperature.get(wx, 0.0, wz);
            double h = this.vegetation.get(wx, 0.0, wz);
            if (heights != null) {
                heights[idx] = (float) (t * 0.45 + h * 0.35);
            }
            return NETHER_BIOMES.findValue(Climate.target((float) t, (float) h, 0.0f, 0.0f, 0.0f, 0.0f));
        }

        // 0 = Nether Wastes, 1 = Soul Sand Valley, 2 = Crimson Forest, 3 = Warped Forest, 4 = Basalt Deltas
        int sampleBiomeIndex(int blockX, int blockZ, float[] heights, int idx) {
            ResourceKey<Biome> biome = sampleBiome(blockX, blockZ, heights, idx);
            if (biome == Biomes.SOUL_SAND_VALLEY) return 1;
            if (biome == Biomes.CRIMSON_FOREST) return 2;
            if (biome == Biomes.WARPED_FOREST) return 3;
            if (biome == Biomes.BASALT_DELTAS) return 4;
            return 0;
        }

        boolean isBasaltDeltas(int blockX, int blockZ) {
            return sampleBiome(blockX, blockZ, null, 0) == Biomes.BASALT_DELTAS;
        }
    }

    private static final class EndTerrain {
        private final SimplexNoise islandNoise;

        EndTerrain(long worldSeed) {
            RandomSource rng = new LegacyRandomSource(worldSeed);
            rng.consumeCount(17292);
            this.islandNoise = new SimplexNoise(rng);
        }

        private float getHeightValue(int x, int z) {
            int i = x / 2;
            int j = z / 2;
            int k = x % 2;
            int l = z % 2;
            float f = 100.0F - (float) Math.sqrt((double) (x * x + z * z)) * 8.0F;
            f = Math.max(-100.0F, Math.min(80.0F, f));

            for (int i1 = -12; i1 <= 12; i1++) {
                for (int j1 = -12; j1 <= 12; j1++) {
                    long k1 = (long) (i + i1);
                    long l1 = (long) (j + j1);
                    if (k1 * k1 + l1 * l1 > 4096L && this.islandNoise.get((double) k1, (double) l1) < -0.9F) {
                        float f1 = (Math.abs((float) k1) * 3439.0F + Math.abs((float) l1) * 147.0F) % 13.0F + 9.0F;
                        float f2 = (float) (k - i1 * 2);
                        float f3 = (float) (l - j1 * 2);
                        float f4 = 100.0F - (float) Math.sqrt(f2 * f2 + f3 * f3) * f1;
                        f4 = Math.max(-100.0F, Math.min(80.0F, f4));
                        if (f4 > f) {
                            f = f4;
                        }
                    }
                }
            }
            return f;
        }

        double sampleDensity(int blockX, int blockZ) {
            return ((double) getHeightValue(blockX / 8, blockZ / 8) - 8.0) / 128.0;
        }

        boolean canSpawnEndCity(int cx, int cz) {
            int j1 = (cx * 2 + 1) * 8;
            int k1 = (cz * 2 + 1) * 8;
            double erosion = sampleDensity(j1, k1);
            if (erosion < -0.0625) {
                return false;
            }
            int bx = (cx << 4) + 7;
            int bz = (cz << 4) + 7;
            return getHeightValue((bx - 5) / 8, (bz - 5) / 8) >= 0.0F
                && getHeightValue((bx + 5) / 8, (bz - 5) / 8) >= 0.0F
                && getHeightValue((bx - 5) / 8, (bz + 5) / 8) >= 0.0F
                && getHeightValue((bx + 5) / 8, (bz + 5) / 8) >= 0.0F;
        }
    }

    private static final class OverworldClimate {
        private static final Climate.ParameterList<ResourceKey<Biome>> OVERWORLD_BIOMES =
            MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD);

        private static final float OVERWORLD_GLOBAL_OFFSET = -0.50375F;

        private static final CubicSpline<BoundedFloatFunction<ClimateSample>> OVERWORLD_OFFSET_SPLINE =
            TerrainProvider.overworldOffset(
                BoundedFloatFunction.IDENTITY.comap(c -> (float) c.continentalness),
                BoundedFloatFunction.IDENTITY.comap(c -> (float) c.erosion),
                BoundedFloatFunction.IDENTITY.comap(c -> peaksAndValleys((float) c.ridge)),
                false
            );

        private static final CubicSpline<BoundedFloatFunction<ClimateSample>> OVERWORLD_AMPLIFIED_OFFSET_SPLINE =
            TerrainProvider.overworldOffset(
                BoundedFloatFunction.IDENTITY.comap(c -> (float) c.continentalness),
                BoundedFloatFunction.IDENTITY.comap(c -> (float) c.erosion),
                BoundedFloatFunction.IDENTITY.comap(c -> peaksAndValleys((float) c.ridge)),
                true
            );

        private final long worldSeed;
        private final WorldGenMode mode;
        private final ResourceKey<Biome> singleBiome;
        private final int singleBiomeColor;
        private final boolean singleBiomeWater;
        private final Noise shift;
        private final Noise temperature;
        private final Noise vegetation;
        private final Noise continentalness;
        private final Noise erosion;
        private final Noise ridge;
        private final int[] strongholdRoughChunkX = new int[128];
        private final int[] strongholdRoughChunkZ = new int[128];
        private final long[] strongholdForkSeeds = new long[128];
        private final int[][] strongholdSnapped = new int[128][];

        OverworldClimate(long worldSeed, WorldGenMode mode, ResourceKey<Biome> singleBiome) {
            this.worldSeed = worldSeed;
            this.mode = (mode == null) ? WorldGenMode.DEFAULT : mode;
            this.singleBiome = (this.mode == WorldGenMode.SINGLE_BIOME)
                ? (singleBiome != null ? singleBiome : Biomes.PLAINS)
                : null;
            this.singleBiomeColor = this.singleBiome != null ? colorForBiome(this.singleBiome) : 0xFF73A64E;
            this.singleBiomeWater = this.singleBiome != null && MONUMENT_SURROUNDING_BIOMES.contains(this.singleBiome);

            PositionalRandomFactory factory = new XoroshiroRandomSource(worldSeed).forkPositional();
            this.shift = NormalNoise.createParity(-3, 1.0, 1.0, 1.0, 0.0).create(factory.fromHashOf("minecraft:offset"));
            if (this.mode == WorldGenMode.LARGE_BIOMES) {
                // Exact vanilla NoiseData#registerBiomeNoises(-2, *_LARGE)
                this.temperature = NormalNoise.createParity(-12, 1.5, 0.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:temperature_large"));
                this.vegetation = NormalNoise.createParity(-10, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:vegetation_large"));
                this.continentalness = NormalNoise.createParity(-11, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:continentalness_large"));
                this.erosion = NormalNoise.createParity(-11, 1.0, 1.0, 0.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:erosion_large"));
            } else {
                this.temperature = NormalNoise.createParity(-10, 1.5, 0.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:temperature"));
                this.vegetation = NormalNoise.createParity(-8, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:vegetation"));
                this.continentalness = NormalNoise.createParity(-9, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:continentalness"));
                this.erosion = NormalNoise.createParity(-9, 1.0, 1.0, 0.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:erosion"));
            }
            this.ridge = NormalNoise.createParity(-7, 1.0, 2.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:ridge"));
            initStrongholdRings();
        }

        private void initStrongholdRings() {
            final int distance = 32;
            final int count = 128;
            int spread = 3;
            RandomSource rng = new LegacyRandomSource(this.worldSeed);
            double angle = rng.nextDouble() * Math.PI * 2.0;
            int inRing = 0;
            int ring = 0;

            for (int i = 0; i < count; i++) {
                double dist = (double) (4 * distance + distance * ring * 6)
                    + (rng.nextDouble() - 0.5) * (double) distance * 2.5;
                this.strongholdRoughChunkX[i] = (int) Math.round(Math.cos(angle) * dist);
                this.strongholdRoughChunkZ[i] = (int) Math.round(Math.sin(angle) * dist);
                this.strongholdForkSeeds[i] = rng.nextLong();

                angle += (Math.PI * 2.0) / (double) spread;
                if (++inRing == spread) {
                    ring++;
                    inRing = 0;
                    spread += 2 * spread / (ring + 1);
                    spread = Math.min(spread, count - i);
                    angle += rng.nextDouble() * Math.PI * 2.0;
                }
            }
        }

        void visitStrongholdsInRange(int centerBlockX, int centerBlockZ, long maxDistSq, ChunkVisitor visitor) {
            double maxDist = Math.sqrt((double) maxDistSq) + 160.0;
            long broadMaxDistSq = (long) (maxDist * maxDist);

            for (int i = 0; i < 128; i++) {
                int roughBx = (this.strongholdRoughChunkX[i] << 4) + 8;
                int roughBz = (this.strongholdRoughChunkZ[i] << 4) + 8;
                long rdx = roughBx - centerBlockX;
                long rdz = roughBz - centerBlockZ;
                if (rdx * rdx + rdz * rdz > broadMaxDistSq) continue;

                int[] pos = getOrSnapStronghold(i);
                if (withinRadius(pos[0], pos[1], centerBlockX, centerBlockZ, maxDistSq)) {
                    visitor.visit(pos[0], pos[1]);
                }
            }
        }

        private int[] getOrSnapStronghold(int index) {
            int[] existing = this.strongholdSnapped[index];
            if (existing != null) {
                return existing;
            }
            synchronized (this.strongholdSnapped) {
                if (this.strongholdSnapped[index] != null) {
                    return this.strongholdSnapped[index];
                }
                int k1 = this.strongholdRoughChunkX[index];
                int l1 = this.strongholdRoughChunkZ[index];
                RandomSource forked = new LegacyRandomSource(this.strongholdForkSeeds[index]);

                int originX = (k1 << 4) + 8;
                int originZ = (l1 << 4) + 8;
                int resChunkX;
                int resChunkZ;

                if (this.mode == WorldGenMode.SINGLE_BIOME) {
                    // Exact vanilla FixedBiomeSource#findBiomeHorizontal
                    if (STRONGHOLD_BIASED_BIOMES.contains(this.singleBiome)) {
                        int bx = originX - 112 + forked.nextInt(225);
                        int bz = originZ - 112 + forked.nextInt(225);
                        resChunkX = bx >> 4;
                        resChunkZ = bz >> 4;
                    } else {
                        resChunkX = k1;
                        resChunkZ = l1;
                    }
                } else {
                    int qOriginX = originX >> 2;
                    int qOriginZ = originZ >> 2;
                    int qRadius = 112 >> 2; // 28 quarts

                    int bestBx = originX;
                    int bestBz = originZ;
                    boolean hasMatch = false;
                    int foundCount = 0;

                    for (int dz = -qRadius; dz <= qRadius; dz++) {
                        for (int dx = -qRadius; dx <= qRadius; dx++) {
                            int qx = qOriginX + dx;
                            int qz = qOriginZ + dz;
                            ResourceKey<Biome> biome = sampleBiomeAtY(qx << 2, 0, qz << 2);
                            if (STRONGHOLD_BIASED_BIOMES.contains(biome)) {
                                if (!hasMatch || forked.nextInt(foundCount + 1) == 0) {
                                    bestBx = qx << 2;
                                    bestBz = qz << 2;
                                    hasMatch = true;
                                }
                                foundCount++;
                            }
                        }
                    }

                    resChunkX = hasMatch ? (bestBx >> 4) : k1;
                    resChunkZ = hasMatch ? (bestBz >> 4) : l1;
                }

                int[] snapped = new int[] { (resChunkX << 4) + 4, (resChunkZ << 4) + 4 };
                this.strongholdSnapped[index] = snapped;
                return snapped;
            }
        }

        ClimateSample sample(int blockX, int blockZ) {
            double qx = blockX >> 2;
            double qz = blockZ >> 2;
            double wx = qx + this.shift.get(qx, 0.0, qz) * 4.0;
            double wz = qz + this.shift.get(qz, qx, 0.0) * 4.0;
            return new ClimateSample(
                this.temperature.get(wx, 0.0, wz),
                this.vegetation.get(wx, 0.0, wz),
                this.continentalness.get(wx, 0.0, wz),
                this.erosion.get(wx, 0.0, wz),
                this.ridge.get(wx, 0.0, wz)
            );
        }

        private static float peaksAndValleys(float ridge) {
            return -(Math.abs(Math.abs(ridge) - 0.6666667F) - 0.33333334F) * 3.0F;
        }

        ResourceKey<Biome> sampleBiome(int blockX, int blockZ) {
            if (this.mode == WorldGenMode.SINGLE_BIOME) {
                return this.singleBiome;
            }
            ClimateSample c = sample(blockX, blockZ);
            return OVERWORLD_BIOMES.findValue(Climate.target(
                (float) c.temperature,
                (float) c.vegetation,
                (float) c.continentalness,
                (float) c.erosion,
                0.0f,
                (float) c.ridge
            ));
        }

        ResourceKey<Biome> sampleBiomeAtY(int blockX, int blockY, int blockZ) {
            if (this.mode == WorldGenMode.SINGLE_BIOME) {
                return this.singleBiome;
            }
            ClimateSample c = sample(blockX, blockZ);
            int quartBlockY = (blockY >> 2) << 2;
            double t = (quartBlockY + 64.0) / 384.0;
            float yGrad = (float) (t <= 0.0 ? 1.5 : (t >= 1.0 ? -1.5 : 1.5 - 3.0 * t));
            float splineOffset = (this.mode == WorldGenMode.AMPLIFIED)
                ? CubicSpline.sample(OVERWORLD_AMPLIFIED_OFFSET_SPLINE, c)
                : CubicSpline.sample(OVERWORLD_OFFSET_SPLINE, c);
            float depth = yGrad + OVERWORLD_GLOBAL_OFFSET + splineOffset;
            return OVERWORLD_BIOMES.findValue(Climate.target(
                (float) c.temperature,
                (float) c.vegetation,
                (float) c.continentalness,
                (float) c.erosion,
                depth,
                (float) c.ridge
            ));
        }

        private static int colorForBiome(ResourceKey<Biome> biome) {
            if (biome == Biomes.DEEP_FROZEN_OCEAN) return 0xFF234872;
            if (biome == Biomes.DEEP_COLD_OCEAN) return 0xFF1B3E69;
            if (biome == Biomes.DEEP_LUKEWARM_OCEAN) return 0xFF1A4E7A;
            if (biome == Biomes.DEEP_OCEAN) return 0xFF183B68;
            if (biome == Biomes.FROZEN_OCEAN) return 0xFF4F82B0;
            if (biome == Biomes.COLD_OCEAN) return 0xFF275888;
            if (biome == Biomes.WARM_OCEAN) return 0xFF2B8DA3;
            if (biome == Biomes.LUKEWARM_OCEAN) return 0xFF2673A3;
            if (biome == Biomes.OCEAN) return 0xFF246096;
            if (biome == Biomes.FROZEN_RIVER) return 0xFF78A9CE;
            if (biome == Biomes.RIVER) return 0xFF2C6FA8;
            if (biome == Biomes.BEACH) return 0xFFD4C58D;
            if (biome == Biomes.SNOWY_BEACH) return 0xFFC2D1DB;
            if (biome == Biomes.STONY_SHORE) return 0xFF7E848A;
            if (biome == Biomes.DESERT) return 0xFFDFC87E;
            if (biome == Biomes.BADLANDS || biome == Biomes.WOODED_BADLANDS) return 0xFFC86D3D;
            if (biome == Biomes.ERODED_BADLANDS) return 0xFFD98D4D;
            if (biome == Biomes.SAVANNA || biome == Biomes.SAVANNA_PLATEAU || biome == Biomes.WINDSWEPT_SAVANNA) return 0xFF989E4E;
            if (biome == Biomes.BAMBOO_JUNGLE) return 0xFF4E9D35;
            if (biome == Biomes.JUNGLE || biome == Biomes.SPARSE_JUNGLE) return 0xFF378C2D;
            if (biome == Biomes.SWAMP) return 0xFF4C6442;
            if (biome == Biomes.MANGROVE_SWAMP) return 0xFF566B3F;
            if (biome == Biomes.DARK_FOREST) return 0xFF2D5229;
            if (biome == Biomes.BIRCH_FOREST || biome == Biomes.OLD_GROWTH_BIRCH_FOREST) return 0xFF6E9B52;
            if (biome == Biomes.FOREST || biome == Biomes.FLOWER_FOREST) return 0xFF497E3B;
            if (biome == Biomes.TAIGA || biome == Biomes.OLD_GROWTH_PINE_TAIGA || biome == Biomes.OLD_GROWTH_SPRUCE_TAIGA) return 0xFF456953;
            if (biome == Biomes.SNOWY_TAIGA) return 0xFF94B1BC;
            if (biome == Biomes.ICE_SPIKES) return 0xFFB0D8EC;
            if (biome == Biomes.SNOWY_PLAINS || biome == Biomes.SNOWY_SLOPES || biome == Biomes.FROZEN_PEAKS || biome == Biomes.JAGGED_PEAKS || biome == Biomes.GROVE) return 0xFFDAE4EC;
            if (biome == Biomes.STONY_PEAKS || biome == Biomes.WINDSWEPT_HILLS || biome == Biomes.WINDSWEPT_GRAVELLY_HILLS || biome == Biomes.WINDSWEPT_FOREST) return 0xFF889098;
            if (biome == Biomes.CHERRY_GROVE) return 0xFFD998B4;
            if (biome == Biomes.MUSHROOM_FIELDS) return 0xFF7D637A;
            if (biome == Biomes.MEADOW) return 0xFF6EA566;
            if (biome == Biomes.DEEP_DARK) return 0xFF1A2A34;
            if (biome == Biomes.LUSH_CAVES) return 0xFF4E8C44;
            if (biome == Biomes.DRIPSTONE_CAVES) return 0xFF7B6756;
            return 0xFF73A64E;
        }

        // Returns packed ARGB and writes elevation height + water flag into out arrays at idx
        int sampleDetailed(int blockX, int blockZ, float[] heights, boolean[] waterFlags, int idx) {
            double qx = blockX >> 2;
            double qz = blockZ >> 2;
            double wx = qx + this.shift.get(qx, 0.0, qz) * 4.0;
            double wz = qz + this.shift.get(qz, qx, 0.0) * 4.0;
            double c = this.continentalness.get(wx, 0.0, wz);

            if (this.mode == WorldGenMode.SINGLE_BIOME) {
                double e = this.erosion.get(wx, 0.0, wz);
                double r = this.ridge.get(wx, 0.0, wz);
                double pv = 1.0 - Math.abs(3.0 * Math.abs(r) - 2.0);
                heights[idx] = (float) (0.20 + c * 0.40 - e * 0.35 + pv * 0.20);
                waterFlags[idx] = this.singleBiomeWater;
                return this.singleBiomeColor;
            }

            double t = this.temperature.get(wx, 0.0, wz);

            // Deep Ocean & Mushroom Fields
            if (c < -0.455) {
                if (c < -0.72) {
                    double r = this.ridge.get(wx, 0.0, wz);
                    if (r > 0.62) {
                        heights[idx] = 0.25f;
                        waterFlags[idx] = false;
                        return 0xFF7D637A; // Mushroom Fields
                    }
                }
                heights[idx] = (float) (c * 0.5);
                waterFlags[idx] = true;
                if (t < -0.45) return 0xFF234872; // Deep Frozen Ocean
                if (t < -0.15) return 0xFF1B3E69; // Deep Cold Ocean
                if (t > 0.45) return 0xFF1D5B85;  // Deep Warm Ocean
                if (t > 0.20) return 0xFF1A4E7A;  // Deep Lukewarm Ocean
                return 0xFF183B68;                // Deep Ocean
            }

            // Shallow Ocean
            if (c < -0.19) {
                heights[idx] = (float) (c * 0.4);
                waterFlags[idx] = true;
                if (t < -0.45) return 0xFF4F82B0; // Frozen Ocean
                if (t < -0.15) return 0xFF275888; // Cold Ocean
                if (t > 0.45) return 0xFF2B8DA3;  // Warm Coral Ocean
                if (t > 0.20) return 0xFF2673A3;  // Lukewarm Ocean
                return 0xFF246096;                // Ocean
            }

            double e = this.erosion.get(wx, 0.0, wz);
            double r = this.ridge.get(wx, 0.0, wz);
            double pv = 1.0 - Math.abs(3.0 * Math.abs(r) - 2.0);
            float elevation = (float) (0.20 + Math.max(0.0, c + 0.19) * 0.55 - e * 0.42 + pv * 0.25);
            if (this.mode == WorldGenMode.AMPLIFIED) {
                elevation *= 1.35f;
            }
            heights[idx] = elevation;

            // Winding Rivers carved along ridge zero-crossings
            if (c >= -0.15 && Math.abs(r) < 0.042 && e > -0.35) {
                heights[idx] = -0.05f;
                waterFlags[idx] = true;
                return t < -0.45 ? 0xFF78A9CE : 0xFF2C6FA8; // Frozen / Normal River
            }

            waterFlags[idx] = false;

            // Coast / Beaches / Stony Shores
            if (c < -0.11) {
                if (e < -0.25) return 0xFF7E848A; // Stony Shore
                return t < -0.45 ? 0xFFC2D1DB : 0xFFD4C58D; // Snowy / Sand Beach
            }

            // High Mountains & Peaks
            if (e < -0.375) {
                if (t < -0.20 || elevation > 0.92f) return 0xFFEEF4F8; // Snowy Peaks
                if (t > -0.20 && t < 0.12 && pv > 0.35) return 0xFFD998B4; // Cherry Grove
                return 0xFF889098; // Stony Peaks
            }

            // Swamps & Mangrove Swamps
            if (e > 0.45 && t > -0.45 && t < 0.55) {
                return t > 0.22 ? 0xFF566B3F : 0xFF4C6442;
            }

            double v = this.vegetation.get(wx, 0.0, wz);

            // Hot Biomes: Desert & Badlands
            if (t > 0.55) {
                if (v < -0.10) return 0xFFDFC87E; // Desert
                if (e < 0.05) return pv > 0.25 ? 0xFFD98D4D : 0xFFC86D3D; // Badlands / Mesa
                return 0xFFCEB470;
            }

            // Warm Biomes: Savanna, Jungle, Bamboo Jungle
            if (t > 0.20) {
                if (v > 0.30) return r > 0.25 ? 0xFF4E9D35 : 0xFF378C2D; // Bamboo / Jungle
                if (v < 0.05) return 0xFF989E4E; // Savanna
                return 0xFF548A3C; // Lush Forest
            }

            // Freezing Biomes: Snowy Plains / Ice Spikes / Snowy Taiga
            if (t < -0.45) {
                if (v > 0.15) return 0xFF94B1BC; // Snowy Taiga
                return pv > 0.55 ? 0xFFB0D8EC : 0xFFDAE4EC; // Ice Spikes / Snowy Plains
            }

            // Cool Biomes: Taiga / Old Growth Spruce
            if (t < -0.15) {
                return v > 0.15 ? 0xFF385745 : 0xFF456953;
            }

            // Temperate Biomes: Dark Forest, Forest, Birch Forest, Meadow, Plains
            if (v > 0.24) return 0xFF2D5229; // Dark Forest
            if (v > 0.08) return r > 0.18 ? 0xFF6E9B52 : 0xFF497E3B; // Birch / Oak Forest
            if (e < -0.15) return 0xFF6EA566; // Meadow
            return 0xFF73A64E; // Plains
        }

        int sampleColor(int blockX, int blockZ) {
            float[] h = new float[1];
            boolean[] w = new boolean[1];
            return sampleDetailed(blockX, blockZ, h, w, 0);
        }
    }

    public static void fillBiomeTileBuffer(
        long seed,
        String dimensionId,
        int originBlockX,
        int originBlockZ,
        double blocksPerTile,
        int cols,
        int rows,
        int[] outColors
    ) {
        String dim = dimensionId == null ? "minecraft:overworld" : dimensionId.toLowerCase();
        int total = cols * rows;
        float[] heights = new float[total];
        boolean[] waterFlags = new boolean[total];
        double halfTile = blocksPerTile * 0.5;

        if (dim.contains("nether")) {
            NetherClimate nether = getNetherClimate(seed);
            for (int row = 0; row < rows; row++) {
                int bz = (int) Math.floor(originBlockZ + row * blocksPerTile + halfTile);
                int rowOffset = row * cols;
                for (int col = 0; col < cols; col++) {
                    int bx = (int) Math.floor(originBlockX + col * blocksPerTile + halfTile);
                    int idx = rowOffset + col;
                    int biome = nether.sampleBiomeIndex(bx, bz, heights, idx);
                    outColors[idx] = switch (biome) {
                        case 1 -> 0xFF473D37;
                        case 2 -> 0xFF842230;
                        case 3 -> 0xFF1F6662;
                        case 4 -> 0xFF41444C;
                        default -> 0xFF632828;
                    };
                }
            }
        } else if (dim.contains("end")) {
            EndTerrain endTerrain = getEndTerrain(seed);
            for (int row = 0; row < rows; row++) {
                int bz = (int) Math.floor(originBlockZ + row * blocksPerTile + halfTile);
                int rowOffset = row * cols;
                for (int col = 0; col < cols; col++) {
                    int bx = (int) Math.floor(originBlockX + col * blocksPerTile + halfTile);
                    int idx = rowOffset + col;
                    long distSq = (long) bx * bx + (long) bz * bz;
                    if (distSq < 25600L) {
                        heights[idx] = 0.5f;
                        outColors[idx] = 0xFFE0D9A2;
                    } else if (distSq < 1048576L) {
                        heights[idx] = -0.5f;
                        waterFlags[idx] = true;
                        outColors[idx] = 0xFF140E20;
                    } else {
                        double island = endTerrain.sampleDensity(bx, bz);
                        heights[idx] = (float) island;
                        if (island >= -0.0625) {
                            outColors[idx] = island > 0.25 ? 0xFFE3DC9F : 0xFFCFC78F;
                        } else {
                            waterFlags[idx] = true;
                            outColors[idx] = 0xFF171026;
                        }
                    }
                }
            }
        } else {
            OverworldClimate climate = getClimate(seed);
            for (int row = 0; row < rows; row++) {
                int bz = (int) Math.floor(originBlockZ + row * blocksPerTile + halfTile);
                int rowOffset = row * cols;
                for (int col = 0; col < cols; col++) {
                    int bx = (int) Math.floor(originBlockX + col * blocksPerTile + halfTile);
                    int idx = rowOffset + col;
                    outColors[idx] = climate.sampleDetailed(bx, bz, heights, waterFlags, idx);
                }
            }
        }

        // Cartographic post-pass: subtle NW->SE topographic hillshading + crisp coastline edge contours
        for (int row = 0; row < rows; row++) {
            int rowOffset = row * cols;
            int prevRowOffset = Math.max(0, row - 1) * cols;
            int nextRowOffset = Math.min(rows - 1, row + 1) * cols;
            for (int col = 0; col < cols; col++) {
                int idx = rowOffset + col;
                int base = outColors[idx];
                boolean isWater = waterFlags[idx];
                int leftCol = Math.max(0, col - 1);
                int rightCol = Math.min(cols - 1, col + 1);

                boolean touchesEdge = waterFlags[prevRowOffset + col] != isWater
                    || waterFlags[nextRowOffset + col] != isWater
                    || waterFlags[rowOffset + leftCol] != isWater
                    || waterFlags[rowOffset + rightCol] != isWater;

                float shade;
                if (touchesEdge) {
                    shade = isWater ? 1.12f : 0.86f;
                } else if (!isWater) {
                    float h = heights[idx];
                    float hNW = (heights[prevRowOffset + col] + heights[rowOffset + leftCol]) * 0.5f;
                    float slope = Math.clamp((h - hNW) * 1.35f, -0.13f, 0.13f);
                    float grain = ((((col * 73) ^ (row * 151)) & 3) - 1.5f) * 0.012f;
                    shade = 1.0f + slope + grain;
                } else {
                    float wave = ((((col * 31) + (row * 17)) & 3) == 0) ? 0.97f : 1.0f;
                    shade = wave;
                }
                outColors[idx] = scaleRgb(base, shade);
            }
        }
    }

    private static int scaleRgb(int argb, float factor) {
        int r = Math.clamp(Math.round(((argb >> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp(Math.round(((argb >> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static int sampleBiomeColor(long seed, String dimensionId, int blockX, int blockZ) {
        String dim = dimensionId == null ? "minecraft:overworld" : dimensionId.toLowerCase();
        if (dim.contains("nether")) {
            int biome = getNetherClimate(seed).sampleBiomeIndex(blockX, blockZ, null, 0);
            return switch (biome) {
                case 1 -> 0xFF473D37;
                case 2 -> 0xFF842230;
                case 3 -> 0xFF1F6662;
                case 4 -> 0xFF41444C;
                default -> 0xFF632828;
            };
        }
        if (dim.contains("end")) {
            long distSq = (long) blockX * blockX + (long) blockZ * blockZ;
            if (distSq < 25600L) return 0xFFE0D9A2;
            if (distSq < 1048576L) return 0xFF140E20;
            double island = getEndTerrain(seed).sampleDensity(blockX, blockZ);
            return island >= -0.0625 ? (island > 0.25 ? 0xFFE3DC9F : 0xFFCFC78F) : 0xFF171026;
        }
        return getClimate(seed).sampleColor(blockX, blockZ);
    }
}
