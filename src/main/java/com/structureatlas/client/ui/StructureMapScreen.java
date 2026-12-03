package com.structureatlas.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.structureatlas.StructureAtlasMod;
import com.structureatlas.client.StructureAtlasClient;
import com.structureatlas.client.compat.XaeroWaypointBridge;
import com.structureatlas.client.sync.LootSyncManager;
import com.structureatlas.client.world.ClientSeedStructureLocator;
import com.structureatlas.client.world.StructureEntry;
import com.structureatlas.config.StructureAtlasConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 100% Client-Side, 100% Vanilla-Asset Structure Map screen for Minecraft 26.3.
 *
 * Players enter the world seed directly inside the screen (saved per server/world in
 * config/structureatlas.json), zoom far out with dynamic viewport-aware scanning, mark structures
 * as looted (optionally shared with other Structure Atlas users on the server), and
 * create Xaero waypoints or copy coordinates.
 */
public final class StructureMapScreen extends Screen {
    private static final int PANEL_MAX_W = 540;
    private static final int PANEL_MAX_H = 340;
    private static final int FILTER_PANEL_W = 164;
    private static final int FILTER_ROW_H = 17;
    private static final int FILTER_LIST_TOP_OFFSET = 56;
    private static final double MIN_ZOOM = 0.008;
    private static final double MAX_ZOOM = 1.5;
    private static final int MAX_DYNAMIC_SCAN_CHUNKS = 512;
    private static final long TERRAIN_DRAG_INTERVAL_NANOS = 90_000_000L;
    private static final Identifier TERRAIN_TEXTURE_ID = StructureAtlasMod.id("dynamic/terrain_map");

