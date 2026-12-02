package com.structureatlas.client.ui;

import com.structureatlas.StructureAtlasMod;
import com.structureatlas.config.StructureAtlasConfig;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.util.Optional;

/**
 * 100% Vanilla Minecraft asset registry + automatic Dark Mode resource pack detector.
 *
 * Every panel, slot, separator, icon, and list background is drawn directly from
 * Minecraft's built-in sprites & textures—never custom PNGs—so Dark Mode packs
 * (Default Dark Mode, Vanilla Tweaks Dark UI, Darkmode Everywhere) restyle the entire
 * mod natively. Whenever the screen opens, we probe the active pack's popup/background
 * pixel luminance to automatically adapt label ink colors.
 */
public final class VanillaUiTheme {
    private VanillaUiTheme() {}

    // Official Vanilla GUI sprites (blitSprite)
    public static final ResourceLocation POPUP_BG_SPRITE =
        ResourceLocation.withDefaultNamespace("popup/background");
    public static final ResourceLocation SLOT_FRAME_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/slot_frame");
    public static final ResourceLocation SCROLLER_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/scroller");
    public static final ResourceLocation SCROLLER_BG_SPRITE =
        ResourceLocation.withDefaultNamespace("widget/scroller_background");
    public static final ResourceLocation SEARCH_ICON_SPRITE =
        ResourceLocation.withDefaultNamespace("icon/search");
    public static final ResourceLocation CARTOGRAPHY_MAP_SPRITE =
        ResourceLocation.withDefaultNamespace("container/cartography_table/map");

    // Official Vanilla GUI textures (blit)
    public static final ResourceLocation MENU_LIST_BACKGROUND =
        ResourceLocation.withDefaultNamespace("textures/gui/menu_list_background.png");
    public static final ResourceLocation HEADER_SEPARATOR =
        ResourceLocation.withDefaultNamespace("textures/gui/header_separator.png");
    public static final ResourceLocation FOOTER_SEPARATOR =
        ResourceLocation.withDefaultNamespace("textures/gui/footer_separator.png");

    private static final ResourceLocation PROBE_TEXTURE =
        ResourceLocation.withDefaultNamespace("textures/gui/sprites/popup/background.png");
    private static final ResourceLocation FALLBACK_PROBE_TEXTURE =
        ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");

    private static boolean darkPackDetected = false;

    public static boolean isDarkResourcePack() {
        return StructureAtlasConfig.get().autoDetectDarkModeResourcePack && darkPackDetected;
    }

    public static int titleTextColor() {
        return isDarkResourcePack() ? 0xFFE4E7EC : 0xFF404040;
    }

    public static int mutedTextColor() {
        return isDarkResourcePack() ? 0xFFA4ACB8 : 0xFF5A5A5A;
    }

    public static int dividerColor() {
        return isDarkResourcePack() ? 0xFF3A3F47 : 0xFF8B8B8B;
    }

    public static int gridLineColor() {
        return isDarkResourcePack() ? 0x26FFFFFF : 0x24FFFFFF;
    }

    public static int mapBackdropColor() {
        return isDarkResourcePack() ? 0xFF14181E : 0xFF1C232C;
    }

    public static int mapBevelDarkColor() {
        return 0xFF0A0D12;
    }

    public static int mapBevelLightColor() {
        return isDarkResourcePack() ? 0xFF3E4550 : 0xFF70757D;
    }

    public static void refresh(ResourceManager resourceManager) {
        darkPackDetected = detectDarkUiPack(resourceManager);
        StructureAtlasMod.LOGGER.debug(
            "VanillaUiTheme refreshed (darkPackDetected={})", darkPackDetected
        );
    }

    private static boolean detectDarkUiPack(ResourceManager manager) {
        Optional<Resource> res = manager.getResource(PROBE_TEXTURE);
        if (res.isEmpty()) {
            res = manager.getResource(FALLBACK_PROBE_TEXTURE);
        }
        if (res.isEmpty()) {
            return false;
        }

        try (InputStream in = res.get().open(); NativeImage image = NativeImage.read(in)) {
            int cx = image.getWidth() / 2;
            int cy = image.getHeight() / 2;
            // NativeImage#getPixelRGBA returns packed ABGR (0xAABBGGRR) in 1.21.1
            int abgr = image.getPixelRGBA(cx, cy);
            int r = abgr & 0xFF;
            int g = (abgr >> 8) & 0xFF;
            int b = (abgr >> 16) & 0xFF;
            double luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
            return luminance < 0.42;
        } catch (Exception e) {
            return false;
        }
    }
}
