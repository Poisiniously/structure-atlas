package com.structureatlas.client.compat;

import com.structureatlas.StructureAtlasMod;
import com.structureatlas.client.world.StructureEntry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Soft integration bridge for Xaero's Minimap.
 * Uses reflection against modern Xaero's Minimap (BuiltInHudModules.MINIMAP -> MinimapSession
 * -> WorldManager -> WaypointSet) with a clean fallback to Xaero's chat waypoint share
 * protocol if Xaero internals change across snapshots.
 */
public final class XaeroWaypointBridge {
    private XaeroWaypointBridge() {}

    public static boolean isXaeroLoaded() {
        return FabricLoader.getInstance().isModLoaded("xaerominimap")
            || FabricLoader.getInstance().isModLoaded("xaerominimapfair");
    }

    public static boolean addWaypoint(StructureEntry entry, String dimensionId, boolean temporary) {
        Minecraft client = Minecraft.getInstance();
        if (!isXaeroLoaded()) {
            notifyPlayer(client, "Xaero's Minimap is not installed; coordinates copied instead.");
            return false;
        }

        try {
            if (tryAddViaModernHudModule(entry, temporary)) {
                notifyPlayer(client, "Added Xaero waypoint: " + entry.displayName()
                    + " (" + entry.x() + ", " + entry.y() + ", " + entry.z() + ")");
                return true;
            }
        } catch (Throwable t) {
            StructureAtlasMod.LOGGER.warn("Modern Xaero waypoint bridge fallback triggered: {}", t.getMessage());
        }

        String dimTag = resolveXaeroDimTag(dimensionId);
        String shareLine = String.format(
            "xaero-waypoint:%s:%s:%d:%d:%d:%d:false:0:%s",
            entry.displayName().replace(':', '-'),
            entry.symbol(),
            entry.x(),
            entry.y(),
            entry.z(),
            entry.xaeroColorIndex(),
            dimTag
        );
        return addClientChatMessage(client, Component.literal(shareLine));
    }

    public static String resolveXaeroDimTag(String dimensionId) {
        if (dimensionId == null) return "Internal-overworld-waypoints";
        String lower = dimensionId.toLowerCase();
        if (lower.contains("nether")) return "Internal-the-nether-waypoints";
        if (lower.contains("end")) return "Internal-the-end-waypoints";
        return "Internal-overworld-waypoints";
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean tryAddViaModernHudModule(StructureEntry entry, boolean temporary) throws Exception {
        Class<?> modulesClass = Class.forName("xaero.hud.minimap.BuiltInHudModules");
        Object minimapModule = modulesClass.getField("MINIMAP").get(null);
        Object session = minimapModule.getClass().getMethod("getCurrentSession").invoke(minimapModule);
        if (session == null) return false;

        Object worldManager = session.getClass().getMethod("getWorldManager").invoke(session);
        Object currentWorld = worldManager.getClass().getMethod("getCurrentWorld").invoke(worldManager);
        if (currentWorld == null) return false;

        Object currentSet = currentWorld.getClass().getMethod("getCurrentWaypointSet").invoke(currentWorld);
        if (currentSet == null) return false;

        Class<?> waypointClass = Class.forName("xaero.common.minimap.waypoints.Waypoint");
        Class<?> colorClass = Class.forName("xaero.hud.minimap.waypoint.WaypointColor");
        Class<?> purposeClass = Class.forName("xaero.hud.minimap.waypoint.WaypointPurpose");

        Object colorEnum = colorClass.getMethod("fromIndex", int.class).invoke(null, entry.xaeroColorIndex());
        Object purposeEnum = Enum.valueOf((Class<Enum>) purposeClass, "NORMAL");

        Constructor<?> ctor = waypointClass.getConstructor(
            int.class, int.class, int.class,
            String.class, String.class,
            colorClass, purposeClass, boolean.class
        );
        Object waypoint = ctor.newInstance(
            entry.x(), entry.y(), entry.z(),
            entry.displayName(),
            entry.symbol(),
            colorEnum,
            purposeEnum,
            temporary
        );

        Method addMethod = currentSet.getClass().getMethod("add", waypointClass);
        addMethod.invoke(currentSet, waypoint);

        Object worldManagerIO = session.getClass().getMethod("getWorldManagerIO").invoke(session);
        worldManagerIO.getClass().getMethod("saveWorld", currentWorld.getClass()).invoke(worldManagerIO, currentWorld);
        return true;
    }

    public static void notifyOverlay(Minecraft client, String message) {
        notifyPlayer(client, message);
    }

    private static void notifyPlayer(Minecraft client, String message) {
        if (client.gui == null) return;
        Component text = Component.literal(message);
        try {
            Object hud = resolveHudTarget(client.gui);
            hud.getClass().getMethod("setOverlayMessage", Component.class, boolean.class)
                .invoke(hud, text, false);
        } catch (Throwable ignored) {
            addClientChatMessage(client, text);
        }
    }

    private static boolean addClientChatMessage(Minecraft client, Component text) {
        if (client.gui == null) return false;
        try {
            Object hud = resolveHudTarget(client.gui);
            Object chat = hud.getClass().getMethod("getChat").invoke(hud);
            chat.getClass().getMethod("addMessage", Component.class).invoke(chat, text);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object resolveHudTarget(Object gui) {
        try {
            return gui.getClass().getField("hud").get(gui);
        } catch (Throwable ignored) {
            return gui;
        }
    }
}