    private static final ExecutorService STRUCTURE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "structure-atlas-structures");
        t.setDaemon(true);
        return t;
    });
    private static final ExecutorService TERRAIN_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "structure-atlas-terrain");
        t.setDaemon(true);
        return t;
    });

    private record FilterOption(String key, String label, String iconRegistryId) {}

    private record TerrainSnapshot(
        int[] colors,
        int cols,
        int rows,
        int tilePx,
        long seed,
        String dim,
        int mapW,
        int mapH,
        int originX,
        int originZ,
        long zoomBits
    ) {}

    private final String worldKey;
    private final String dimensionId;
    private final List<FilterOption> filterOptions;
    private volatile List<StructureEntry> structures = List.of();
    private final Set<String> activeWaypointIds = new HashSet<>();
    private StructureEntry selected;
    private StructureEntry hovered;

    private final AtomicInteger scanGeneration = new AtomicInteger(0);
    private final AtomicInteger terrainGeneration = new AtomicInteger(0);

    private boolean hasActiveSeed = false;
    private long activeSeed = 0L;
    private String activeSeedText = "";
    private boolean filterPanelOpen = false;
    private int filterScrollOffset = 0;

    private double panX = 0.0;
    private double panZ = 0.0;
    private double zoom = 0.14; // pixels per block (0.008 = ~55,000 blocks across)
    private boolean dragging = false;
    private boolean temporaryWaypoint = StructureAtlasConfig.get().temporaryXaeroWaypoints;

    private int lastScanCenterX = Integer.MIN_VALUE;
    private int lastScanCenterZ = Integer.MIN_VALUE;
    private int lastScanRadiusChunks = 0;

    private int panelLeft;
    private int panelTop;
    private int panelW;
    private int panelH;
    private int mapLeft;
    private int mapTop;
    private int mapW;
    private int mapH;
    private int filterLeft;
    private int filterTop;
    private int filterH;

    // Cached client-side biome map tile buffer + GPU DynamicTexture (single draw call per frame)
    private volatile TerrainSnapshot cachedTerrain;
    private TerrainSnapshot uploadedTerrain;
    private DynamicTexture terrainTexture;
    private int terrainTexW = 0;
    private int terrainTexH = 0;
    private long lastTerrainRequestNanos = 0L;
    private int requestedTerrainTilePx = -1;
    private long requestedTerrainSeed = Long.MIN_VALUE;
    private String requestedTerrainDim = "";
    private int requestedTerrainMapW = -1;
    private int requestedTerrainMapH = -1;
    private int requestedTerrainOriginX = Integer.MIN_VALUE;
    private int requestedTerrainOriginZ = Integer.MIN_VALUE;
    private long requestedTerrainZoomBits = Long.MIN_VALUE;

    private EditBox searchBox;
    private EditBox seedBox;
    private Button filterButton;
    private Button copyButton;
    private Button xaeroButton;
    private Button lootedButton;
    private Button syncButton;
    private volatile String statusFeedback = "";

    public StructureMapScreen(String worldKey, String dimensionId) {
        this(worldKey, dimensionId, null, "");
    }

    public StructureMapScreen(String worldKey, String dimensionId, Long autoDetectedSeed, String worldTypeLabel) {
        super(Component.translatable("screen.structureatlas.title"));
        this.worldKey = worldKey;
        this.dimensionId = dimensionId;
        this.filterOptions = buildFilterOptionsForDimension(dimensionId);
        String saved = StructureAtlasConfig.get().getSeedForWorld(worldKey);
        if (saved != null && !saved.isBlank()) {
            this.activeSeedText = saved.trim();
            this.activeSeed = ClientSeedStructureLocator.parseSeed(this.activeSeedText);
            this.hasActiveSeed = true;
            if (worldTypeLabel != null && !worldTypeLabel.isBlank()) {
                this.statusFeedback = "World type: " + worldTypeLabel;
            }
        } else if (autoDetectedSeed != null) {
            this.activeSeed = autoDetectedSeed;
            this.activeSeedText = Long.toString(autoDetectedSeed);
            this.hasActiveSeed = true;
            this.statusFeedback = (worldTypeLabel != null && !worldTypeLabel.isBlank())
                ? "Singleplayer detected (" + worldTypeLabel + ")"
                : "Singleplayer seed auto-detected";
        }
    }

    private static List<FilterOption> buildFilterOptionsForDimension(String dim) {
        String lower = dim == null ? "minecraft:overworld" : dim.toLowerCase();
        if (lower.contains("nether")) {
            return List.of(
                new FilterOption("fortress", "Nether Fortress", "minecraft:fortress"),
                new FilterOption("bastion_remnant", "Bastion Remnant", "minecraft:bastion_remnant"),
                new FilterOption("ruined_portal_nether", "Ruined Portal", "minecraft:ruined_portal_nether")
            );
        }
        if (lower.contains("end")) {
            return List.of(
                new FilterOption("end_city", "End City", "minecraft:end_city")
            );
        }
        return List.of(
            new FilterOption("village", "Villages", "minecraft:village_plains"),
            new FilterOption("trial_chambers", "Trial Chambers", "minecraft:trial_chambers"),
            new FilterOption("ancient_city", "Ancient City", "minecraft:ancient_city"),
            new FilterOption("stronghold", "Stronghold", "minecraft:stronghold"),
            new FilterOption("monument", "Ocean Monument", "minecraft:monument"),
            new FilterOption("mansion", "Woodland Mansion", "minecraft:mansion"),
            new FilterOption("pillager_outpost", "Pillager Outpost", "minecraft:pillager_outpost"),
            new FilterOption("desert_pyramid", "Desert Pyramid", "minecraft:desert_pyramid"),
            new FilterOption("jungle_pyramid", "Jungle Temple", "minecraft:jungle_pyramid"),
            new FilterOption("swamp_hut", "Swamp Hut", "minecraft:swamp_hut"),
            new FilterOption("trail_ruins", "Trail Ruins", "minecraft:trail_ruins"),
            new FilterOption("shipwreck", "Shipwreck", "minecraft:shipwreck"),
            new FilterOption("ruined_portal", "Ruined Portal", "minecraft:ruined_portal")
        );
    }

    public static String filterKeyFor(String registryId) {
        if (registryId == null) return "";
        String lower = registryId.toLowerCase();
        if (lower.contains("village")) return "village";
        if (lower.contains("shipwreck")) return "shipwreck";
        if (lower.contains("ruined_portal") && !lower.contains("nether")) return "ruined_portal";
        int colon = lower.indexOf(':');
        return colon >= 0 ? lower.substring(colon + 1) : lower;
    }

    private boolean isEntryVisible(StructureEntry entry, String query) {
        if (!StructureAtlasConfig.get().isStructureEnabled(filterKeyFor(entry.registryId()))) {
            return false;
        }
        if (StructureAtlasConfig.get().hideLootedStructures && isEntryLooted(entry)) {
            return false;
        }
        return query.isEmpty() || entry.displayName().toLowerCase().contains(query);
    }

    private boolean isEntryLooted(StructureEntry entry) {
        return StructureAtlasConfig.get().isLooted(
            this.worldKey,
            LootSyncManager.lootKey(this.dimensionId, entry)
        );
    }

    public void onExternalLootSync(String message) {
        if (message != null && !message.isBlank()) {
            this.statusFeedback = message;
        }
        updateActionButtons();
    }

    @Override
    protected void init() {
        StructureAtlasClient.setActiveMapScreen(this);
        if (this.minecraft != null) {
            VanillaUiTheme.refresh(this.minecraft.getResourceManager());
        }
        this.panelW = Math.min(PANEL_MAX_W, this.width - 20);
        this.panelH = Math.min(PANEL_MAX_H, this.height - 20);
        this.panelLeft = (this.width - this.panelW) / 2;
        this.panelTop = (this.height - this.panelH) / 2;

        this.mapLeft = this.panelLeft + 10;
        this.mapTop = this.panelTop + 50;
        this.mapW = this.panelW - 20;
        this.mapH = this.panelH - 94;

        this.filterLeft = this.mapLeft + this.mapW - FILTER_PANEL_W - 4;
        this.filterTop = this.mapTop + 4;
        this.filterH = Math.max(88, this.mapH - 8);

        // Row 1: Vanilla Search EditBox + Structure Filter Button
        this.searchBox = new EditBox(
            this.font,
            this.panelLeft + this.panelW - 180,
            this.panelTop + 7,
            106,
            16,
            Component.translatable("screen.structureatlas.search")
        );
        this.searchBox.setHint(Component.translatable("screen.structureatlas.search_hint"));
        this.addRenderableWidget(this.searchBox);

        this.filterButton = Button.builder(
            buildFilterButtonLabel(),
            btn -> {
                this.filterPanelOpen = !this.filterPanelOpen;
                this.filterScrollOffset = 0;
                playClickSound();
            }
        ).bounds(this.panelLeft + this.panelW - 70, this.panelTop + 7, 60, 16).build();
        this.addRenderableWidget(this.filterButton);

        // Row 2: Client-Side Seed EditBox + Apply + Clear
        int seedRowY = this.panelTop + 27;
        int seedBoxLeft = this.panelLeft + 44;
        int seedBoxW = Math.max(96, this.panelW - 150);
        this.seedBox = new EditBox(
            this.font,
            seedBoxLeft,
            seedRowY,
            seedBoxW,
            16,
            Component.translatable("screen.structureatlas.seed")
        );
        this.seedBox.setMaxLength(64);
        this.seedBox.setHint(Component.translatable("screen.structureatlas.seed_hint"));
        if (!this.activeSeedText.isEmpty()) {
            this.seedBox.setValue(this.activeSeedText);
        }
        this.addRenderableWidget(this.seedBox);

        Button applySeedBtn = Button.builder(
            Component.translatable("screen.structureatlas.apply_seed"),
            btn -> applySeedInput()
        ).bounds(seedBoxLeft + seedBoxW + 4, seedRowY, 48, 16).build();

        Button clearSeedBtn = Button.builder(
            Component.translatable("screen.structureatlas.clear_seed"),
            btn -> clearSeedInput()
        ).bounds(seedBoxLeft + seedBoxW + 56, seedRowY, 40, 16).build();

        this.addRenderableWidget(applySeedBtn);
        this.addRenderableWidget(clearSeedBtn);

        // Footer actions: Copy | Xaero | Looted | Sync | Temp | - | + | Center
        int footerY = this.panelTop + this.panelH - 28;

        this.copyButton = Button.builder(
            Component.translatable("screen.structureatlas.copy_coords"),
            btn -> copySelectedCoordinates()
        ).bounds(this.panelLeft + 10, footerY, 46, 20).build();

        this.xaeroButton = Button.builder(
            Component.translatable("screen.structureatlas.set_xaero_waypoint"),
            btn -> createXaeroWaypoint()
        ).bounds(this.panelLeft + 60, footerY, 68, 20).build();

        this.lootedButton = Button.builder(
            Component.translatable("screen.structureatlas.mark_looted"),
            btn -> toggleSelectedLooted()
        ).bounds(this.panelLeft + 132, footerY, 78, 20).build();

        this.syncButton = Button.builder(
            Component.translatable("screen.structureatlas.sync_looted"),
            btn -> broadcastAllLootedToServer()
        ).bounds(this.panelLeft + 214, footerY, 42, 20).build();

        Checkbox tempCheckbox = Checkbox.builder(
            Component.translatable("screen.structureatlas.temp_waypoint"),
            this.font
        )
            .pos(this.panelLeft + 260, footerY + 2)
            .selected(this.temporaryWaypoint)
            .onValueChange((box, value) -> {
                this.temporaryWaypoint = value;
                StructureAtlasConfig.get().temporaryXaeroWaypoints = value;
                StructureAtlasConfig.save();
            })
            .build();

        Button zoomOutButton = Button.builder(
            Component.literal("-"),
            btn -> adjustZoom(0.72)
        ).bounds(this.panelLeft + this.panelW - 96, footerY, 18, 20).build();

        Button zoomInButton = Button.builder(
            Component.literal("+"),
            btn -> adjustZoom(1.38)
        ).bounds(this.panelLeft + this.panelW - 76, footerY, 18, 20).build();

        Button recenterButton = Button.builder(
            Component.translatable("screen.structureatlas.recenter"),
            btn -> {
                this.panX = 0.0;
                this.panZ = 0.0;
                if (this.hasActiveSeed) {
                    ensureStructuresCoverViewport(true);
                }
            }
        ).bounds(this.panelLeft + this.panelW - 54, footerY, 44, 20).build();

        this.addRenderableWidget(this.copyButton);
        this.addRenderableWidget(this.xaeroButton);
        this.addRenderableWidget(this.lootedButton);
        this.addRenderableWidget(this.syncButton);
        if (this.panelW >= 420) {
            this.addRenderableWidget(tempCheckbox);
        }
        this.addRenderableWidget(zoomOutButton);
        this.addRenderableWidget(zoomInButton);
        this.addRenderableWidget(recenterButton);

        if (this.hasActiveSeed) {
            ensureStructuresCoverViewport(true);
        } else {
            this.setInitialFocus(this.seedBox);
        }
        updateActionButtons();
    }

    private void adjustZoom(double factor) {
        this.zoom = Math.clamp(this.zoom * factor, MIN_ZOOM, MAX_ZOOM);
        if (this.hasActiveSeed) {
            ensureStructuresCoverViewport(false);
        }
    }

    private Component buildFilterButtonLabel() {
        int enabled = 0;
        for (FilterOption opt : this.filterOptions) {
            if (StructureAtlasConfig.get().isStructureEnabled(opt.key())) {
                enabled++;
            }
        }
        if (enabled == this.filterOptions.size() && !StructureAtlasConfig.get().hideLootedStructures) {
            return Component.translatable("screen.structureatlas.filter");
        }
        return Component.literal(Component.translatable("screen.structureatlas.filter").getString()
            + " " + enabled + "/" + this.filterOptions.size());
    }

    private void refreshFilterButtonLabel() {
        if (this.filterButton != null) {
            this.filterButton.setMessage(buildFilterButtonLabel());
        }
    }

    private void applySeedInput() {
        if (this.seedBox == null) return;
        String raw = this.seedBox.getValue().trim();
        if (raw.isEmpty()) {
            clearSeedInput();
            return;
        }
        this.activeSeedText = raw;
        this.activeSeed = ClientSeedStructureLocator.parseSeed(raw);
        this.hasActiveSeed = true;
        this.selected = null;
        this.panX = 0.0;
        this.panZ = 0.0;
        this.cachedTerrain = null;
        this.requestedTerrainSeed = Long.MIN_VALUE;
        StructureAtlasConfig.get().setSeedForWorld(this.worldKey, raw);
        ensureStructuresCoverViewport(true);
        updateActionButtons();
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1.0f)
            );
        }
        this.statusFeedback = "Seed applied (" + this.activeSeed + ") - scanning...";
    }

    private void clearSeedInput() {
        this.scanGeneration.incrementAndGet();
        this.terrainGeneration.incrementAndGet();
        this.activeSeedText = "";
        this.activeSeed = 0L;
        this.hasActiveSeed = false;
        this.selected = null;
        this.structures = List.of();
        this.cachedTerrain = null;
        this.requestedTerrainSeed = Long.MIN_VALUE;
        this.lastScanRadiusChunks = 0;
        if (this.seedBox != null) {
            this.seedBox.setValue("");
        }
        StructureAtlasConfig.get().setSeedForWorld(this.worldKey, "");
        updateActionButtons();
        this.statusFeedback = "Seed cleared. Enter a world seed above.";
    }

    private void ensureStructuresCoverViewport(boolean force) {
        if (!this.hasActiveSeed || this.minecraft == null || this.minecraft.player == null) {
            this.scanGeneration.incrementAndGet();
            this.structures = List.of();
            return;
        }
        double playerX = this.minecraft.player.getX();
        double playerZ = this.minecraft.player.getZ();
        int viewCenterX = (int) Math.floor(playerX - this.panX / this.zoom);
        int viewCenterZ = (int) Math.floor(playerZ - this.panZ / this.zoom);

        double halfWBlocks = (this.mapW * 0.5) / this.zoom;
        double halfHBlocks = (this.mapH * 0.5) / this.zoom;
        int visibleChunks = (int) Math.ceil(Math.hypot(halfWBlocks, halfHBlocks) / 16.0) + 16;
        int minChunks = Math.clamp(StructureAtlasConfig.get().scanRadiusChunks, 64, MAX_DYNAMIC_SCAN_CHUNKS);
        int targetRadius = Math.clamp(visibleChunks, minChunks, MAX_DYNAMIC_SCAN_CHUNKS);

        if (!force && this.lastScanRadiusChunks > 0) {
            double movedChunks = Math.hypot(viewCenterX - this.lastScanCenterX, viewCenterZ - this.lastScanCenterZ) / 16.0;
            boolean edgeCovered = (movedChunks + visibleChunks) <= (this.lastScanRadiusChunks - 8);
            boolean radiusEnough = targetRadius <= this.lastScanRadiusChunks + 8;
            if (edgeCovered && radiusEnough) {
                return;
            }
        }

        this.lastScanCenterX = viewCenterX;
        this.lastScanCenterZ = viewCenterZ;
        this.lastScanRadiusChunks = targetRadius;

        final long seedSnapshot = this.activeSeed;
        final String dimSnapshot = this.dimensionId;
        final int gen = this.scanGeneration.incrementAndGet();

        if (this.structures.isEmpty() && this.statusFeedback.isBlank()) {
            this.statusFeedback = "Scanning structures...";
        }
        STRUCTURE_EXECUTOR.execute(() -> {
            if (this.scanGeneration.get() != gen) {
                return;
            }
            try {
                List<StructureEntry> found = ClientSeedStructureLocator.locateAround(
                    seedSnapshot,
                    dimSnapshot,
                    viewCenterX,
                    viewCenterZ,
                    targetRadius,
                    () -> this.scanGeneration.get() != gen,
                    partial -> {
                        if (this.scanGeneration.get() == gen) {
                            this.structures = List.copyOf(partial);
                            if (this.statusFeedback.isBlank()
                                || this.statusFeedback.startsWith("Scanning")
                                || this.statusFeedback.endsWith("scanning...")) {
                                this.statusFeedback = "Scanning... (" + partial.size() + " found)";
                            }
                        }
                    }
                );
                if (this.scanGeneration.get() == gen) {
                    this.structures = List.copyOf(found);
                    if (this.statusFeedback.startsWith("Scanning")
                        || this.statusFeedback.endsWith("scanning...")) {
                        this.statusFeedback = "";
                    }
                }
            } catch (Throwable t) {
                StructureAtlasMod.LOGGER.error("Structure scan failed", t);
                if (this.scanGeneration.get() == gen) {
                    this.statusFeedback = "Scan error: " + t.getClass().getSimpleName();
                }
            }
        });
    }

    private int countVisibleStructures() {
        String query = this.searchBox != null ? this.searchBox.getValue().trim().toLowerCase() : "";
        int count = 0;
        for (StructureEntry entry : this.structures) {
            if (isEntryVisible(entry, query)) {
                count++;
            }
        }
        return count;
    }

    private void updateActionButtons() {
        boolean hasSelection = this.selected != null;
        if (this.copyButton != null) this.copyButton.active = hasSelection;
        if (this.xaeroButton != null) this.xaeroButton.active = hasSelection;
        if (this.lootedButton != null) {
            this.lootedButton.active = hasSelection;
            if (hasSelection && isEntryLooted(this.selected)) {
                this.lootedButton.setMessage(Component.translatable("screen.structureatlas.unmark_looted"));
            } else {
                this.lootedButton.setMessage(Component.translatable("screen.structureatlas.mark_looted"));
            }
        }
        if (this.syncButton != null) {
            int lootedCount = StructureAtlasConfig.get().getLootedKeys(this.worldKey).size();
            this.syncButton.active = lootedCount > 0;
        }
    }

    private void toggleSelectedLooted() {
        if (this.selected == null || this.minecraft == null || this.minecraft.player == null) return;
        String key = LootSyncManager.lootKey(this.dimensionId, this.selected);
        boolean nextLooted = !StructureAtlasConfig.get().isLooted(this.worldKey, key);
        String playerName = this.minecraft.player.getName().getString();
        StructureAtlasConfig.get().setLooted(this.worldKey, key, nextLooted, playerName);

        boolean shared = LootSyncManager.broadcastLootChange(this.minecraft, this.dimensionId, this.selected, nextLooted);
        this.minecraft.getSoundManager().play(
            nextLooted
                ? SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.15f)
                : SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.95f)
        );

        if (nextLooted) {
            this.statusFeedback = shared
                ? "Marked looted & shared with server mod users"
                : "Marked looted (saved locally)";
        } else {
            this.statusFeedback = shared
                ? "Unmarked looted & synced with server"
                : "Unmarked looted";
        }
        updateActionButtons();
    }

    private void broadcastAllLootedToServer() {
        if (this.minecraft == null) return;
        if (!LootSyncManager.isMultiplayerConnected(this.minecraft)) {
            this.statusFeedback = "Join a multiplayer server to share looted marks";
            playClickSound();
            return;
        }
        LootSyncManager.SyncResult result = LootSyncManager.broadcastAllLooted(this.minecraft, this.worldKey);
        playClickSound();
        if (result.sent() <= 0) {
            this.statusFeedback = "No looted structures to share yet";
        } else if (result.sent() < result.total()) {
            this.statusFeedback = "Shared " + result.sent() + "/" + result.total()
                + " looted structure(s) (anti-spam limit)";
        } else {
            this.statusFeedback = "Shared " + result.sent() + " looted structure(s) with server mod users";
        }
    }

    private void copySelectedCoordinates() {
        if (this.selected == null || this.minecraft == null) return;
        String format = StructureAtlasConfig.get().copyFormat;
        String dimTag = XaeroWaypointBridge.resolveXaeroDimTag(this.dimensionId);
        String text = switch (format) {
            case "tp" -> String.format("/tp @s %d %d %d", selected.x(), selected.y(), selected.z());
            case "xaero" -> String.format(
                "xaero-waypoint:%s:%s:%d:%d:%d:%d:false:0:%s",
                selected.displayName().replace(':', '-'),
                selected.symbol(), selected.x(), selected.y(), selected.z(), selected.xaeroColorIndex(), dimTag
            );
            default -> String.format("%d %d %d", selected.x(), selected.y(), selected.z());
        };
        this.minecraft.keyboardHandler.setClipboard(text);
        this.minecraft.getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f)
        );
        this.statusFeedback = "Copied: " + text;
    }

    private void createXaeroWaypoint() {
        if (this.selected == null || this.minecraft == null) return;
        boolean ok = XaeroWaypointBridge.addWaypoint(this.selected, this.dimensionId, this.temporaryWaypoint);
        if (ok) {
            this.activeWaypointIds.add(this.selected.registryId() + "@" + this.selected.x() + "," + this.selected.z());
            this.minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f)
            );
            this.statusFeedback = "Waypoint added to Xaero's Minimap";
        } else {
            copySelectedCoordinates();
            this.statusFeedback = "Xaero's Minimap not detected (copied coords)";
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // Draw standard Minecraft screen dim/blur first, then our vanilla 9-slice popup panel
        super.extractBackground(graphics, mouseX, mouseY, delta);
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.POPUP_BG_SPRITE,
            this.panelLeft,
            this.panelTop,
            this.panelW,
            this.panelH
        );
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // 1. Render background (screen dim + popup panel) and all vanilla widgets first
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        // 2. Vanilla header icon + title text adapted to pack luminance
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.CARTOGRAPHY_MAP_SPRITE,
            this.panelLeft + 10,
            this.panelTop + 8,
            14,
            14
        );
        graphics.text(
            this.font,
            this.title,
            this.panelLeft + 28,
            this.panelTop + 11,
            VanillaUiTheme.titleTextColor(),
            false
        );

        // Vanilla search icon beside Search EditBox
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.SEARCH_ICON_SPRITE,
            this.panelLeft + this.panelW - 196,
            this.panelTop + 9,
            12,
            12
        );

        // Seed label on Row 2
        graphics.text(
            this.font,
            Component.translatable("screen.structureatlas.seed_label"),
            this.panelLeft + 12,
            this.panelTop + 31,
            VanillaUiTheme.mutedTextColor(),
            false
        );

        // 3. Recessed map viewport: opaque dark backing + sunken bevel + vanilla separators
        graphics.fill(
            this.mapLeft - 1,
            this.mapTop - 1,
            this.mapLeft + this.mapW + 1,
            this.mapTop + this.mapH + 1,
            VanillaUiTheme.mapBevelLightColor()
        );
        graphics.fill(
            this.mapLeft - 1,
            this.mapTop - 1,
            this.mapLeft + this.mapW,
            this.mapTop + this.mapH,
            VanillaUiTheme.mapBevelDarkColor()
        );
        graphics.fill(
            this.mapLeft,
            this.mapTop,
            this.mapLeft + this.mapW,
            this.mapTop + this.mapH,
            VanillaUiTheme.mapBackdropColor()
        );
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.HEADER_SEPARATOR,
            this.mapLeft,
            this.mapTop - 2,
            0.0f,
            0.0f,
            this.mapW,
            2,
            32,
            2
        );
        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.FOOTER_SEPARATOR,
            this.mapLeft,
            this.mapTop + this.mapH,
            0.0f,
            0.0f,
            this.mapW,
            2,
            32,
            2
        );

        // 4. Clipped live biome map background + coordinate grid + vanilla structure pins
        this.hovered = null;
        graphics.enableScissor(this.mapLeft, this.mapTop, this.mapLeft + this.mapW, this.mapTop + this.mapH);
        renderMapContents(graphics, mouseX, mouseY);
        graphics.disableScissor();

        // 5. Status / selected / hovered structure line using vanilla-adapted ink
        String infoLine = buildInfoLine();
        graphics.text(
            this.font,
            infoLine,
            this.panelLeft + 10,
            this.mapTop + this.mapH + 6,
            VanillaUiTheme.mutedTextColor(),
            false
        );

        // 6. Optional Vanilla Structure Filter overlay docked inside the right edge of the map
        if (this.filterPanelOpen) {
            renderFilterPanel(graphics, mouseX, mouseY);
        }
    }

    private void renderFilterPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        StructureAtlasConfig cfg = StructureAtlasConfig.get();
        String onText = Component.translatable("screen.structureatlas.toggle_on").getString();
        String offText = Component.translatable("screen.structureatlas.toggle_off").getString();

        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.POPUP_BG_SPRITE,
            this.filterLeft,
            this.filterTop,
            FILTER_PANEL_W,
            this.filterH
        );

        // Header + All / None compact toggles
        graphics.text(
            this.font,
            Component.translatable("screen.structureatlas.filter"),
            this.filterLeft + 8,
            this.filterTop + 8,
            VanillaUiTheme.titleTextColor(),
            false
        );

        int allX = this.filterLeft + FILTER_PANEL_W - 66;
        int noneX = this.filterLeft + FILTER_PANEL_W - 36;
        int btnY = this.filterTop + 5;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VanillaUiTheme.SLOT_FRAME_SPRITE, allX, btnY, 26, 13);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VanillaUiTheme.SLOT_FRAME_SPRITE, noneX, btnY, 30, 13);
        graphics.text(this.font, Component.translatable("screen.structureatlas.filter_all"), allX + 6, btnY + 3, VanillaUiTheme.titleTextColor(), false);
        graphics.text(this.font, Component.translatable("screen.structureatlas.filter_none"), noneX + 4, btnY + 3, VanillaUiTheme.titleTextColor(), false);

        // Hide Looted quick toggle bar
        int hideRowY = this.filterTop + 21;
        boolean hideLooted = cfg.hideLootedStructures;
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.SLOT_FRAME_SPRITE,
            this.filterLeft + 6,
            hideRowY,
            FILTER_PANEL_W - 12,
            15
        );
        graphics.text(this.font, Component.translatable("screen.structureatlas.hide_looted"), this.filterLeft + 12, hideRowY + 4, VanillaUiTheme.titleTextColor(), false);
        String hideBadge = hideLooted ? onText : offText;
        int hideBadgeW = this.font.width(hideBadge);
        graphics.text(
            this.font,
            hideBadge,
            this.filterLeft + FILTER_PANEL_W - 12 - hideBadgeW,
            hideRowY + 4,
            hideLooted ? 0xFF3E9E4C : VanillaUiTheme.mutedTextColor(),
            false
        );

        // Share Looted to Server quick toggle bar (opt-in to avoid public chat leaks)
        int shareRowY = this.filterTop + 38;
        boolean shareLooted = cfg.shareLootedToServer;
        graphics.blitSprite(
            RenderPipelines.GUI_TEXTURED,
            VanillaUiTheme.SLOT_FRAME_SPRITE,
            this.filterLeft + 6,
            shareRowY,
            FILTER_PANEL_W - 12,
            15
        );
        graphics.text(this.font, Component.translatable("screen.structureatlas.share_looted"), this.filterLeft + 12, shareRowY + 4, VanillaUiTheme.titleTextColor(), false);
        String shareBadge = shareLooted ? onText : offText;
        int shareBadgeW = this.font.width(shareBadge);
        graphics.text(
            this.font,
            shareBadge,
            this.filterLeft + FILTER_PANEL_W - 12 - shareBadgeW,
            shareRowY + 4,
            shareLooted ? 0xFF3E9E4C : VanillaUiTheme.mutedTextColor(),
            false
        );

        int listTop = this.filterTop + FILTER_LIST_TOP_OFFSET;
        int listBottom = this.filterTop + this.filterH - 6;
        int listH = Math.max(FILTER_ROW_H, listBottom - listTop);
        int visibleRows = Math.max(1, listH / FILTER_ROW_H);
        int maxScroll = Math.max(0, this.filterOptions.size() - visibleRows);
        this.filterScrollOffset = Math.clamp(this.filterScrollOffset, 0, maxScroll);

        graphics.enableScissor(this.filterLeft + 4, listTop, this.filterLeft + FILTER_PANEL_W - 4, listBottom);
        for (int i = 0; i < visibleRows; i++) {
            int idx = i + this.filterScrollOffset;
            if (idx >= this.filterOptions.size()) break;
            FilterOption opt = this.filterOptions.get(idx);
            int rowY = listTop + i * FILTER_ROW_H;
            boolean enabled = cfg.isStructureEnabled(opt.key());
            boolean rowHover = mouseX >= this.filterLeft + 6
                && mouseX <= this.filterLeft + FILTER_PANEL_W - 12
                && mouseY >= rowY
                && mouseY < rowY + FILTER_ROW_H;

            if (rowHover) {
                graphics.fill(
                    this.filterLeft + 6,
                    rowY,
                    this.filterLeft + FILTER_PANEL_W - 12,
                    rowY + FILTER_ROW_H - 1,
                    0x28FFFFFF
                );
            }

            // Compact 14x14 dark-framed icon badge + 0.75x scaled Vanilla ItemStack icon
            int iconX = this.filterLeft + 8;
            int iconY = rowY + 1;
            graphics.fill(iconX, iconY, iconX + 14, iconY + 14, 0xCC11161D);
            graphics.fill(iconX, iconY, iconX + 14, iconY + 1, enabled ? 0xFF475569 : 0xFF2B313C);
            graphics.fill(iconX, iconY + 13, iconX + 14, iconY + 14, enabled ? 0xFF475569 : 0xFF2B313C);
            graphics.fill(iconX, iconY, iconX + 1, iconY + 14, enabled ? 0xFF475569 : 0xFF2B313C);
            graphics.fill(iconX + 13, iconY, iconX + 14, iconY + 14, enabled ? 0xFF475569 : 0xFF2B313C);
            drawStructureIcon(graphics, opt.iconRegistryId(), iconX + 7, iconY + 7, 0.75f);

            int labelColor = enabled ? VanillaUiTheme.titleTextColor() : VanillaUiTheme.mutedTextColor();
            graphics.text(this.font, opt.label(), iconX + 18, rowY + 5, labelColor, false);

            String badge = enabled ? onText : offText;
            int badgeColor = enabled ? 0xFF34D399 : VanillaUiTheme.mutedTextColor();
            int badgeW = this.font.width(badge);
            graphics.text(
                this.font,
                badge,
                this.filterLeft + FILTER_PANEL_W - 15 - badgeW,
                rowY + 5,
                badgeColor,
                false
            );
        }
        graphics.disableScissor();

        // Official Vanilla scrollbar when list exceeds visible area
        if (maxScroll > 0) {
            int barX = this.filterLeft + FILTER_PANEL_W - 10;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VanillaUiTheme.SCROLLER_BG_SPRITE, barX, listTop, 6, listH);
            int thumbH = Math.max(16, (int) ((double) visibleRows / this.filterOptions.size() * listH));
            int thumbY = listTop + (int) ((double) this.filterScrollOffset / maxScroll * (listH - thumbH));
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, VanillaUiTheme.SCROLLER_SPRITE, barX, thumbY, 6, thumbH);
        }
    }

    private void drawStructureIcon(GuiGraphicsExtractor graphics, String structureRegistryId, int centerX, int centerY, float scale) {
        VanillaStructureIcons.MapIconSprite sprite = VanillaStructureIcons.resolveMapIcon(structureRegistryId);
        if (sprite != null) {
            int size = Math.max(8, Math.round(16.0f * scale));
            int drawX = centerX - size / 2;
            int drawY = centerY - size / 2;
            graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                sprite.texture(),
                drawX,
                drawY,
                sprite.u(),
                sprite.v(),
                size,
                size,
                sprite.regionWidth(),
                sprite.regionHeight(),
                sprite.textureWidth(),
                sprite.textureHeight()
            );
            return;
        }
        drawScaledItem(graphics, VanillaStructureIcons.resolveItem(structureRegistryId), centerX, centerY, scale);
    }

    private void drawScaledItem(GuiGraphicsExtractor graphics, net.minecraft.world.item.ItemStack stack, int centerX, int centerY, float scale) {
        float half = 8.0f * scale;
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX - half, centerY - half);
        graphics.pose().scale(scale, scale);
        graphics.item(stack, 0, 0);
        graphics.pose().popMatrix();
    }

    private String formatEntryStatus(StructureEntry entry) {
        int dist = distanceBlocks(entry);
        String key = LootSyncManager.lootKey(this.dimensionId, entry);
        StructureAtlasConfig cfg = StructureAtlasConfig.get();
        boolean looted = cfg.isLooted(this.worldKey, key);
        if (looted) {
            String by = cfg.getLootedBy(this.worldKey, key);
            String tag = (by == null || by.isBlank()) ? " [LOOTED]" : " [LOOTED by " + by + "]";
            return String.format("%s (%d, %d, %d) - %dm%s",
                entry.displayName(), entry.x(), entry.y(), entry.z(), dist, tag);
        }
        return String.format("%s (%d, %d, %d) - %dm",
            entry.displayName(), entry.x(), entry.y(), entry.z(), dist);
    }

    private String buildInfoLine() {
        if (!this.hasActiveSeed) {
            return "Client-side mode: enter your world seed above and press Apply";
        }
        if (this.hovered != null && this.minecraft != null && this.minecraft.player != null) {
            return formatEntryStatus(this.hovered);
        }
        if (!this.statusFeedback.isEmpty()) {
            return this.statusFeedback;
        }
        if (this.selected != null) {
            return formatEntryStatus(this.selected);
        }
        int spanBlocks = (int) Math.round(this.mapW / this.zoom);
        return String.format("%d structures shown | View ~%d blocks wide (scroll or +/- to zoom)", countVisibleStructures(), spanBlocks);
    }

    private int distanceBlocks(StructureEntry entry) {
        if (this.minecraft == null || this.minecraft.player == null) return 0;
        double dx = entry.x() - this.minecraft.player.getX();
        double dz = entry.z() - this.minecraft.player.getZ();
        return (int) Math.round(Math.hypot(dx, dz));
    }

    private void renderBiomeTerrainBackground(GuiGraphicsExtractor graphics, double playerX, double playerZ) {
        // Crisp 2px cartographic tiles when settled, 4px while dragging; rendered in ONE GPU blit call
        int tilePx = this.dragging ? 4 : 2;
        int cols = (this.mapW + tilePx - 1) / tilePx;
        int rows = (this.mapH + tilePx - 1) / tilePx;
        int centerX = this.mapLeft + this.mapW / 2;
        int centerY = this.mapTop + this.mapH / 2;
        int originBlockX = (int) Math.round(playerX + (this.mapLeft - (centerX + this.panX)) / this.zoom);
        int originBlockZ = (int) Math.round(playerZ + (this.mapTop - (centerY + this.panZ)) / this.zoom);
        long zoomBits = Double.doubleToLongBits(this.zoom);

        boolean needsRequest = this.requestedTerrainTilePx != tilePx
            || this.requestedTerrainSeed != this.activeSeed
            || !this.requestedTerrainDim.equals(this.dimensionId)
            || this.requestedTerrainMapW != this.mapW
            || this.requestedTerrainMapH != this.mapH
            || this.requestedTerrainOriginX != originBlockX
            || this.requestedTerrainOriginZ != originBlockZ
            || this.requestedTerrainZoomBits != zoomBits;

        long now = System.nanoTime();
        boolean throttled = this.dragging
            && this.cachedTerrain != null
            && this.cachedTerrain.seed() == this.activeSeed
            && this.cachedTerrain.dim().equals(this.dimensionId)
            && (now - this.lastTerrainRequestNanos) < TERRAIN_DRAG_INTERVAL_NANOS;

        if (needsRequest && !throttled) {
            this.lastTerrainRequestNanos = now;
            this.requestedTerrainTilePx = tilePx;
            this.requestedTerrainSeed = this.activeSeed;
            this.requestedTerrainDim = this.dimensionId;
            this.requestedTerrainMapW = this.mapW;
            this.requestedTerrainMapH = this.mapH;
            this.requestedTerrainOriginX = originBlockX;
            this.requestedTerrainOriginZ = originBlockZ;
            this.requestedTerrainZoomBits = zoomBits;

            final long seedSnapshot = this.activeSeed;
            final String dimSnapshot = this.dimensionId;
            final int mapWSnapshot = this.mapW;
            final int mapHSnapshot = this.mapH;
            final double blocksPerTile = tilePx / this.zoom;
            final int gen = this.terrainGeneration.incrementAndGet();

            TERRAIN_EXECUTOR.execute(() -> {
                if (this.terrainGeneration.get() != gen) {
                    return;
                }
                int[] buffer = new int[cols * rows];
                ClientSeedStructureLocator.fillBiomeTileBuffer(
                    seedSnapshot,
                    dimSnapshot,
                    originBlockX,
                    originBlockZ,
                    blocksPerTile,
                    cols,
                    rows,
                    buffer
                );
                if (this.terrainGeneration.get() == gen) {
                    this.cachedTerrain = new TerrainSnapshot(
                        buffer, cols, rows, tilePx,
                        seedSnapshot, dimSnapshot, mapWSnapshot, mapHSnapshot,
                        originBlockX, originBlockZ, zoomBits
                    );
                }
            });
        }

        TerrainSnapshot snapshot = this.cachedTerrain;
        if (snapshot == null || snapshot.seed() != this.activeSeed || !snapshot.dim().equals(this.dimensionId)) {
            return;
        }

        if (snapshot != this.uploadedTerrain) {
            uploadTerrainSnapshot(snapshot);
            this.uploadedTerrain = snapshot;
        }

        if (this.terrainTexture == null) {
            return;
        }

        double snapshotZoom = Double.longBitsToDouble(snapshot.zoomBits());
        double scaleRatio = snapshotZoom > 0.0 ? (this.zoom / snapshotZoom) : 1.0;
        int drawX = this.mapLeft + (int) Math.round((snapshot.originX() - originBlockX) * this.zoom);
        int drawY = this.mapTop + (int) Math.round((snapshot.originZ() - originBlockZ) * this.zoom);
        int drawW = Math.max(1, (int) Math.round(snapshot.cols() * snapshot.tilePx() * scaleRatio));
        int drawH = Math.max(1, (int) Math.round(snapshot.rows() * snapshot.tilePx() * scaleRatio));

        graphics.blit(
            RenderPipelines.GUI_TEXTURED,
            TERRAIN_TEXTURE_ID,
            drawX,
            drawY,
            0.0f,
            0.0f,
            drawW,
            drawH,
            snapshot.cols(),
            snapshot.rows(),
            snapshot.cols(),
            snapshot.rows()
        );
    }

    private void uploadTerrainSnapshot(TerrainSnapshot snapshot) {
        if (this.minecraft == null) return;
        int sCols = snapshot.cols();
        int sRows = snapshot.rows();
        if (sCols <= 0 || sRows <= 0) return;

        if (this.terrainTexture == null || this.terrainTexW != sCols || this.terrainTexH != sRows) {
            releaseTerrainTexture();
            this.terrainTexture = new DynamicTexture("structureatlas_terrain", sCols, sRows, false);
            this.terrainTexW = sCols;
            this.terrainTexH = sRows;
            this.minecraft.getTextureManager().register(TERRAIN_TEXTURE_ID, this.terrainTexture);
        }

        NativeImage pixels = this.terrainTexture.getPixels();
        if (pixels == null) return;
        int[] colors = snapshot.colors();
        for (int row = 0; row < sRows; row++) {
            int rowOffset = row * sCols;
            for (int col = 0; col < sCols; col++) {
                pixels.setPixel(col, row, colors[rowOffset + col]);
            }
        }
        this.terrainTexture.upload();
    }

    private void releaseTerrainTexture() {
        if (this.terrainTexture != null) {
            if (this.minecraft != null) {
                this.minecraft.getTextureManager().release(TERRAIN_TEXTURE_ID);
            } else {
                this.terrainTexture.close();
            }
            this.terrainTexture = null;
            this.terrainTexW = 0;
            this.terrainTexH = 0;
            this.uploadedTerrain = null;
        }
    }

    private void drawPlayerMarker(GuiGraphicsExtractor graphics, int px, int pz, float yawDeg) {
        // Sleek directional player marker with soft cyan halo + black outline
        graphics.fill(px - 4, pz - 4, px + 5, pz + 5, 0x5522D3EE);
        graphics.fill(px - 3, pz - 3, px + 4, pz + 4, 0xFF0A0D12);
        graphics.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFFFFFFFF);
        graphics.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFF06B6D4);

        // Directional pointer tip matching player yaw (Minecraft 0 deg = South/+Z, 90 = West/-X)
        double rad = Math.toRadians(yawDeg);
        int tipX = px + (int) Math.round(-Math.sin(rad) * 5.0);
        int tipZ = pz + (int) Math.round(Math.cos(rad) * 5.0);
        graphics.fill(tipX - 1, tipZ - 1, tipX + 2, tipZ + 2, 0xFF0A0D12);
        graphics.fill(tipX, tipZ, tipX + 1, tipZ + 1, 0xFFFDE047);
    }

    private void drawWaypointBadge(GuiGraphicsExtractor graphics, int bx, int by) {
        // Crisp 5x5 gold/red waypoint indicator badge on active Xaero waypoints
        graphics.fill(bx - 1, by - 1, bx + 4, by + 4, 0xFF0A0D12);
        graphics.fill(bx, by, bx + 3, by + 3, 0xFFEF4444);
        graphics.fill(bx + 1, by + 1, bx + 2, by + 2, 0xFFFDE047);
    }

    private void drawLootedBadge(GuiGraphicsExtractor graphics, int bx, int by) {
        // Compact 6x6 emerald checkmark badge indicating a looted structure
        graphics.fill(bx, by, bx + 6, by + 6, 0xFF052E16);
        graphics.fill(bx + 1, by + 1, bx + 5, by + 5, 0xFF22C55E);
        graphics.fill(bx + 1, by + 3, bx + 2, by + 4, 0xFFFFFFFF);
        graphics.fill(bx + 2, by + 4, bx + 3, by + 5, 0xFFFFFFFF);
        graphics.fill(bx + 3, by + 3, bx + 4, by + 4, 0xFFFFFFFF);
        graphics.fill(bx + 4, by + 2, bx + 5, by + 3, 0xFFFFFFFF);
    }

    private void drawPinFrame(GuiGraphicsExtractor graphics, int x0, int y0, int size, int borderColor, int fillColor) {
        int x1 = x0 + size;
        int y1 = y0 + size;
        // Soft drop shadow beneath badge
        graphics.fill(x0 + 1, y1, x1 + 1, y1 + 1, 0x77000000);
        graphics.fill(x1, y0 + 1, x1 + 1, y1 + 1, 0x77000000);
        // Dark rounded-feel plate (cut 1px outer corners for sleeker look)
        graphics.fill(x0 + 1, y0, x1 - 1, y1, borderColor);
        graphics.fill(x0, y0 + 1, x1, y1 - 1, borderColor);
        graphics.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fillColor);
    }

    private void drawMapHudOverlays(GuiGraphicsExtractor graphics, int mouseX, int mouseY, double playerX, double playerZ, int visiblePinCount) {
        int centerX = this.mapLeft + this.mapW / 2;
        int centerY = this.mapTop + this.mapH / 2;

        // Subtle inner edge vignette for refined cartographic framing
        graphics.fill(this.mapLeft, this.mapTop, this.mapLeft + this.mapW, this.mapTop + 2, 0x44000000);
        graphics.fill(this.mapLeft, this.mapTop + this.mapH - 2, this.mapLeft + this.mapW, this.mapTop + this.mapH, 0x44000000);

        // Translucent N / S / W / E compass pills
        drawCompassTag(graphics, "N", centerX, this.mapTop + 3, 0xFFFDE047);
        drawCompassTag(graphics, "S", centerX, this.mapTop + this.mapH - 13, 0xFFD1D5DB);
        drawCompassTag(graphics, "W", this.mapLeft + 7, centerY - 5, 0xFFD1D5DB);
        drawCompassTag(graphics, "E", this.mapLeft + this.mapW - 8, centerY - 5, 0xFFD1D5DB);

        // Bottom-left: live cursor coordinates + cartographic scale bar
        int coordX;
        int coordZ;
        String coordPrefix;
        if (isInsideMap(mouseX, mouseY) && !(this.filterPanelOpen && isInsideFilterPanel(mouseX, mouseY))) {
            coordX = (int) Math.round(playerX + (mouseX - (centerX + this.panX)) / this.zoom);
            coordZ = (int) Math.round(playerZ + (mouseY - (centerY + this.panZ)) / this.zoom);
            coordPrefix = "";
        } else {
            coordX = (int) Math.floor(playerX);
            coordZ = (int) Math.floor(playerZ);
            coordPrefix = "You ";
        }
        String coordLabel = coordPrefix + "X " + coordX + ", Z " + coordZ;
        int pillW = this.font.width(coordLabel) + 8;
        int pillX = this.mapLeft + 5;
        int pillY = this.mapTop + this.mapH - 16;
        graphics.fill(pillX, pillY, pillX + pillW, pillY + 12, 0xAA0B0F15);
        graphics.text(this.font, coordLabel, pillX + 4, pillY + 2, 0xFFE5E7EB, false);

        // Dynamic cartographic scale bar right beside the coordinate pill
        int[] niceBlocks = new int[] { 64, 128, 256, 500, 1000, 2000, 5000, 10000, 20000 };
        int scaleBlocks = 500;
        for (int candidate : niceBlocks) {
            double pxLen = candidate * this.zoom;
            if (pxLen >= 28.0 && pxLen <= 84.0) {
                scaleBlocks = candidate;
                break;
            }
        }
        int barPx = Math.clamp((int) Math.round(scaleBlocks * this.zoom), 24, 88);
        String scaleLabel = scaleBlocks >= 1000 && (scaleBlocks % 1000 == 0)
            ? (scaleBlocks / 1000) + "km"
            : scaleBlocks + "m";
        int scaleW = Math.max(barPx + 8, this.font.width(scaleLabel) + 10);
        int scaleX = pillX + pillW + 4;
        if (scaleX + scaleW < this.mapLeft + this.mapW - 64) {
            graphics.fill(scaleX, pillY, scaleX + scaleW, pillY + 12, 0xAA0B0F15);
            int lineY = pillY + 9;
            int lineX = scaleX + 4;
            graphics.fill(lineX, lineY, lineX + barPx, lineY + 1, 0xFFE5E7EB);
            graphics.fill(lineX, lineY - 2, lineX + 1, lineY + 1, 0xFFE5E7EB);
            graphics.fill(lineX + barPx - 1, lineY - 2, lineX + barPx, lineY + 1, 0xFFE5E7EB);
            graphics.text(this.font, scaleLabel, lineX + 2, pillY + 1, 0xFFCBD5E1, false);
        }

        // Bottom-right: compact visible structure count pill
        if (this.hasActiveSeed) {
            String countLabel = visiblePinCount + " pins";
            int cw = this.font.width(countLabel) + 8;
            int cx = this.mapLeft + this.mapW - cw - 5;
            graphics.fill(cx, pillY, cx + cw, pillY + 12, 0xAA0B0F15);
            graphics.text(this.font, countLabel, cx + 4, pillY + 2, 0xFFCBD5E1, false);
        }
    }

    private void drawCompassTag(GuiGraphicsExtractor graphics, String letter, int centerX, int y, int color) {
        int w = this.font.width(letter) + 4;
        int x0 = centerX - w / 2;
        graphics.fill(x0, y, x0 + w, y + 10, 0x990B0F15);
        graphics.text(this.font, letter, x0 + 2, y + 1, color, false);
    }

    private void drawHoverTooltipCard(GuiGraphicsExtractor graphics, StructureEntry entry, int anchorX, int anchorY) {
        int dist = distanceBlocks(entry);
        String titleLine = entry.displayName();
        String coordLine = String.format("X %d, Y %d, Z %d  (%dm)", entry.x(), entry.y(), entry.z(), dist);
        String key = LootSyncManager.lootKey(this.dimensionId, entry);
        boolean looted = StructureAtlasConfig.get().isLooted(this.worldKey, key);
        String lootLine = "";
        if (looted) {
            String by = StructureAtlasConfig.get().getLootedBy(this.worldKey, key);
            lootLine = (by == null || by.isBlank()) ? "Looted" : "Looted by " + by;
        }

        int maxW = Math.max(this.font.width(titleLine), this.font.width(coordLine));
        if (!lootLine.isEmpty()) {
            maxW = Math.max(maxW, this.font.width(lootLine));
        }
        int boxW = maxW + 12;
        int boxH = lootLine.isEmpty() ? 25 : 35;

        int tx = anchorX + 10;
        int ty = anchorY - boxH - 6;
        if (tx + boxW > this.mapLeft + this.mapW - 4) {
            tx = anchorX - boxW - 10;
        }
        int maxTx = Math.max(this.mapLeft + 4, this.mapLeft + this.mapW - boxW - 4);
        tx = Math.clamp(tx, this.mapLeft + 4, maxTx);
        if (ty < this.mapTop + 4) {
            ty = anchorY + 10;
        }
        int maxTy = Math.max(this.mapTop + 4, this.mapTop + this.mapH - boxH - 4);
        ty = Math.clamp(ty, this.mapTop + 4, maxTy);

        // Sleek dark-glass card with gold/emerald accent border
        int border = looted ? 0xFF22C55E : 0xFFE5C158;
        graphics.fill(tx - 1, ty - 1, tx + boxW + 1, ty + boxH + 1, border);
        graphics.fill(tx, ty, tx + boxW, ty + boxH, 0xEE0D1117);
        graphics.text(this.font, titleLine, tx + 6, ty + 4, 0xFFFFFFFF, false);
        graphics.text(this.font, coordLine, tx + 6, ty + 14, 0xFFCBD5E1, false);
        if (!lootLine.isEmpty()) {
            graphics.text(this.font, lootLine, tx + 6, ty + 24, 0xFF4ADE80, false);
        }
    }

    private void renderMapContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        double playerX = this.minecraft.player.getX();
        double playerZ = this.minecraft.player.getZ();
        int centerX = this.mapLeft + this.mapW / 2;
        int centerY = this.mapTop + this.mapH / 2;

        // 1. Live client-side detailed biome map background when seed is active, or vanilla list texture before seed
        if (this.hasActiveSeed) {
            renderBiomeTerrainBackground(graphics, playerX, playerZ);
        } else {
            graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                VanillaUiTheme.MENU_LIST_BACKGROUND,
                this.mapLeft,
                this.mapTop,
                0.0f,
                0.0f,
                this.mapW,
                this.mapH,
                32,
                32
            );
        }

        // 2. Subtle coordinate grid (adapts cleanly from 64m close-up to 4096m far-out view)
        if (StructureAtlasConfig.get().showChunkGrid) {
            int blockStep = this.zoom >= 0.35 ? 64
                : (this.zoom >= 0.14 ? 256
                : (this.zoom >= 0.05 ? 512
                : (this.zoom >= 0.02 ? 2048 : 4096)));
            double pixelStep = blockStep * this.zoom;
            if (pixelStep >= 20.0) {
                int gridColor = 0x1AFFFFFF;
                double originX = centerX + this.panX - playerX * this.zoom;
                double originZ = centerY + this.panZ - playerZ * this.zoom;
                double startX = originX + Math.floor((this.mapLeft - originX) / pixelStep) * pixelStep;
                double startZ = originZ + Math.floor((this.mapTop - originZ) / pixelStep) * pixelStep;
                for (double x = startX; x <= this.mapLeft + this.mapW; x += pixelStep) {
                    int ix = (int) Math.round(x);
                    graphics.fill(ix, this.mapTop, ix + 1, this.mapTop + this.mapH, gridColor);
                }
                for (double z = startZ; z <= this.mapTop + this.mapH; z += pixelStep) {
                    int iz = (int) Math.round(z);
                    graphics.fill(this.mapLeft, iz, this.mapLeft + this.mapW, iz + 1, gridColor);
                }
            }
        }

        // 3. Directional player marker
        int px = (int) Math.round(centerX + this.panX);
        int pz = (int) Math.round(centerY + this.panZ);
        drawPlayerMarker(graphics, px, pz, this.minecraft.player.getYRot());

        if (!this.hasActiveSeed) {
            String msg = "Enter your world seed above and click Apply";
            String sub = String.format("Player: %d, %d  |  Dimension: %s",
                (int) Math.floor(playerX), (int) Math.floor(playerZ), this.dimensionId);
            int msgW = this.font.width(msg);
            int subW = this.font.width(sub);
            graphics.text(this.font, msg, centerX - msgW / 2, centerY - 22, 0xFFE4E7EC, true);
            graphics.text(this.font, sub, centerX - subW / 2, centerY + 14, 0xFFA4ACB8, true);
            drawMapHudOverlays(graphics, mouseX, mouseY, playerX, playerZ, 0);
            return;
        }

        String query = this.searchBox != null ? this.searchBox.getValue().trim().toLowerCase() : "";
        boolean pointerOverFilter = this.filterPanelOpen && isInsideFilterPanel(mouseX, mouseY);
        boolean canHover = !pointerOverFilter && isInsideMap(mouseX, mouseY);

        // First identify the single closest hovered pin so hover popups & highlights are crisp
        StructureEntry bestHover = null;
        double bestHoverDistSq = 81.0; // 9px radius
        int bestHoverSx = 0;
        int bestHoverSy = 0;
        if (canHover) {
            for (StructureEntry entry : this.structures) {
                if (!isEntryVisible(entry, query)) continue;
                int sx = (int) Math.round(centerX + this.panX + (entry.x() - playerX) * this.zoom);
                int sy = (int) Math.round(centerY + this.panZ + (entry.z() - playerZ) * this.zoom);
                if (sx < this.mapLeft - 10 || sx > this.mapLeft + this.mapW + 10
                    || sy < this.mapTop - 10 || sy > this.mapTop + this.mapH + 10) {
                    continue;
                }
                double dx = mouseX - sx;
                double dy = mouseY - sy;
                double dSq = dx * dx + dy * dy;
                if (dSq < bestHoverDistSq) {
                    bestHoverDistSq = dSq;
                    bestHover = entry;
                    bestHoverSx = sx;
                    bestHoverSy = sy;
                }
            }
        }
        this.hovered = bestHover;

        // Compact adaptive icon sizing + screen-space decluttering so far-out zoom stays 60+ FPS
        boolean farZoom = this.zoom < 0.035;
        int baseBadgeSize = farZoom ? 10 : 12;
        float baseItemScale = farZoom ? 0.50f : 0.625f;
        int cellSize = farZoom ? 9 : 7;
        int gridCols = Math.max(1, (this.mapW + 20) / cellSize + 1);
        int gridRows = Math.max(1, (this.mapH + 20) / cellSize + 1);
        boolean[] occupied = new boolean[gridCols * gridRows];
        int visiblePins = 0;
        int selectedSx = 0;
        int selectedSy = 0;
        boolean drawSelectedOnTop = false;

        for (StructureEntry entry : this.structures) {
            if (!isEntryVisible(entry, query)) {
                continue;
            }
            int sx = (int) Math.round(centerX + this.panX + (entry.x() - playerX) * this.zoom);
            int sy = (int) Math.round(centerY + this.panZ + (entry.z() - playerZ) * this.zoom);
            if (sx < this.mapLeft - 10 || sx > this.mapLeft + this.mapW + 10
                || sy < this.mapTop - 10 || sy > this.mapTop + this.mapH + 10) {
                continue;
            }
            visiblePins++;

            if (entry.equals(this.selected)) {
                selectedSx = sx;
                selectedSy = sy;
                drawSelectedOnTop = true;
                continue;
            }
            if (entry.equals(this.hovered)) {
                continue;
            }

            int gx = (sx - (this.mapLeft - 10)) / cellSize;
            int gy = (sy - (this.mapTop - 10)) / cellSize;
            if (gx >= 0 && gx < gridCols && gy >= 0 && gy < gridRows) {
                int cellIdx = gy * gridCols + gx;
                if (occupied[cellIdx]) {
                    continue;
                }
                occupied[cellIdx] = true;
            }

            drawStructurePin(graphics, entry, sx, sy, baseBadgeSize, baseItemScale, false, false);
        }

        if (drawSelectedOnTop && this.selected != null) {
            drawStructurePin(graphics, this.selected, selectedSx, selectedSy, 16, 0.8125f, true, this.selected.equals(this.hovered));
        }
        if (this.hovered != null && !this.hovered.equals(this.selected)) {
            drawStructurePin(graphics, this.hovered, bestHoverSx, bestHoverSy, 14, 0.75f, false, true);
        }

        // 4. Cartographic HUD overlays (compass, live coordinates, scale bar, pin count)
        drawMapHudOverlays(graphics, mouseX, mouseY, playerX, playerZ, visiblePins);

        // 5. Floating hover tooltip card drawn cleanly on top of pins
        if (this.hovered != null) {
            drawHoverTooltipCard(graphics, this.hovered, bestHoverSx, bestHoverSy);
        }
    }

    private void drawStructurePin(
        GuiGraphicsExtractor graphics,
        StructureEntry entry,
        int sx,
        int sy,
        int badgeSize,
        float itemScale,
        boolean isSelected,
        boolean isHovered
    ) {
        boolean isLooted = isEntryLooted(entry);
        int slotX = sx - badgeSize / 2;
        int slotY = sy - badgeSize / 2;

        int borderColor = isSelected ? 0xFFFACC15
            : (isHovered ? 0xFFE5C158
            : (isLooted ? 0xFF22C55E : 0xFF475569));
        int fillColor = isSelected ? 0xEE1E2633 : (isLooted ? 0xCC0D1812 : 0xCC11161D);

        drawPinFrame(graphics, slotX, slotY, badgeSize, borderColor, fillColor);
        drawStructureIcon(graphics, entry.registryId(), sx, sy, itemScale);

        if (isLooted) {
            graphics.fill(slotX + 1, slotY + 1, slotX + badgeSize - 1, slotY + badgeSize - 1, 0x55000000);
            drawLootedBadge(graphics, slotX - 2, slotY - 2);
        }

        String wpKey = entry.registryId() + "@" + entry.x() + "," + entry.z();
        if (this.activeWaypointIds.contains(wpKey)) {
            drawWaypointBadge(graphics, slotX + badgeSize - 2, slotY - 1);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.seedBox != null && this.seedBox.isFocused()
            && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            applySeedInput();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();

        if (event.button() == 0 && this.filterPanelOpen && isInsideFilterPanel(mouseX, mouseY)) {
            return handleFilterPanelClick(mouseX, mouseY);
        }

        if (event.button() == 0 && isInsideMap(mouseX, mouseY) && this.minecraft != null && this.minecraft.player != null) {
            if (this.hasActiveSeed) {
                double playerX = this.minecraft.player.getX();
                double playerZ = this.minecraft.player.getZ();
                int centerX = this.mapLeft + this.mapW / 2;
                int centerY = this.mapTop + this.mapH / 2;
                String query = this.searchBox != null ? this.searchBox.getValue().trim().toLowerCase() : "";

                StructureEntry closest = null;
                double closestDistSq = 81.0; // 9px click radius
                for (StructureEntry entry : this.structures) {
                    if (!isEntryVisible(entry, query)) {
                        continue;
                    }
                    double sx = centerX + this.panX + (entry.x() - playerX) * this.zoom;
                    double sy = centerY + this.panZ + (entry.z() - playerZ) * this.zoom;
                    double dx = mouseX - sx;
                    double dy = mouseY - sy;
                    double dSq = dx * dx + dy * dy;
                    if (dSq < closestDistSq) {
                        closestDistSq = dSq;
                        closest = entry;
                    }
                }
                if (closest != null) {
                    this.selected = closest;
                    this.statusFeedback = "";
                    this.minecraft.getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1f)
                    );
                    updateActionButtons();
                    return true;
                }
            }
            this.dragging = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean handleFilterPanelClick(double mouseX, double mouseY) {
        int allX = this.filterLeft + FILTER_PANEL_W - 66;
        int noneX = this.filterLeft + FILTER_PANEL_W - 36;
        int btnY = this.filterTop + 5;

        if (mouseY >= btnY && mouseY <= btnY + 13) {
            if (mouseX >= allX && mouseX <= allX + 26) {
                List<String> keys = this.filterOptions.stream().map(FilterOption::key).toList();
                StructureAtlasConfig.get().setStructureTypesEnabled(keys, true);
                refreshFilterButtonLabel();
                playClickSound();
                return true;
            }
            if (mouseX >= noneX && mouseX <= noneX + 30) {
                List<String> keys = this.filterOptions.stream().map(FilterOption::key).toList();
                StructureAtlasConfig.get().setStructureTypesEnabled(keys, false);
                this.selected = null;
                updateActionButtons();
                refreshFilterButtonLabel();
                playClickSound();
                return true;
            }
        }

        int hideRowY = this.filterTop + 21;
        if (mouseY >= hideRowY && mouseY <= hideRowY + 15) {
            StructureAtlasConfig.get().toggleHideLooted();
            if (this.selected != null && StructureAtlasConfig.get().hideLootedStructures && isEntryLooted(this.selected)) {
                this.selected = null;
                updateActionButtons();
            }
            refreshFilterButtonLabel();
            playClickSound();
            return true;
        }

        int shareRowY = this.filterTop + 38;
        if (mouseY >= shareRowY && mouseY <= shareRowY + 15) {
            StructureAtlasConfig.get().toggleShareLootedToServer();
            this.statusFeedback = StructureAtlasConfig.get().shareLootedToServer
                ? "Auto-sharing looted marks in server chat: ON"
                : "Auto-sharing looted marks in server chat: OFF";
            playClickSound();
            return true;
        }

        int listTop = this.filterTop + FILTER_LIST_TOP_OFFSET;
        int listBottom = this.filterTop + this.filterH - 6;
        if (mouseY >= listTop && mouseY < listBottom) {
            int row = (int) ((mouseY - listTop) / FILTER_ROW_H);
            int idx = row + this.filterScrollOffset;
            if (idx >= 0 && idx < this.filterOptions.size()) {
                FilterOption opt = this.filterOptions.get(idx);
                StructureAtlasConfig.get().toggleStructureType(opt.key());
                if (this.selected != null && !StructureAtlasConfig.get().isStructureEnabled(filterKeyFor(this.selected.registryId()))) {
                    this.selected = null;
                    updateActionButtons();
                }
                refreshFilterButtonLabel();
                playClickSound();
                return true;
            }
        }
        return true;
    }

    private void playClickSound() {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f)
            );
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.dragging && event.button() == 0) {
            this.panX += dragX;
            this.panZ += dragY;
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean wasDragging = this.dragging;
        this.dragging = false;
        if (wasDragging && this.hasActiveSeed) {
            ensureStructuresCoverViewport(false);
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.filterPanelOpen && isInsideFilterPanel(mouseX, mouseY)) {
            int listH = Math.max(FILTER_ROW_H, this.filterH - (FILTER_LIST_TOP_OFFSET + 6));
            int visibleRows = Math.max(1, listH / FILTER_ROW_H);
            int maxScroll = Math.max(0, this.filterOptions.size() - visibleRows);
            this.filterScrollOffset = Math.clamp(this.filterScrollOffset - (scrollY > 0 ? 1 : -1), 0, maxScroll);
            return true;
        }
        if (isInsideMap(mouseX, mouseY)) {
            adjustZoom(scrollY > 0 ? 1.22 : 0.80);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private boolean isInsideMap(double x, double y) {
        return x >= this.mapLeft && x <= this.mapLeft + this.mapW
            && y >= this.mapTop && y <= this.mapTop + this.mapH;
    }

    private boolean isInsideFilterPanel(double x, double y) {
        return x >= this.filterLeft && x <= this.filterLeft + FILTER_PANEL_W
            && y >= this.filterTop && y <= this.filterTop + this.filterH;
    }

    @Override
    public void removed() {
        this.scanGeneration.incrementAndGet();
        this.terrainGeneration.incrementAndGet();
        releaseTerrainTexture();
        StructureAtlasClient.setActiveMapScreen(null);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
