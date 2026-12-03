package com.structureatlas.client.ui;

import com.structureatlas.config.StructureAtlasConfig;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Compact vanilla-styled configuration screen for Structure Atlas.
 * Accessible via Mod Menu / NeoForge Mods config button or the /structureatlas command.
 */
public final class StructureAtlasConfigScreen extends Screen {
    private static final int[] SCAN_RADIUS_PRESETS = {32, 64, 96, 128, 192, 256, 512};
    private static final String[] COPY_FORMATS = {"xyz", "tp", "xaero"};

    private final Screen parent;

    private Button requireShiftBtn;
    private Button scanRadiusBtn;
    private Button copyFormatBtn;
    private Button chunkGridBtn;
    private Button autoDarkModeBtn;
    private Button tempXaeroBtn;
    private Button hideLootedBtn;
    private Button shareLootedBtn;

    public StructureAtlasConfigScreen(Screen parent) {
        super(Component.translatable("screen.structureatlas.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();

        int colWidth = 154;
        int gap = 8;
        int leftX = this.width / 2 - colWidth - gap / 2;
        int rightX = this.width / 2 + gap / 2;
        int startY = Math.max(46, this.height / 2 - 64);
        int rowStep = 24;

        StructureAtlasConfig cfg = StructureAtlasConfig.get();

        this.requireShiftBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.require_shift", cfg.requireShiftModifier),
            btn -> {
                cfg.requireShiftModifier = !cfg.requireShiftModifier;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(leftX, startY, colWidth, 20).build());

        this.scanRadiusBtn = this.addRenderableWidget(Button.builder(
            radiusLabel(cfg.scanRadiusChunks),
            btn -> {
                cfg.scanRadiusChunks = nextRadius(cfg.scanRadiusChunks);
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(rightX, startY, colWidth, 20).build());

        this.copyFormatBtn = this.addRenderableWidget(Button.builder(
            formatLabel(cfg.copyFormat),
            btn -> {
                cfg.copyFormat = nextFormat(cfg.copyFormat);
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(leftX, startY + rowStep, colWidth, 20).build());

        this.chunkGridBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.chunk_grid", cfg.showChunkGrid),
            btn -> {
                cfg.showChunkGrid = !cfg.showChunkGrid;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(rightX, startY + rowStep, colWidth, 20).build());

        this.autoDarkModeBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.auto_dark_mode", cfg.autoDetectDarkModeResourcePack),
            btn -> {
                cfg.autoDetectDarkModeResourcePack = !cfg.autoDetectDarkModeResourcePack;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(leftX, startY + rowStep * 2, colWidth, 20).build());

        this.tempXaeroBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.temp_xaero", cfg.temporaryXaeroWaypoints),
            btn -> {
                cfg.temporaryXaeroWaypoints = !cfg.temporaryXaeroWaypoints;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(rightX, startY + rowStep * 2, colWidth, 20).build());

        this.hideLootedBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.hide_looted", cfg.hideLootedStructures),
            btn -> {
                cfg.hideLootedStructures = !cfg.hideLootedStructures;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(leftX, startY + rowStep * 3, colWidth, 20).build());

        this.shareLootedBtn = this.addRenderableWidget(Button.builder(
            boolLabel("screen.structureatlas.config.share_looted", cfg.shareLootedToServer),
            btn -> {
                cfg.shareLootedToServer = !cfg.shareLootedToServer;
                StructureAtlasConfig.save();
                refreshLabels();
            }
        ).bounds(rightX, startY + rowStep * 3, colWidth, 20).build());

        int bottomY = startY + rowStep * 4 + 10;
        this.addRenderableWidget(Button.builder(
            Component.translatable("screen.structureatlas.config.reset"),
            btn -> {
                cfg.resetDefaults();
                refreshLabels();
            }
        ).bounds(leftX, bottomY, colWidth, 20).build());

        this.addRenderableWidget(Button.builder(
            Component.translatable("screen.structureatlas.config.done"),
            btn -> onClose()
        ).bounds(rightX, bottomY, colWidth, 20).build());
    }

    private void refreshLabels() {
        StructureAtlasConfig cfg = StructureAtlasConfig.get();
        this.requireShiftBtn.setMessage(boolLabel("screen.structureatlas.config.require_shift", cfg.requireShiftModifier));
        this.scanRadiusBtn.setMessage(radiusLabel(cfg.scanRadiusChunks));
        this.copyFormatBtn.setMessage(formatLabel(cfg.copyFormat));
        this.chunkGridBtn.setMessage(boolLabel("screen.structureatlas.config.chunk_grid", cfg.showChunkGrid));
        this.autoDarkModeBtn.setMessage(boolLabel("screen.structureatlas.config.auto_dark_mode", cfg.autoDetectDarkModeResourcePack));
        this.tempXaeroBtn.setMessage(boolLabel("screen.structureatlas.config.temp_xaero", cfg.temporaryXaeroWaypoints));
        this.hideLootedBtn.setMessage(boolLabel("screen.structureatlas.config.hide_looted", cfg.hideLootedStructures));
        this.shareLootedBtn.setMessage(boolLabel("screen.structureatlas.config.share_looted", cfg.shareLootedToServer));
    }

    private static Component boolLabel(String key, boolean value) {
        String stateKey = value ? "screen.structureatlas.toggle_on" : "screen.structureatlas.toggle_off";
        return Component.translatable(key).append(": ").append(Component.translatable(stateKey));
    }

    private static Component radiusLabel(int chunks) {
        return Component.translatable("screen.structureatlas.config.scan_radius")
            .append(": " + chunks + "c");
    }

    private static Component formatLabel(String format) {
        String display = switch (format == null ? "xyz" : format.toLowerCase()) {
            case "tp" -> "/tp";
            case "xaero" -> "Xaero";
            default -> "XYZ";
        };
        return Component.translatable("screen.structureatlas.config.copy_format")
            .append(": " + display);
    }

    private static int nextRadius(int current) {
        for (int preset : SCAN_RADIUS_PRESETS) {
            if (preset > current) {
                return preset;
            }
        }
        return SCAN_RADIUS_PRESETS[0];
    }

    private static String nextFormat(String current) {
        for (int i = 0; i < COPY_FORMATS.length; i++) {
            if (COPY_FORMATS[i].equalsIgnoreCase(current)) {
                return COPY_FORMATS[(i + 1) % COPY_FORMATS.length];
            }
        }
        return COPY_FORMATS[0];
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.text(this.font, this.title, (this.width - this.font.width(this.title)) / 2, 20, 0xFFFFFFFF, true);
    }

    @Override
    public void onClose() {
        StructureAtlasConfig.save();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }
}
