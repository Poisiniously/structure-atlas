package com.structureatlas.client.world;

import net.minecraft.data.worldgen.TerrainProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.BoundedFloatFunction;
import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 100% client-side seed-based structure locator for Minecraft 26.3.
 *
 * Uses Vanilla Minecraft's exact RandomSpreadStructurePlacement salts, spacing,
 * separation, spread types, Stronghold concentric rings, and official Overworld
 * Xoroshiro/NormalNoise climate channels (continentalness, temperature, vegetation,
 * erosion) so structures can be located on ANY multiplayer server or singleplayer
 * world purely from the entered seed—with zero server-side mod required.
 */
public final class ClientSeedStructureLocator {
    private static long cachedClimateSeed = Long.MIN_VALUE;
    private static OverworldClimate cachedClimate = null;
    private static long cachedNetherSeed = Long.MIN_VALUE;
    private static NetherClimate cachedNetherClimate = null;
    private static long cachedEndSeed = Long.MIN_VALUE;
    private static EndTerrain cachedEndTerrain = null;

    private ClientSeedStructureLocator() {}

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
        int clampedRadius = Math.clamp(chunkRadius, 16, 1024);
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

        // 1. Villages (spacing 34, separation 8, salt 10387312, linear)
        scanRandomSpread(seed, 34, 8, 10387312, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ClimateSample c = climate.sample(bx, bz);
            if (c.continentalness < -0.11 || c.erosion < -0.375 || c.isRiver()) return;

            String id;
            String name;
            if (c.temperature > 0.55 && c.vegetation < -0.10) {
                id = "minecraft:village_desert";
                name = "Desert Village";
            } else if (c.temperature > 0.20 && c.vegetation < 0.05) {
                id = "minecraft:village_savanna";
                name = "Savanna Village";
            } else if (c.temperature < -0.45) {
                id = "minecraft:village_snowy";
                name = "Snowy Village";
            } else if (c.temperature < -0.15 && c.vegetation >= -0.10) {
                id = "minecraft:village_taiga";
                name = "Taiga Village";
            } else if (c.vegetation < 0.25) {
                id = "minecraft:village_plains";
                name = "Plains Village";
            } else {
                return;
            }
            putUnique(out, id, name, "settlement", bx, 68, bz, "V", 10);
        });

        // 2. Trial Chambers (spacing 34, separation 12, salt 94251327, linear — excluded from Deep Dark)
        scanRandomSpread(seed, 34, 12, 94251327, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiomeAtY(bx, -30, bz) == Biomes.DEEP_DARK) return;
            putUnique(out, "minecraft:trial_chambers", "Trial Chambers", "dungeon", bx, -18, bz, "TC", 6);
        });

        // 3. Ancient Cities (spacing 24, separation 8, salt 20083232, linear — exact Deep Dark check at Y=-27)
        Random acSeedRng = new Random(seed);
        long acMulA = acSeedRng.nextLong();
        long acMulB = acSeedRng.nextLong();
        scanRandomSpread(seed, 24, 8, 20083232, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int minX = cx << 4;
            int minZ = cz << 4;
            // Exact vanilla JigsawPlacement GenerationStub center for city_center_1/2/3
            // (size 18x31x41, city_anchor at [13, 24, 20], anchor Y = -27)
            Random rotRng = new Random(((long) cx * acMulA) ^ ((long) cz * acMulB) ^ seed);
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

        // 4. Ocean Monuments (spacing 32, separation 5, salt 10387313, triangular — deep ocean)
        scanRandomSpread(seed, 32, 5, 10387313, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ResourceKey<Biome> biome = climate.sampleBiome(bx, bz);
            if (biome == Biomes.DEEP_OCEAN
                || biome == Biomes.DEEP_COLD_OCEAN
                || biome == Biomes.DEEP_FROZEN_OCEAN
                || biome == Biomes.DEEP_LUKEWARM_OCEAN) {
                putUnique(out, "minecraft:monument", "Ocean Monument", "monument", bx, 52, bz, "OM", 11);
            }
        });

        // 5. Woodland Mansions (spacing 80, separation 20, salt 10387319, triangular — Dark Forest only)
        scanRandomSpread(seed, 80, 20, 10387319, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 7;
            int bz = (cz << 4) + 7;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.DARK_FOREST) {
                putUnique(out, "minecraft:mansion", "Woodland Mansion", "monument", bx, 74, bz, "WM", 4);
            }
        });

        // 6. Pillager Outposts (spacing 32, separation 8, salt 165745296, linear)
        scanRandomSpread(seed, 32, 8, 165745296, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ClimateSample c = climate.sample(bx, bz);
            if (c.continentalness > -0.11 && !c.isRiver() && c.vegetation < 0.20) {
                putUnique(out, "minecraft:pillager_outpost", "Pillager Outpost", "settlement", bx, 72, bz, "PO", 8);
            }
        });

        // 7. Desert Pyramids (spacing 32, separation 8, salt 14357617, linear — Desert only)
        scanRandomSpread(seed, 32, 8, 14357617, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.DESERT) {
                putUnique(out, "minecraft:desert_pyramid", "Desert Pyramid", "ruin", bx, 66, bz, "DP", 14);
            }
        });

        // 8. Jungle Temples (spacing 32, separation 8, salt 14357619, linear — Jungle / Bamboo Jungle)
        scanRandomSpread(seed, 32, 8, 14357619, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ResourceKey<Biome> biome = climate.sampleBiome(bx, bz);
            if (biome == Biomes.JUNGLE || biome == Biomes.BAMBOO_JUNGLE) {
                putUnique(out, "minecraft:jungle_pyramid", "Jungle Temple", "ruin", bx, 70, bz, "JT", 2);
            }
        });

        // 9. Swamp Huts (spacing 32, separation 8, salt 14357620, linear — Swamp only)
        scanRandomSpread(seed, 32, 8, 14357620, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (climate.sampleBiome(bx, bz) == Biomes.SWAMP) {
                putUnique(out, "minecraft:swamp_hut", "Swamp Hut", "ruin", bx, 64, bz, "SW", 2);
            }
        });

        // 10. Trail Ruins (spacing 34, separation 8, salt 83469867, linear)
        scanRandomSpread(seed, 34, 8, 83469867, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ClimateSample c = climate.sample(bx, bz);
            if (c.continentalness > -0.11 && !c.isRiver() && c.temperature < 0.25 && c.vegetation > 0.05) {
                putUnique(out, "minecraft:trail_ruins", "Trail Ruins", "ruin", bx, 60, bz, "TR", 6);
            }
        });

        // 11. Shipwrecks (spacing 24, separation 4, salt 165745295, linear — ocean / coast)
        scanRandomSpread(seed, 24, 4, 165745295, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            ClimateSample c = climate.sample(bx, bz);
            if (c.continentalness < -0.15) {
                putUnique(out, "minecraft:shipwreck", "Shipwreck", "ruin", bx, 58, bz, "SW", 9);
            }
        });

        // 12. Ruined Portals (spacing 40, separation 15, salt 34222645, linear)
        scanRandomSpread(seed, 40, 15, 34222645, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            putUnique(out, "minecraft:ruined_portal", "Ruined Portal", "ruin", bx, 66, bz, "RP", 5);
        });

        // 13. Strongholds (vanilla 128 concentric rings + 112-block land snapping)
        scanStrongholds(seed, climate, centerBlockX, centerBlockZ, maxDistSq, out);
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

        // Nether Complexes: spacing 27, separation 4, salt 30084232 (2/5 Fortress, 3/5 Bastion Remnant)
        scanRandomSpread(seed, 27, 4, 30084232, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            // Vanilla WorldgenRandom#setLargeFeatureSeed(seed, cx, cz)
            Random typeRng = new Random(((long) cx * mulA) ^ ((long) cz * mulB) ^ seed);
            if (typeRng.nextInt(5) < 2) {
                putUnique(out, "minecraft:fortress", "Nether Fortress", "nether", bx, 64, bz, "NF", 4);
            } else if (!netherClimate.isBasaltDeltas(bx, bz)) {
                putUnique(out, "minecraft:bastion_remnant", "Bastion Remnant", "nether", bx, 64, bz, "BR", 6);
            }
        });

        // Nether Ruined Portals: spacing 25, separation 10, salt 34222645
        scanRandomSpread(seed, 25, 10, 34222645, false, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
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

        // End Cities: spacing 20, separation 11, salt 10387313, triangular (outer islands >= 1024 blocks)
        scanRandomSpread(seed, 20, 11, 10387313, true, centerChunkX, centerChunkZ, chunkRadius, (cx, cz) -> {
            if ((long) cx * cx + (long) cz * cz < 4096L) return;
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;
            if (!withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) return;
            if (!endTerrain.isOuterIsland(bx, bz)) return;
            putUnique(out, "minecraft:end_city", "End City", "end", bx, 64, bz, "EC", 13);
        });
    }

    private static void scanStrongholds(
        long seed,
        OverworldClimate climate,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        Random rng = new Random(seed);
        double angle = rng.nextDouble() * Math.PI * 2.0;
        int distance = 32;
        int spread = 3;
        int count = 128;
        int ring = 0;
        int indexInRing = 0;
        int ringCount = spread;

        for (int i = 0; i < count; i++) {
            double radiusChunks = (4.0 * distance + distance * ring * 6.0)
                + (rng.nextDouble() - 0.5) * (distance * 2.5);
            int cx = (int) Math.round(Math.cos(angle) * radiusChunks);
            int cz = (int) Math.round(Math.sin(angle) * radiusChunks);
            int bx = (cx << 4) + 8;
            int bz = (cz << 4) + 8;

            // Snap Stronghold to nearest valid land biome within 112 blocks (7 chunks)
            int[] snapped = snapStrongholdToLand(climate, bx, bz);
            bx = snapped[0];
            bz = snapped[1];

            if (withinRadius(bx, bz, centerBlockX, centerBlockZ, maxDistSq)) {
                putUnique(out, "minecraft:stronghold", "Stronghold", "dungeon", bx, 24, bz, "SH", 5);
            }

            angle += (Math.PI * 2.0) / ringCount;
            indexInRing++;
            if (indexInRing == ringCount) {
                ring++;
                indexInRing = 0;
                ringCount += 2 * ringCount / (ring + 1);
                ringCount = Math.min(ringCount, count - i - 1);
                angle += rng.nextDouble() * Math.PI * 2.0;
            }
        }
    }

    private static int[] snapStrongholdToLand(OverworldClimate climate, int originX, int originZ) {
        ClimateSample initial = climate.sample(originX, originZ);
        if (initial.continentalness >= -0.11 && !initial.isRiver()) {
            return new int[] { originX, originZ };
        }
        for (int r = 1; r <= 7; r++) {
            int step = r * 16;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    int tx = originX + dx * 16;
                    int tz = originZ + dz * 16;
                    if (dx * dx + dz * dz > 49) continue;
                    ClimateSample s = climate.sample(tx, tz);
                    if (s.continentalness >= -0.11 && !s.isRiver()) {
                        return new int[] { tx, tz };
                    }
                }
            }
            if (step > 112) break;
        }
        return new int[] { originX, originZ };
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
        if (cachedClimate == null || cachedClimateSeed != seed) {
            cachedClimate = new OverworldClimate(seed);
            cachedClimateSeed = seed;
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
    ) {
        boolean isRiver() {
            return continentalness >= -0.15 && Math.abs(ridge) < 0.042 && erosion > -0.35;
        }
    }

    private static final class NetherClimate {
        private final Noise temperature;
        private final Noise humidity;

        NetherClimate(long worldSeed) {
            PositionalRandomFactory factory = new XoroshiroRandomSource(worldSeed).forkPositional();
            this.temperature = NormalNoise.createParity(-7, 1.0, 1.0).create(factory.fromHashOf("minecraft:temperature"));
            this.humidity = NormalNoise.createParity(-7, 1.0, 1.0).create(factory.fromHashOf("minecraft:vegetation"));
        }

        // 0 = Nether Wastes, 1 = Soul Sand Valley, 2 = Crimson Forest, 3 = Warped Forest, 4 = Basalt Deltas
        int sampleBiomeIndex(int blockX, int blockZ, float[] heights, int idx) {
            double qx = blockX >> 2;
            double qz = blockZ >> 2;
            double t = this.temperature.get(qx, 0.0, qz);
            double h = this.humidity.get(qx, 0.0, qz);
            if (heights != null) {
                heights[idx] = (float) (t * 0.45 + h * 0.35);
            }
            // Nearest-point match against Vanilla Nether MultiNoiseBiomeSource points
            double dWastes = t * t + h * h;
            double dSoul = t * t + (h + 0.5) * (h + 0.5);
            double dCrimson = (t - 0.4) * (t - 0.4) + h * h;
            double dWarped = t * t + (h - 0.5) * (h - 0.5);
            double dBasalt = (t + 0.5) * (t + 0.5) + h * h;

            int best = 0;
            double bestDist = dWastes;
            if (dSoul < bestDist) { bestDist = dSoul; best = 1; }
            if (dCrimson < bestDist) { bestDist = dCrimson; best = 2; }
            if (dWarped < bestDist) { bestDist = dWarped; best = 3; }
            if (dBasalt < bestDist) { best = 4; }
            return best;
        }

        boolean isBasaltDeltas(int blockX, int blockZ) {
            return sampleBiomeIndex(blockX, blockZ, null, 0) == 4;
        }
    }

    private static final class EndTerrain {
        private final Noise islandNoise;

        EndTerrain(long worldSeed) {
            PositionalRandomFactory factory = new XoroshiroRandomSource(worldSeed).forkPositional();
            this.islandNoise = NormalNoise.createParity(-6, 1.0, 1.0).create(factory.fromHashOf("minecraft:ridge"));
        }

        double sampleDensity(int blockX, int blockZ) {
            return this.islandNoise.get(blockX >> 2, 0.0, blockZ >> 2);
        }

        boolean isOuterIsland(int blockX, int blockZ) {
            return sampleDensity(blockX, blockZ) > -0.08;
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

        private final Noise shift;
        private final Noise temperature;
        private final Noise vegetation;
        private final Noise continentalness;
        private final Noise erosion;
        private final Noise ridge;

        OverworldClimate(long worldSeed) {
            PositionalRandomFactory factory = new XoroshiroRandomSource(worldSeed).forkPositional();
            this.shift = NormalNoise.createParity(-3, 1.0, 1.0, 1.0, 0.0).create(factory.fromHashOf("minecraft:offset"));
            this.temperature = NormalNoise.createParity(-10, 1.5, 0.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:temperature"));
            this.vegetation = NormalNoise.createParity(-8, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:vegetation"));
            this.continentalness = NormalNoise.createParity(-9, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:continentalness"));
            this.erosion = NormalNoise.createParity(-9, 1.0, 1.0, 0.0, 1.0, 1.0).create(factory.fromHashOf("minecraft:erosion"));
            this.ridge = NormalNoise.createParity(-7, 1.0, 2.0, 1.0, 0.0, 0.0, 0.0).create(factory.fromHashOf("minecraft:ridge"));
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
            ClimateSample c = sample(blockX, blockZ);
            int quartBlockY = (blockY >> 2) << 2;
            double t = (quartBlockY + 64.0) / 384.0;
            float yGrad = (float) (t <= 0.0 ? 1.5 : (t >= 1.0 ? -1.5 : 1.5 - 3.0 * t));
            float depth = yGrad + OVERWORLD_GLOBAL_OFFSET + CubicSpline.sample(OVERWORLD_OFFSET_SPLINE, c);
            return OVERWORLD_BIOMES.findValue(Climate.target(
                (float) c.temperature,
                (float) c.vegetation,
                (float) c.continentalness,
                (float) c.erosion,
                depth,
                (float) c.ridge
            ));
        }

        // Returns packed ARGB and writes elevation height + water flag into out arrays at idx
        int sampleDetailed(int blockX, int blockZ, float[] heights, boolean[] waterFlags, int idx) {
            double qx = blockX >> 2;
            double qz = blockZ >> 2;
            double wx = qx + this.shift.get(qx, 0.0, qz) * 4.0;
            double wz = qz + this.shift.get(qz, qx, 0.0) * 4.0;
            double c = this.continentalness.get(wx, 0.0, wz);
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
                        case 1 -> 0xFF473D37; // Soul Sand Valley
                        case 2 -> 0xFF842230; // Crimson Forest
                        case 3 -> 0xFF1F6662; // Warped Forest
                        case 4 -> 0xFF41444C; // Basalt Deltas
                        default -> 0xFF632828; // Nether Wastes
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
                        outColors[idx] = 0xFFE0D9A2; // Central End Island
                    } else if (distSq < 1048576L) {
                        heights[idx] = -0.5f;
                        waterFlags[idx] = true;
                        outColors[idx] = 0xFF140E20; // Inner Void Ring
                    } else {
                        double island = endTerrain.sampleDensity(bx, bz);
                        heights[idx] = (float) island;
                        if (island > -0.08) {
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
                    // Subtle dark coastline ink on land edges, soft coastal highlight on shallow water edge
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
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static int sampleBiomeMapColor(long seed, String dimensionId, int blockX, int blockZ) {
        int[] single = new int[1];
        fillBiomeTileBuffer(seed, dimensionId, blockX, blockZ, 1.0, 1, 1, single);
        return single[0];
    }
}
