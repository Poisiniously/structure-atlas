package com.structureatlas.client;

import com.structureatlas.StructureAtlasMod;
import com.structureatlas.client.sync.LootSyncManager;
import com.structureatlas.client.ui.StructureAtlasConfigScreen;
import com.structureatlas.client.ui.StructureMapScreen;
import com.structureatlas.client.ui.VanillaUiTheme;
import com.structureatlas.config.StructureAtlasConfig;
import com.structureatlas.client.world.ClientSeedStructureLocator;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.Commands;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;

public final class StructureAtlasClient {
    public static final String KEY_CATEGORY = "key.category.structureatlas.controls";

    private static final long XAERO_SUPPRESS_WINDOW_NANOS = 650_000_000L;

    public static KeyMapping openMapKey;
    private static StructureMapScreen activeMapScreen = null;
    private static Screen currentOpenScreen = null;
    private static long suppressXaeroUntilNanos = 0L;
    private static boolean wasOpenKeyDownLastTick = false;
    private static boolean redirectingFromXaero = false;
    private static boolean pendingOpenConfigScreen = false;
    private static boolean pendingOpenMapScreen = false;

    public static void setActiveMapScreen(StructureMapScreen screen) {
        activeMapScreen = screen;
    }

    public static void notifyLootSynced(String message) {
        if (activeMapScreen != null) {
            activeMapScreen.onExternalLootSync(message);
        }
    }

    public static void requestOpenConfigScreen() {
        pendingOpenConfigScreen = true;
    }

    public static void requestOpenMapScreen() {
        pendingOpenMapScreen = true;
    }

    public static void init() {
        StructureAtlasConfig.load();
        LootSyncManager.register();

        ModLoadingContext.get().registerExtensionPoint(
            ConfigScreenHandler.ConfigScreenFactory.class,
            () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new StructureAtlasConfigScreen(parent))
        );

        FMLJavaModLoadingContext.get().getModEventBus().addListener(StructureAtlasClient::onRegisterKeyMappings);
        MinecraftForge.EVENT_BUS.addListener(StructureAtlasClient::onRegisterClientCommands);
        MinecraftForge.EVENT_BUS.addListener(StructureAtlasClient::onScreenInitPre);
        MinecraftForge.EVENT_BUS.addListener(StructureAtlasClient::onScreenInitPost);
        MinecraftForge.EVENT_BUS.addListener(StructureAtlasClient::onScreenClosing);
        MinecraftForge.EVENT_BUS.addListener(StructureAtlasClient::onClientTick);

