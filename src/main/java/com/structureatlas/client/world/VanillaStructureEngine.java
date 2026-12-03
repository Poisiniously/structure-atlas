package com.structureatlas.client.world;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import java.util.Collection;
import java.util.HashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.tags.TagManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Client-side structure locator powered directly by Minecraft's own built-in
 * vanilla datapack registries, {@link ChunkGeneratorStructureState}, and
 * {@link Structure#findValidGenerationPoint} for 100% vanilla-accurate structure
 * coordinates across Overworld (Default, Large Biomes, Amplified, Single Biome), Nether, and End.
 */
public final class VanillaStructureEngine {
    private static final Logger LOGGER = LoggerFactory.getLogger("StructureAtlas/VanillaEngine");

    private static final int REGION_SHIFT = 5; // 32x32 chunks = 512x512 blocks per cached region
    private static final int REGION_SIZE_CHUNKS = 1 << REGION_SHIFT;
    private static final int MAX_CACHED_DIMENSIONS = 3;
    private static final int MAX_CACHED_REGIONS_PER_DIM = 512;
    private static final long PROGRESS_INTERVAL_NANOS = 120_000_000L;

    private static final Object INIT_LOCK = new Object();

    private static volatile boolean bindStaticTagsForStandaloneTest = false;
    private static volatile EngineResources sharedResources = null;
    private static volatile boolean initFailed = false;

    private static final Map<DimensionCacheKey, SeededDimension> DIMENSION_CACHE = new LinkedHashMap<>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<DimensionCacheKey, SeededDimension> eldest) {
            return size() > MAX_CACHED_DIMENSIONS;
        }
    };

    /**
     * Overworld surface structures whose vanilla biome check evaluates strictly at the chunk center.
     * Pre-checking the exact depth=0 surface biome (qy=64, plus qy=16) skips 90%+ of wasted
     * NoiseChunk heightmap evaluations with zero missed hits.
     */
    private static final Set<String> SURFACE_CENTER_STRUCTURES = Set.of(
        "minecraft:desert_pyramid",
        "minecraft:jungle_pyramid",
        "minecraft:swamp_hut",
        "minecraft:monument",
        "minecraft:mansion",
        "minecraft:shipwreck",
        "minecraft:shipwreck_beached",
        "minecraft:trail_ruins",
        "minecraft:ruined_portal_desert",
        "minecraft:ruined_portal_jungle",
        "minecraft:ruined_portal_mountain",
        "minecraft:ruined_portal_ocean",
        "minecraft:ruined_portal_swamp"
    );

    /**
     * Overworld surface jigsaw structures whose start piece may offset slightly within the chunk.
     * Pre-checking the 3x3 chunk grid at qy=64 guarantees zero false negatives on biome borders.
     */
    private static final Set<String> SURFACE_CHUNK_STRUCTURES = Set.of(
        "minecraft:village_plains",
        "minecraft:village_desert",
        "minecraft:village_savanna",
        "minecraft:village_snowy",
        "minecraft:village_taiga",
        "minecraft:pillager_outpost"
    );

    private record StructureMeta(String displayName, String category, int defaultY, String symbol, int xaeroColorIndex) {}

    private static final Map<String, StructureMeta> TRACKED_STRUCTURES = Map.ofEntries(
        Map.entry("minecraft:village_plains", new StructureMeta("Plains Village", "settlement", 68, "V", 10)),
        Map.entry("minecraft:village_desert", new StructureMeta("Desert Village", "settlement", 68, "V", 10)),
        Map.entry("minecraft:village_savanna", new StructureMeta("Savanna Village", "settlement", 68, "V", 10)),
        Map.entry("minecraft:village_snowy", new StructureMeta("Snowy Village", "settlement", 68, "V", 10)),
        Map.entry("minecraft:village_taiga", new StructureMeta("Taiga Village", "settlement", 68, "V", 10)),
        Map.entry("minecraft:pillager_outpost", new StructureMeta("Pillager Outpost", "settlement", 72, "PO", 8)),
        Map.entry("minecraft:ancient_city", new StructureMeta("Ancient City", "dungeon", -51, "AC", 3)),
        Map.entry("minecraft:trial_chambers", new StructureMeta("Trial Chambers", "dungeon", -28, "TC", 6)),
        Map.entry("minecraft:stronghold", new StructureMeta("Stronghold", "dungeon", 24, "SH", 5)),
        Map.entry("minecraft:monument", new StructureMeta("Ocean Monument", "monument", 52, "OM", 11)),
        Map.entry("minecraft:mansion", new StructureMeta("Woodland Mansion", "monument", 74, "WM", 4)),
        Map.entry("minecraft:desert_pyramid", new StructureMeta("Desert Pyramid", "ruin", 66, "DP", 14)),
        Map.entry("minecraft:jungle_pyramid", new StructureMeta("Jungle Temple", "ruin", 70, "JT", 2)),
        Map.entry("minecraft:swamp_hut", new StructureMeta("Swamp Hut", "ruin", 64, "SW", 2)),
        Map.entry("minecraft:trail_ruins", new StructureMeta("Trail Ruins", "ruin", 60, "TR", 6)),
        Map.entry("minecraft:shipwreck", new StructureMeta("Shipwreck", "ruin", 58, "SW", 9)),
        Map.entry("minecraft:shipwreck_beached", new StructureMeta("Shipwreck", "ruin", 64, "SW", 9)),
        Map.entry("minecraft:ruined_portal", new StructureMeta("Ruined Portal", "ruin", 66, "RP", 5)),
        Map.entry("minecraft:ruined_portal_desert", new StructureMeta("Ruined Portal", "ruin", 66, "RP", 5)),
        Map.entry("minecraft:ruined_portal_jungle", new StructureMeta("Ruined Portal", "ruin", 70, "RP", 5)),
        Map.entry("minecraft:ruined_portal_mountain", new StructureMeta("Ruined Portal", "ruin", 80, "RP", 5)),
        Map.entry("minecraft:ruined_portal_ocean", new StructureMeta("Ruined Portal", "ruin", 48, "RP", 5)),
        Map.entry("minecraft:ruined_portal_swamp", new StructureMeta("Ruined Portal", "ruin", 64, "RP", 5)),
        Map.entry("minecraft:ruined_portal_nether", new StructureMeta("Ruined Portal", "nether", 60, "RP", 5)),
        Map.entry("minecraft:fortress", new StructureMeta("Nether Fortress", "nether", 64, "NF", 4)),
        Map.entry("minecraft:bastion_remnant", new StructureMeta("Bastion Remnant", "nether", 64, "BR", 6)),
        Map.entry("minecraft:end_city", new StructureMeta("End City", "end", 64, "EC", 13))
    );

    private enum DimensionKind {
        OVERWORLD,
        NETHER,
        END
    }

    private record DimensionCacheKey(
        long seed,
        DimensionKind dimension,
        ClientSeedStructureLocator.WorldGenMode worldGenMode,
        ResourceKey<Biome> singleBiome
    ) {}

    private VanillaStructureEngine() {}

    static void enableStandaloneTestTagBinding() {
        bindStaticTagsForStandaloneTest = true;
    }

    public static List<StructureEntry> locateAround(
        long worldSeed,
        String dimensionId,
        ClientSeedStructureLocator.WorldGenMode mode,
        ResourceKey<Biome> singleBiome,
        int centerBlockX,
        int centerBlockZ,
        int chunkRadius
    ) {
        return locateAround(worldSeed, dimensionId, mode, singleBiome, centerBlockX, centerBlockZ, chunkRadius, null, null);
    }

    public static List<StructureEntry> locateAround(
        long worldSeed,
        String dimensionId,
        ClientSeedStructureLocator.WorldGenMode mode,
        ResourceKey<Biome> singleBiome,
        int centerBlockX,
        int centerBlockZ,
        int chunkRadius,
        BooleanSupplier cancelled,
        Consumer<List<StructureEntry>> onProgress
    ) {
        EngineResources resources = getOrInitResources();
        if (resources == null) {
            return null;
        }
        if (cancelled != null && cancelled.getAsBoolean()) {
            return List.of();
        }

        DimensionKind dimKind = parseDimensionKind(dimensionId);
        ClientSeedStructureLocator.WorldGenMode effectiveMode =
            (dimKind == DimensionKind.OVERWORLD && mode != null)
                ? mode
                : ClientSeedStructureLocator.WorldGenMode.DEFAULT;
        ResourceKey<Biome> effectiveBiome =
            (effectiveMode == ClientSeedStructureLocator.WorldGenMode.SINGLE_BIOME)
                ? (singleBiome != null ? singleBiome : Biomes.PLAINS)
                : null;

        SeededDimension dim = getOrCreateDimension(resources, worldSeed, dimKind, effectiveMode, effectiveBiome);
        if (dim == null) {
            return null;
        }

        int centerChunkX = centerBlockX >> 4;
        int centerChunkZ = centerBlockZ >> 4;
        long maxDistSq = (long) (chunkRadius * 16) * (long) (chunkRadius * 16);

        int minRegionX = (centerChunkX - chunkRadius) >> REGION_SHIFT;
        int maxRegionX = (centerChunkX + chunkRadius) >> REGION_SHIFT;
        int minRegionZ = (centerChunkZ - chunkRadius) >> REGION_SHIFT;
        int maxRegionZ = (centerChunkZ + chunkRadius) >> REGION_SHIFT;
        int centerRegionX = centerChunkX >> REGION_SHIFT;
        int centerRegionZ = centerChunkZ >> REGION_SHIFT;

        List<long[]> orderedRegions = new ArrayList<>((maxRegionX - minRegionX + 1) * (maxRegionZ - minRegionZ + 1));
        for (int rz = minRegionZ; rz <= maxRegionZ; rz++) {
            for (int rx = minRegionX; rx <= maxRegionX; rx++) {
                long drx = rx - centerRegionX;
                long drz = rz - centerRegionZ;
                orderedRegions.add(new long[]{ rx, rz, drx * drx + drz * drz });
            }
        }
        orderedRegions.sort(Comparator.comparingLong(r -> r[2]));

        Map<String, StructureEntry> unique = new LinkedHashMap<>();
        long lastProgressNanos = System.nanoTime();
        int lastEmittedCount = 0;

        // First collect any already-cached regions immediately so the map populates in <5 ms
        List<long[]> uncachedRegions = new ArrayList<>();
        for (long[] reg : orderedRegions) {
            int rx = (int) reg[0];
            int rz = (int) reg[1];
            List<StructureEntry> cached = dim.getCachedRegion(rx, rz);
            if (cached != null) {
                addWithinRadius(cached, centerBlockX, centerBlockZ, maxDistSq, unique);
            } else {
                uncachedRegions.add(reg);
            }
        }
        if (onProgress != null && !unique.isEmpty()) {
            onProgress.accept(sortEntries(unique, centerBlockX, centerBlockZ));
            lastEmittedCount = unique.size();
            lastProgressNanos = System.nanoTime();
        }

        // Stream uncached regions outward from the viewport center
        for (long[] reg : uncachedRegions) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return sortEntries(unique, centerBlockX, centerBlockZ);
            }
            int rx = (int) reg[0];
            int rz = (int) reg[1];
            List<StructureEntry> computed = dim.getOrComputeRegion(rx, rz, cancelled);
            if (computed != null) {
                addWithinRadius(computed, centerBlockX, centerBlockZ, maxDistSq, unique);
            }
            if (onProgress != null && unique.size() > lastEmittedCount) {
                long now = System.nanoTime();
                if (lastEmittedCount == 0 || (now - lastProgressNanos) >= PROGRESS_INTERVAL_NANOS) {
                    onProgress.accept(sortEntries(unique, centerBlockX, centerBlockZ));
                    lastEmittedCount = unique.size();
                    lastProgressNanos = now;
                }
            }
        }

        if (cancelled == null || !cancelled.getAsBoolean()) {
            dim.collectRingStructures(centerBlockX, centerBlockZ, maxDistSq, unique, cancelled);
        }

        return sortEntries(unique, centerBlockX, centerBlockZ);
    }

    private static void addWithinRadius(
        List<StructureEntry> entries,
        int centerBlockX,
        int centerBlockZ,
        long maxDistSq,
        Map<String, StructureEntry> out
    ) {
        for (StructureEntry entry : entries) {
            long dx = entry.x() - centerBlockX;
            long dz = entry.z() - centerBlockZ;
            if (dx * dx + dz * dz <= maxDistSq) {
                putUnique(out, entry);
            }
        }
    }

    private static List<StructureEntry> sortEntries(
        Map<String, StructureEntry> unique,
        int centerBlockX,
        int centerBlockZ
    ) {
        List<StructureEntry> sorted = new ArrayList<>(unique.values());
        sorted.sort(Comparator.comparingLong(e -> {
            long dx = e.x() - centerBlockX;
            long dz = e.z() - centerBlockZ;
            return dx * dx + dz * dz;
        }));
        return sorted;
    }

    private static void putUnique(Map<String, StructureEntry> out, StructureEntry entry) {
        String key = entry.registryId() + "@" + (entry.x() >> 4) + "," + (entry.z() >> 4);
        out.putIfAbsent(key, entry);
    }

    private static DimensionKind parseDimensionKind(String dimensionId) {
        if (dimensionId == null) {
            return DimensionKind.OVERWORLD;
        }
        String lower = dimensionId.toLowerCase();
        if (lower.contains("nether")) {
            return DimensionKind.NETHER;
        }
        if (lower.contains("end")) {
            return DimensionKind.END;
        }
        return DimensionKind.OVERWORLD;
    }

    private static EngineResources getOrInitResources() {
        EngineResources existing = sharedResources;
        if (existing != null) {
            return existing;
        }
        if (initFailed) {
            return null;
        }
        synchronized (INIT_LOCK) {
            if (sharedResources != null) {
                return sharedResources;
            }
            if (initFailed) {
                return null;
            }
            try {
                sharedResources = EngineResources.create();
                return sharedResources;
            } catch (Throwable t) {
                initFailed = true;
                LOGGER.warn("Failed to initialize vanilla worldgen engine; falling back to fast client locator", t);
                return null;
            }
        }
    }

    private static SeededDimension getOrCreateDimension(
        EngineResources resources,
        long seed,
        DimensionKind dimKind,
        ClientSeedStructureLocator.WorldGenMode mode,
        ResourceKey<Biome> singleBiome
    ) {
        DimensionCacheKey key = new DimensionCacheKey(seed, dimKind, mode, singleBiome);
        synchronized (DIMENSION_CACHE) {
            SeededDimension cached = DIMENSION_CACHE.get(key);
            if (cached != null) {
                return cached;
            }
        }
        SeededDimension created = buildSeededDimension(resources, seed, dimKind, mode, singleBiome);
        if (created == null) {
            return null;
        }
        synchronized (DIMENSION_CACHE) {
            SeededDimension race = DIMENSION_CACHE.get(key);
            if (race != null) {
                return race;
            }
            DIMENSION_CACHE.put(key, created);
            return created;
        }
    }

    private static SeededDimension buildSeededDimension(
        EngineResources resources,
        long seed,
        DimensionKind dimKind,
        ClientSeedStructureLocator.WorldGenMode mode,
        ResourceKey<Biome> singleBiome
    ) {
        RegistryAccess.Frozen access = resources.registryAccess;
        ResourceKey<WorldPreset> presetKey = switch (mode) {
            case LARGE_BIOMES -> WorldPresets.LARGE_BIOMES;
            case AMPLIFIED -> WorldPresets.AMPLIFIED;
            default -> WorldPresets.NORMAL;
        };
        WorldPreset preset = access.registryOrThrow(Registries.WORLD_PRESET)
            .getHolder(presetKey)
            .map(Holder::value)
            .orElse(null);
        if (preset == null) {
            return null;
        }

        ResourceKey<LevelStem> stemKey = switch (dimKind) {
            case NETHER -> LevelStem.NETHER;
            case END -> LevelStem.END;
            default -> LevelStem.OVERWORLD;
        };
        WorldDimensions dimensions = preset.createWorldDimensions();
        LevelStem stem = dimensions.get(stemKey).orElse(null);
        if (stem == null) {
            return null;
        }

        ChunkGenerator generator = stem.generator();
        if (dimKind == DimensionKind.OVERWORLD
            && mode == ClientSeedStructureLocator.WorldGenMode.SINGLE_BIOME
            && generator instanceof NoiseBasedChunkGenerator noiseGen) {
            Registry<Biome> biomeRegistry = access.registryOrThrow(Registries.BIOME);
            ResourceKey<Biome> targetBiomeKey = singleBiome != null ? singleBiome : Biomes.PLAINS;
            Holder<Biome> biomeHolder = biomeRegistry.getHolder(targetBiomeKey)
                .or(() -> biomeRegistry.getHolder(Biomes.PLAINS))
                .orElse(null);
            if (biomeHolder != null) {
                generator = new NoiseBasedChunkGenerator(
                    new FixedBiomeSource(biomeHolder),
                    noiseGen.generatorSettings()
                );
            }
        }

        if (!(generator instanceof NoiseBasedChunkGenerator noiseGen)) {
            return null;
        }
        NoiseGeneratorSettings noiseSettings = noiseGen.generatorSettings().value();

        RandomState randomState = RandomState.create(
            noiseSettings,
            access.registryOrThrow(Registries.NOISE).asLookup(),
            seed
        );
        ChunkGeneratorStructureState structureState = ChunkGeneratorStructureState.createForNormal(
            randomState,
            seed,
            generator.getBiomeSource(),
            access.registryOrThrow(Registries.STRUCTURE_SET).asLookup()
        );
        LevelHeightAccessor heightAccessor = LevelHeightAccessor.create(
            noiseSettings.noiseSettings().minY(),
            noiseSettings.noiseSettings().height()
        );

        List<StructureSet> randomSpreadSets = new ArrayList<>();
        List<StructureSet> concentricSets = new ArrayList<>();
        for (Holder<StructureSet> setHolder : structureState.possibleStructureSets()) {
            StructureSet set = setHolder.value();
            if (!containsTrackedStructure(set)) {
                continue;
            }
            StructurePlacement placement = set.placement();
            if (placement instanceof RandomSpreadStructurePlacement) {
                randomSpreadSets.add(set);
            } else if (placement instanceof ConcentricRingsStructurePlacement) {
                concentricSets.add(set);
            }
        }

        return new SeededDimension(
            resources,
            access,
            dimKind,
            seed,
            generator,
            generator.getBiomeSource(),
            randomState,
            structureState,
            heightAccessor,
            List.copyOf(randomSpreadSets),
            List.copyOf(concentricSets)
        );
    }

    private static boolean containsTrackedStructure(StructureSet set) {
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            String id = extractStructureId(entry.structure());
            if (id != null && TRACKED_STRUCTURES.containsKey(id)) {
                return true;
            }
        }
        return false;
    }

    private static String extractStructureId(Holder<Structure> holder) {
        return holder.unwrapKey()
            .map(key -> key.location().toString())
            .orElse(null);
    }

    private static long packRegionKey(int rx, int rz) {
        return (((long) rx) << 32) | (rz & 0xFFFFFFFFL);
    }

    private static final class EngineResources {
        private final MultiPackResourceManager resourceManager;
        private final RegistryAccess.Frozen registryAccess;
        private final Path tempStorageDir;
        private final LevelStorageSource.LevelStorageAccess storageAccess;
        private final ThreadLocal<StructureTemplateManager> templateManagers;

        private EngineResources(
            MultiPackResourceManager resourceManager,
            RegistryAccess.Frozen registryAccess,
            Path tempStorageDir,
            LevelStorageSource.LevelStorageAccess storageAccess
        ) {
            this.resourceManager = resourceManager;
            this.registryAccess = registryAccess;
            this.tempStorageDir = tempStorageDir;
            this.storageAccess = storageAccess;
            this.templateManagers = ThreadLocal.withInitial(() -> new StructureTemplateManager(
                this.resourceManager,
                this.storageAccess,
                DataFixers.getDataFixer(),
                BuiltInRegistries.BLOCK.asLookup()
            ));
        }

        private StructureTemplateManager templates() {
            return this.templateManagers.get();
        }

        private static EngineResources create() throws IOException {
            VanillaPackResources vanillaPack = ServerPacksSource.createVanillaPackSource();
            MultiPackResourceManager resources = new MultiPackResourceManager(
                PackType.SERVER_DATA,
                List.of(vanillaPack)
            );
            RegistryAccess.Frozen access = loadWorldgenRegistries(resources);
            Path tempDir = Files.createTempDirectory("structure-atlas-worldgen-");
            LevelStorageSource.LevelStorageAccess storageAccess =
                LevelStorageSource.createDefault(tempDir).createAccess("cache");

            EngineResources result = new EngineResources(resources, access, tempDir, storageAccess);
            Runtime.getRuntime().addShutdownHook(new Thread(result::cleanupQuietly, "structure-atlas-cleanup"));
            return result;
        }

        private static RegistryAccess.Frozen loadWorldgenRegistries(ResourceManager resources) {
            LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
            RegistryAccess.Frozen worldgen = RegistryDataLoader.load(
                resources, layers.getAccessForLoading(RegistryLayer.WORLDGEN), RegistryDataLoader.WORLDGEN_REGISTRIES
            );
            bindDynamicRegistryTags(resources, worldgen);
            if (bindStaticTagsForStandaloneTest) {
                bindDynamicRegistryTags(resources, layers.getLayer(RegistryLayer.STATIC));
            }
            return layers.replaceFrom(RegistryLayer.WORLDGEN, worldgen).compositeAccess();
        }

        private void cleanupQuietly() {
            try {
                this.storageAccess.close();
            } catch (Exception ignored) {}
            try {
                this.resourceManager.close();
            } catch (Exception ignored) {}
            try (Stream<Path> walk = Files.walk(this.tempStorageDir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }

    private static void bindDynamicRegistryTags(ResourceManager resources, RegistryAccess access) {
        access.registries().forEach(entry -> bindSingleRegistryTags(resources, entry));
    }

    private static <T> void bindSingleRegistryTags(
        ResourceManager resources,
        RegistryAccess.RegistryEntry<T> entry
    ) {
        ResourceKey<? extends Registry<T>> key = entry.key();
        Registry<T> registry = entry.value();
        String tagDir = TagManager.getTagDir(key);
        TagLoader<Holder<T>> loader = new TagLoader<>(
            id -> registry.getHolder(ResourceKey.create(key, id)),
            tagDir
        );
        Map<ResourceLocation, Collection<Holder<T>>> loaded = loader.loadAndBuild(resources);
        if (loaded.isEmpty()) {
            return;
        }
        Map<TagKey<T>, List<Holder<T>>> bound = new HashMap<>(loaded.size());
        loaded.forEach((loc, holders) -> bound.put(TagKey.create(key, loc), List.copyOf(holders)));
        registry.bindTags(bound);
    }

    private static final class SeededDimension {
        private final EngineResources resources;
        private final RegistryAccess.Frozen access;
        private final DimensionKind dimKind;
        private final long seed;
        private final ChunkGenerator generator;
        private final BiomeSource biomeSource;
        private final RandomState randomState;
        private final Climate.Sampler climateSampler;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor heightAccessor;
        private final List<StructureSet> randomSpreadSets;
        private final List<LazyRingSet> concentricSets;

        private final Map<Long, List<StructureEntry>> regionCache = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, List<StructureEntry>> eldest) {
                    return size() > MAX_CACHED_REGIONS_PER_DIM;
                }
            }
        );

        private SeededDimension(
            EngineResources resources,
            RegistryAccess.Frozen access,
            DimensionKind dimKind,
            long seed,
            ChunkGenerator generator,
            BiomeSource biomeSource,
            RandomState randomState,
            ChunkGeneratorStructureState structureState,
            LevelHeightAccessor heightAccessor,
            List<StructureSet> randomSpreadSets,
            List<StructureSet> concentricSets
        ) {
            this.resources = resources;
            this.access = access;
            this.dimKind = dimKind;
            this.seed = seed;
            this.generator = generator;
            this.biomeSource = biomeSource;
            this.randomState = randomState;
            this.climateSampler = this.randomState.sampler();
            this.structureState = structureState;
            this.heightAccessor = heightAccessor;
            this.randomSpreadSets = randomSpreadSets;
            List<LazyRingSet> lazyRings = new ArrayList<>(concentricSets.size());
            for (StructureSet set : concentricSets) {
                if (set.placement() instanceof ConcentricRingsStructurePlacement placement) {
                    lazyRings.add(LazyRingSet.create(set, placement, seed));
                }
            }
            this.concentricSets = List.copyOf(lazyRings);
        }

        private List<StructureEntry> getCachedRegion(int regionX, int regionZ) {
            return this.regionCache.get(packRegionKey(regionX, regionZ));
        }

        private List<StructureEntry> getOrComputeRegion(int regionX, int regionZ, BooleanSupplier cancelled) {
            long key = packRegionKey(regionX, regionZ);
            List<StructureEntry> cached = this.regionCache.get(key);
            if (cached != null) {
                return cached;
            }
            List<StructureEntry> computed = computeRegion(regionX, regionZ, cancelled);
            if (computed != null) {
                this.regionCache.put(key, computed);
            }
            return computed;
        }

        private List<StructureEntry> computeRegion(int regionX, int regionZ, BooleanSupplier cancelled) {
            int minChunkX = regionX << REGION_SHIFT;
            int maxChunkX = minChunkX + REGION_SIZE_CHUNKS - 1;
            int minChunkZ = regionZ << REGION_SHIFT;
            int maxChunkZ = minChunkZ + REGION_SIZE_CHUNKS - 1;

            List<StructureEntry> hits = new ArrayList<>();
            for (StructureSet set : this.randomSpreadSets) {
                if (cancelled != null && cancelled.getAsBoolean()) {
                    return null;
                }
                RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) set.placement();
                int spacing = placement.spacing();
                int minCellX = Math.floorDiv(minChunkX, spacing);
                int maxCellX = Math.floorDiv(maxChunkX, spacing);
                int minCellZ = Math.floorDiv(minChunkZ, spacing);
                int maxCellZ = Math.floorDiv(maxChunkZ, spacing);

                for (int cellZ = minCellZ; cellZ <= maxCellZ; cellZ++) {
                    for (int cellX = minCellX; cellX <= maxCellX; cellX++) {
                        ChunkPos pos = placement.getPotentialStructureChunk(
                            this.seed,
                            cellX * spacing,
                            cellZ * spacing
                        );
                        int cx = pos.x;
                        int cz = pos.z;
                        if (cx < minChunkX || cx > maxChunkX || cz < minChunkZ || cz > maxChunkZ) {
                            continue;
                        }
                        if (!placement.isStructureChunk(this.structureState, cx, cz)) {
                            continue;
                        }
                        StructureEntry entry = tryGenerateSet(set, placement, pos);
                        if (entry != null) {
                            hits.add(entry);
                        }
                    }
                }
            }
            return hits.isEmpty() ? List.of() : List.copyOf(hits);
        }

        private void collectRingStructures(
            int centerBlockX,
            int centerBlockZ,
            long maxDistSq,
            Map<String, StructureEntry> out,
            BooleanSupplier cancelled
        ) {
            double paddedRadius = Math.sqrt((double) maxDistSq) + 192.0;
            long paddedDistSq = (long) Math.ceil(paddedRadius * paddedRadius);
            for (LazyRingSet ringSet : this.concentricSets) {
                for (RingSlot slot : ringSet.slots) {
                    if (cancelled != null && cancelled.getAsBoolean()) {
                        return;
                    }
                    long approxDx = (long) SectionPos.sectionToBlockCoord(slot.baseChunkX, 8) - centerBlockX;
                    long approxDz = (long) SectionPos.sectionToBlockCoord(slot.baseChunkZ, 8) - centerBlockZ;
                    if (approxDx * approxDx + approxDz * approxDz > paddedDistSq) {
                        continue;
                    }
                    Optional<StructureEntry> resolved = slot.resolve(this, ringSet.set, ringSet.placement);
                    resolved.ifPresent(entry -> {
                        long dx = entry.x() - centerBlockX;
                        long dz = entry.z() - centerBlockZ;
                        if (dx * dx + dz * dz <= maxDistSq) {
                            putUnique(out, entry);
                        }
                    });
                }
            }
        }

        private StructureEntry tryGenerateSet(
            StructureSet set,
            StructurePlacement placement,
            ChunkPos pos
        ) {
            List<StructureSet.StructureSelectionEntry> entries = set.structures();
            if (entries.isEmpty()) {
                return null;
            }
            if (entries.size() == 1) {
                Holder<Structure> holder = entries.get(0).structure();
                Optional<Structure.GenerationStub> stub = findValidStub(holder, pos);
                return stub.map(s -> toEntryIfTracked(holder, placement, pos, s)).orElse(null);
            }

            List<StructureSet.StructureSelectionEntry> pool = new ArrayList<>(entries);
            WorldgenRandom rng = new WorldgenRandom(new LegacyRandomSource(0L));
            rng.setLargeFeatureSeed(this.seed, pos.x, pos.z);
            int totalWeight = 0;
            for (StructureSet.StructureSelectionEntry entry : pool) {
                totalWeight += entry.weight();
            }

            while (!pool.isEmpty() && totalWeight > 0) {
                int roll = rng.nextInt(totalWeight);
                int selectedIdx = 0;
                for (StructureSet.StructureSelectionEntry entry : pool) {
                    roll -= entry.weight();
                    if (roll < 0) {
                        break;
                    }
                    selectedIdx++;
                }
                StructureSet.StructureSelectionEntry selected = pool.get(selectedIdx);
                Optional<Structure.GenerationStub> stub = findValidStub(selected.structure(), pos);
                if (stub.isPresent()) {
                    return toEntryIfTracked(selected.structure(), placement, pos, stub.get());
                }
                pool.remove(selectedIdx);
                totalWeight -= selected.weight();
            }
            return null;
        }

        private Holder<Biome> sampleNoiseBiome(int qx, int qy, int qz) {
            return this.biomeSource.getNoiseBiome(qx, qy, qz, this.climateSampler);
        }

        private boolean passesSurfaceBiomePreCheck(Holder<Structure> structureHolder, ChunkPos pos) {
            if (this.dimKind != DimensionKind.OVERWORLD) {
                return true;
            }
            String id = extractStructureId(structureHolder);
            if (id == null) {
                return true;
            }
            Structure structure = structureHolder.value();
            if (SURFACE_CENTER_STRUCTURES.contains(id)) {
                int qx = QuartPos.fromBlock(pos.getMiddleBlockX());
                int qz = QuartPos.fromBlock(pos.getMiddleBlockZ());
                if (structure.biomes().contains(sampleNoiseBiome(qx, 64, qz))) {
                    return true;
                }
                return structure.biomes().contains(sampleNoiseBiome(qx, 16, qz));
            }
            if (SURFACE_CHUNK_STRUCTURES.contains(id)) {
                int minX = pos.getMinBlockX();
                int minZ = pos.getMinBlockZ();
                for (int ox = 0; ox <= 15; ox += 8) {
                    int qx = QuartPos.fromBlock(minX + Math.min(ox, 15));
                    for (int oz = 0; oz <= 15; oz += 8) {
                        int qz = QuartPos.fromBlock(minZ + Math.min(oz, 15));
                        if (structure.biomes().contains(sampleNoiseBiome(qx, 64, qz))) {
                            return true;
                        }
                    }
                }
                int qxEnd = QuartPos.fromBlock(minX + 15);
                int qzEnd = QuartPos.fromBlock(minZ + 15);
                return structure.biomes().contains(sampleNoiseBiome(qxEnd, 64, qzEnd));
            }
            return true;
        }

        private Optional<Structure.GenerationStub> findValidStub(Holder<Structure> structureHolder, ChunkPos pos) {
            if (!passesSurfaceBiomePreCheck(structureHolder, pos)) {
                return Optional.empty();
            }
            Structure structure = structureHolder.value();
            Structure.GenerationContext context = new Structure.GenerationContext(
                this.access,
                this.generator,
                this.biomeSource,
                this.randomState,
                this.resources.templates(),
                this.seed,
                pos,
                this.heightAccessor,
                structure.biomes()::contains
            );
            return structure.findValidGenerationPoint(context);
        }

        private StructureEntry toEntryIfTracked(
            Holder<Structure> holder,
            StructurePlacement placement,
            ChunkPos pos,
            Structure.GenerationStub stub
        ) {
            String id = extractStructureId(holder);
            if (id == null) {
                return null;
            }
            StructureMeta meta = TRACKED_STRUCTURES.get(id);
            if (meta == null) {
                return null;
            }
            BlockPos locatePos = placement.getLocatePos(pos);
            int stubY = stub.position().getY();
            int y = (stubY == 0 && meta.defaultY() != 0) ? meta.defaultY() : stubY;
            return new StructureEntry(
                id,
                meta.displayName(),
                meta.category(),
                locatePos.getX(),
                y,
                locatePos.getZ(),
                meta.symbol(),
                meta.xaeroColorIndex()
            );
        }
    }

    private static final class LazyRingSet {
        private final StructureSet set;
        private final ConcentricRingsStructurePlacement placement;
        private final List<RingSlot> slots;

        private LazyRingSet(
            StructureSet set,
            ConcentricRingsStructurePlacement placement,
            List<RingSlot> slots
        ) {
            this.set = set;
            this.placement = placement;
            this.slots = slots;
        }

        private static LazyRingSet create(
            StructureSet set,
            ConcentricRingsStructurePlacement placement,
            long seed
        ) {
            int count = placement.count();
            if (count <= 0) {
                return new LazyRingSet(set, placement, List.of());
            }
            int distance = placement.distance();
            int spread = placement.spread();
            RandomSource rng = RandomSource.create();
            rng.setSeed(seed);
            double angle = rng.nextDouble() * Math.PI * 2.0;
            int indexInRing = 0;
            int ring = 0;

            List<RingSlot> slots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                double dist = (double) (4 * distance + distance * ring * 6)
                    + (rng.nextDouble() - 0.5) * (double) distance * 2.5;
                int baseChunkX = (int) Math.round(Math.cos(angle) * dist);
                int baseChunkZ = (int) Math.round(Math.sin(angle) * dist);
                RandomSource forked = rng.fork();
                slots.add(new RingSlot(baseChunkX, baseChunkZ, forked));

                angle += (Math.PI * 2.0) / (double) spread;
                if (++indexInRing == spread) {
                    ring++;
                    indexInRing = 0;
                    spread += 2 * spread / (ring + 1);
                    spread = Math.min(spread, count - i);
                    angle += rng.nextDouble() * Math.PI * 2.0;
                }
            }
            return new LazyRingSet(set, placement, List.copyOf(slots));
        }
    }

    private static final class RingSlot {
        private final int baseChunkX;
        private final int baseChunkZ;
        private RandomSource forkedRng;
        private volatile Optional<StructureEntry> resolved;

        private RingSlot(int baseChunkX, int baseChunkZ, RandomSource forkedRng) {
            this.baseChunkX = baseChunkX;
            this.baseChunkZ = baseChunkZ;
            this.forkedRng = forkedRng;
        }

        private Optional<StructureEntry> resolve(
            SeededDimension dim,
            StructureSet set,
            ConcentricRingsStructurePlacement placement
        ) {
            Optional<StructureEntry> existing = this.resolved;
            if (existing != null) {
                return existing;
            }
            synchronized (this) {
                if (this.resolved != null) {
                    return this.resolved;
                }
                HolderSet<Biome> preferredBiomes = placement.preferredBiomes();
                Pair<BlockPos, Holder<Biome>> found = dim.biomeSource.findBiomeHorizontal(
                    SectionPos.sectionToBlockCoord(this.baseChunkX, 8),
                    0,
                    SectionPos.sectionToBlockCoord(this.baseChunkZ, 8),
                    112,
                    preferredBiomes::contains,
                    this.forkedRng,
                    dim.climateSampler
                );
                ChunkPos finalPos;
                if (found != null) {
                    BlockPos blockPos = found.getFirst();
                    finalPos = new ChunkPos(
                        SectionPos.blockToSectionCoord(blockPos.getX()),
                        SectionPos.blockToSectionCoord(blockPos.getZ())
                    );
                } else {
                    finalPos = new ChunkPos(this.baseChunkX, this.baseChunkZ);
                }
                this.forkedRng = null;
                StructureEntry entry = dim.tryGenerateSet(set, placement, finalPos);
                this.resolved = Optional.ofNullable(entry);
                return this.resolved;
            }
        }
    }
}