        StructureAtlasMod.LOGGER.info("Structure Atlas initialized (100% client-side seed mode for Minecraft 1.20.1 NeoForge)");
    }

    private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
            Commands.literal("structureatlas")
                .executes(ctx -> {
                    requestOpenConfigScreen();
                    return 1;
                })
                .then(Commands.literal("config").executes(ctx -> {
                    requestOpenConfigScreen();
                    return 1;
                }))
                .then(Commands.literal("map").executes(ctx -> {
                    requestOpenMapScreen();
                    return 1;
                }))
        );
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        // Register default keybind: Shift + M
        openMapKey = new KeyMapping(
            "key.structureatlas.open_map",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_M,
            KEY_CATEGORY
        );
        event.register(openMapKey);
    }

    private static void onScreenInitPre(ScreenEvent.Init.Pre event) {
        Screen screen = event.getScreen();
        if (screen != null) {
            currentOpenScreen = screen;
        }
    }

    private static void onScreenClosing(ScreenEvent.Closing event) {
        if (currentOpenScreen == event.getScreen()) {
            currentOpenScreen = null;
        }
    }

    private static void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        if (screen == null || redirectingFromXaero || !isXaeroScreen(screen)) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        long now = System.nanoTime();
        boolean withinGraceWindow = now < suppressXaeroUntilNanos;
        boolean shiftComboActive = StructureAtlasConfig.get().requireShiftModifier
            && Screen.hasShiftDown()
            && (isOpenKeyHeld(client) || (openMapKey != null && openMapKey.isDown()) || wasOpenKeyDownLastTick);

        if (withinGraceWindow || shiftComboActive) {
            suppressConflictingKeyMappings(client);
            suppressXaeroUntilNanos = now + XAERO_SUPPRESS_WINDOW_NANOS;
            redirectingFromXaero = true;
            try {
                if (activeMapScreen != null) {
                    client.setScreen(activeMapScreen);
                } else if (client.player != null) {
                    openStructureMap(client);
                } else {
                    client.setScreen(null);
                }
            } finally {
                redirectingFromXaero = false;
            }
        }
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft client = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) {
            if (pendingOpenConfigScreen) {
                pendingOpenConfigScreen = false;
                client.setScreen(new StructureAtlasConfigScreen(null));
                return;
            }
            if (pendingOpenMapScreen) {
                pendingOpenMapScreen = false;
                if (client.player != null) {
                    openStructureMap(client);
                }
                return;
            }
            if (client.player == null) {
                wasOpenKeyDownLastTick = false;
                return;
            }

            boolean requireShift = StructureAtlasConfig.get().requireShiftModifier;
            boolean shiftDown = Screen.hasShiftDown();
            boolean keyHeld = isOpenKeyHeld(client);
            boolean risingEdge = keyHeld && !wasOpenKeyDownLastTick;
            wasOpenKeyDownLastTick = keyHeld;

            if (requireShift && shiftDown) {
                // Consume & clear any conflicting Xaero keybinds sharing this key while Shift is held
                boolean conflictingTriggered = suppressConflictingKeyMappings(client);
                boolean ownTriggered = drainClicks(openMapKey);
                if ((ownTriggered || conflictingTriggered || risingEdge)
                    && currentOpenScreen == null
                    && activeMapScreen == null) {
                    suppressXaeroUntilNanos = System.nanoTime() + XAERO_SUPPRESS_WINDOW_NANOS;
                    openStructureMap(client);
                }
            } else if (requireShift) {
                // Shift is not held: discard our own queued clicks silently so plain M works for Xaero
                drainClicks(openMapKey);
            } else {
                boolean ownTriggered = drainClicks(openMapKey);
                if (ownTriggered && currentOpenScreen == null && activeMapScreen == null) {
                    suppressConflictingKeyMappings(client);
                    suppressXaeroUntilNanos = System.nanoTime() + XAERO_SUPPRESS_WINDOW_NANOS;
                    openStructureMap(client);
                }
            }
        } else if (event.phase == TickEvent.Phase.END) {
            if (client.player == null) return;
            boolean requireShift = StructureAtlasConfig.get().requireShiftModifier;
            if (System.nanoTime() < suppressXaeroUntilNanos || (requireShift && Screen.hasShiftDown())) {
                suppressConflictingKeyMappings(client);
            }
        }
    }

    private static void openStructureMap(Minecraft client) {
        VanillaUiTheme.refresh(client.getResourceManager());
        String worldKey = resolveWorldKey(client);
        String dimensionId = client.level != null
            ? client.level.dimension().location().toString()
            : "minecraft:overworld";

        Long autoSeed = null;
        ClientSeedStructureLocator.WorldGenMode detectedMode = ClientSeedStructureLocator.WorldGenMode.DEFAULT;
        ResourceKey<Biome> detectedSingleBiome = null;

        try {
            IntegratedServer integratedServer = client.getSingleplayerServer();
            if (integratedServer != null) {
                ServerLevel overworld = integratedServer.overworld();
                if (overworld != null) {
                    autoSeed = overworld.getSeed();
                    ChunkGenerator generator = overworld.getChunkSource().getGenerator();
                    BiomeSource biomeSource = generator.getBiomeSource();
                    if (biomeSource instanceof FixedBiomeSource) {
                        detectedMode = ClientSeedStructureLocator.WorldGenMode.SINGLE_BIOME;
                        detectedSingleBiome = biomeSource.possibleBiomes().stream()
                            .findFirst()
                            .flatMap(Holder::unwrapKey)
                            .orElse(Biomes.PLAINS);
                    } else if (generator instanceof NoiseBasedChunkGenerator noiseGen) {
                        if (noiseGen.generatorSettings().is(NoiseGeneratorSettings.LARGE_BIOMES)) {
                            detectedMode = ClientSeedStructureLocator.WorldGenMode.LARGE_BIOMES;
                        } else if (noiseGen.generatorSettings().is(NoiseGeneratorSettings.AMPLIFIED)) {
                            detectedMode = ClientSeedStructureLocator.WorldGenMode.AMPLIFIED;
                        }
                    }
                }
            }
        } catch (Throwable t) {
            StructureAtlasMod.LOGGER.warn("Singleplayer auto-detection fallback: {}", t.getMessage());
        }

        String configMode = StructureAtlasConfig.get().worldGenMode;
        ClientSeedStructureLocator.WorldGenMode resolvedMode = detectWorldGenMode(configMode, detectedMode);
        ResourceKey<Biome> resolvedSingleBiome = null;
        if (resolvedMode == ClientSeedStructureLocator.WorldGenMode.SINGLE_BIOME) {
            if (detectedSingleBiome != null) {
                resolvedSingleBiome = detectedSingleBiome;
            } else if (client.level != null && client.player != null) {
                resolvedSingleBiome = client.level.getBiome(client.player.blockPosition())
                    .unwrapKey()
                    .orElse(Biomes.PLAINS);
            } else {
                resolvedSingleBiome = Biomes.PLAINS;
            }
        }
        ClientSeedStructureLocator.setActiveWorldGen(resolvedMode, resolvedSingleBiome);

        String worldTypeLabel = formatWorldTypeLabel(resolvedMode, resolvedSingleBiome);

        // Play vanilla cartography sound on open
        client.getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0f)
        );
        client.setScreen(new StructureMapScreen(worldKey, dimensionId, autoSeed, worldTypeLabel));
    }

    private static ClientSeedStructureLocator.WorldGenMode detectWorldGenMode(
        String configMode,
        ClientSeedStructureLocator.WorldGenMode detectedMode
    ) {
        if (configMode == null || configMode.isBlank() || "auto".equalsIgnoreCase(configMode)) {
            return detectedMode;
        }
        return switch (configMode.toLowerCase()) {
            case "large_biomes" -> ClientSeedStructureLocator.WorldGenMode.LARGE_BIOMES;
            case "amplified" -> ClientSeedStructureLocator.WorldGenMode.AMPLIFIED;
            case "single_biome" -> ClientSeedStructureLocator.WorldGenMode.SINGLE_BIOME;
            default -> ClientSeedStructureLocator.WorldGenMode.DEFAULT;
        };
    }

    private static String formatWorldTypeLabel(
        ClientSeedStructureLocator.WorldGenMode mode,
        ResourceKey<Biome> singleBiome
    ) {
        return switch (mode) {
            case LARGE_BIOMES -> "Large Biomes";
            case AMPLIFIED -> "Amplified";
            case SINGLE_BIOME -> {
                String name = singleBiome != null
                    ? singleBiome.location().getPath().replace('_', ' ')
                    : "plains";
                yield "Single Biome: " + name;
            }
            default -> "";
        };
    }

    public static String resolveWorldKey(Minecraft client) {
        ServerData server = client.getCurrentServer();
        if (server != null && server.ip != null && !server.ip.isBlank()) {
            return "server:" + server.ip.trim().toLowerCase();
        }
        String singleplayerName = resolveSingleplayerWorldName(client);
        if (singleplayerName != null && !singleplayerName.isBlank()) {
            return "singleplayer:" + singleplayerName.trim().toLowerCase();
        }
        return "singleplayer";
    }

    private static String resolveSingleplayerWorldName(Minecraft client) {
        IntegratedServer integratedServer = client.getSingleplayerServer();
        if (integratedServer == null) {
            return null;
        }
        String levelName = integratedServer.getWorldData().getLevelName();
        return (levelName != null && !levelName.isBlank()) ? levelName : null;
    }

    private static boolean isXaeroScreen(Screen screen) {
        String className = screen.getClass().getName().toLowerCase();
        return className.startsWith("xaero.") || className.contains(".xaero.");
    }

    private static boolean drainClicks(KeyMapping mapping) {
        if (mapping == null) return false;
        boolean clicked = false;
        while (mapping.consumeClick()) {
            clicked = true;
        }
        return clicked;
    }

    private static boolean suppressConflictingKeyMappings(Minecraft client) {
        if (openMapKey == null || client.options == null || client.options.keyMappings == null) {
            return false;
        }
        boolean anyTriggered = false;
        for (KeyMapping other : client.options.keyMappings) {
            if (other == null || other == openMapKey) continue;
            if (other.same(openMapKey)) {
                if (other.isDown()) {
                    anyTriggered = true;
                }
                if (drainClicks(other)) {
                    anyTriggered = true;
                }
                other.setDown(false);
            }
        }
        return anyTriggered;
    }

    private static boolean isOpenKeyHeld(Minecraft client) {
        if (openMapKey == null) return false;
        if (openMapKey.isDown()) return true;
        try {
            InputConstants.Key boundKey = InputConstants.getKey(openMapKey.saveString());
            if (boundKey.getType() == InputConstants.Type.KEYSYM && boundKey.getValue() > 0) {
                long handle = client.getWindow().getWindow();
                if (handle != 0L) {
                    return GLFW.glfwGetKey(handle, boundKey.getValue()) == GLFW.GLFW_PRESS;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
