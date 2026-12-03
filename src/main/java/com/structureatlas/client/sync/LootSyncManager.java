package com.structureatlas.client.sync;

import com.structureatlas.StructureAtlasMod;
import com.structureatlas.client.StructureAtlasClient;
import com.structureatlas.client.compat.XaeroWaypointBridge;
import com.structureatlas.client.world.StructureEntry;
import com.structureatlas.config.StructureAtlasConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Client-to-client looted structure synchronization over standard multiplayer chat.
 * Works on ANY server (Vanilla, Paper, Spigot, Fabric, NeoForge, Realms) without requiring
 * any server-side mod—whenever two or more players have Structure Atlas installed,
 * marking or unmarking a structure as looted automatically updates every teammate's map.
 */
public final class LootSyncManager {
    private static final Pattern SINGLE_TOKEN = Pattern.compile("#sa([01]):([a-z0-9_:\\-|,]+)");
    private static final Pattern BATCH_TOKEN = Pattern.compile("#sab:([a-z0-9_:\\-|,;]+)");
    private static final Pattern CHAT_SENDER_PREFIX = Pattern.compile("^\\s*<([^>]{1,32})>");

    private static String lastBroadcastPayload = "";
    private static long lastBroadcastNanos = 0L;

    private LootSyncManager() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.addListener(LootSyncManager::onClientChatReceived);
    }

    private static void onClientChatReceived(ClientChatReceivedEvent event) {
        if (event instanceof ClientChatReceivedEvent.System systemEvent && systemEvent.isOverlay()) {
            return;
        }
        Component message = event.getMessage();
        if (message == null) return;
        String raw = message.getString();
        com.mojang.authlib.GameProfile profile = null;
        if (event instanceof ClientChatReceivedEvent.Player playerEvent) {
            Minecraft client = Minecraft.getInstance();
            ClientPacketListener connection = client.getConnection();
            if (connection != null && playerEvent.getSender() != null) {
                PlayerInfo info = connection.getPlayerInfo(playerEvent.getSender());
                if (info != null) {
                    profile = info.getProfile();
                }
            }
        }
        String senderName = extractSenderName(profile, raw);
        handleIncomingChat(raw, senderName);
    }

    public static String lootKey(String dimensionId, StructureEntry entry) {
        return lootKey(dimensionId, entry.registryId(), entry.x(), entry.z());
    }

    public static String lootKey(String dimensionId, String registryId, int x, int z) {
        return normalizeDim(dimensionId) + "|" + normalizeReg(registryId) + "|" + (x >> 4) + "," + (z >> 4);
    }

    public static boolean isMultiplayerConnected(Minecraft client) {
        return client != null
            && client.player != null
            && client.getConnection() != null
            && client.getCurrentServer() != null;
    }

    public static boolean broadcastLootChange(
        Minecraft client,
        String dimensionId,
        StructureEntry entry,
        boolean looted
    ) {
        if (!StructureAtlasConfig.get().shareLootedToServer || !isMultiplayerConnected(client)) {
            return false;
        }
        String key = lootKey(dimensionId, entry);
        String tag = (looted ? "#sa1:" : "#sa0:") + key;
        String action = looted ? "Looted" : "Unmarked";
        String line = String.format(
            "[SA] %s %s (%d, %d) %s",
            action,
            entry.displayName(),
            entry.x(),
            entry.z(),
            tag
        );
        return sendSyncLine(client, line, tag);
    }

    public record SyncResult(int sent, int total) {}

    public static SyncResult broadcastAllLooted(Minecraft client, String worldKey) {
        if (!isMultiplayerConnected(client)) {
            return new SyncResult(0, 0);
        }
        Set<String> keys = StructureAtlasConfig.get().getLootedKeys(worldKey);
        if (keys.isEmpty()) {
            return new SyncResult(0, 0);
        }
        List<String> lines = new ArrayList<>();
        StringBuilder batch = new StringBuilder();
        int sentCount = 0;

        for (String key : keys) {
            if (batch.length() > 0 && batch.length() + key.length() + 1 > 190) {
                lines.add(batch.toString());
                batch.setLength(0);
                if (lines.size() >= 3) {
                    break; // Prevent server anti-spam kicks
                }
            }
            if (batch.length() > 0) {
                batch.append(';');
            }
            batch.append(key);
            sentCount++;
        }
        if (batch.length() > 0 && lines.size() < 3) {
            lines.add(batch.toString());
        }

        for (String payload : lines) {
            String tag = "#sab:" + payload;
            sendSyncLine(client, "[SA] Synced looted " + tag, tag);
        }
        return new SyncResult(sentCount, keys.size());
    }

    private static boolean sendSyncLine(Minecraft client, String line, String payloadTag) {
        ClientPacketListener connection = client.getConnection();
        if (connection == null) return false;
        String trimmed = line.length() > 250 ? line.substring(0, 250) : line;
        lastBroadcastPayload = payloadTag;
        lastBroadcastNanos = System.nanoTime();
        try {
            connection.sendChat(trimmed);
            return true;
        } catch (Throwable t) {
            StructureAtlasMod.LOGGER.warn("Failed to broadcast looted structure sync: {}", t.getMessage());
            return false;
        }
    }

    private static void handleIncomingChat(String rawText, String senderName) {
        if (rawText == null || !rawText.contains("#sa")) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null) {
            return;
        }
        String selfName = client.player.getName().getString();
        String worldKey = StructureAtlasClient.resolveWorldKey(client);

        Matcher single = SINGLE_TOKEN.matcher(rawText);
        if (single.find()) {
            String fullTag = single.group(0);
            if (isSelfEcho(fullTag, senderName, selfName)) {
                return;
            }
            boolean looted = "1".equals(single.group(1));
            String key = single.group(2);
            String who = (senderName == null || senderName.isBlank()) ? "Teammate" : senderName;
            boolean changed = StructureAtlasConfig.get().setLooted(worldKey, key, looted, who);
            if (changed) {
                String notice = who + (looted ? " marked a structure looted" : " unmarked a structure");
                StructureAtlasClient.notifyLootSynced(notice);
                XaeroWaypointBridge.notifyOverlay(client, "[Structure Atlas] " + notice);
            }
            return;
        }

        Matcher batch = BATCH_TOKEN.matcher(rawText);
        if (batch.find()) {
            String fullTag = batch.group(0);
            if (isSelfEcho(fullTag, senderName, selfName)) {
                return;
            }
            String[] keys = batch.group(1).split(";");
            String who = (senderName == null || senderName.isBlank()) ? "Teammate" : senderName;
            int updated = 0;
            for (String key : keys) {
                if (key != null && !key.isBlank() && StructureAtlasConfig.get().setLooted(worldKey, key, true, who)) {
                    updated++;
                }
            }
            if (updated > 0) {
                String notice = "Synced " + updated + " looted structure(s) from " + who;
                StructureAtlasClient.notifyLootSynced(notice);
                XaeroWaypointBridge.notifyOverlay(client, "[Structure Atlas] " + notice);
            }
        }
    }

    private static boolean isSelfEcho(String tag, String senderName, String selfName) {
        if (senderName != null && !senderName.isBlank() && senderName.equalsIgnoreCase(selfName)) {
            return true;
        }
        return tag.equals(lastBroadcastPayload) && (System.nanoTime() - lastBroadcastNanos) < 5_000_000_000L;
    }

    private static String extractSenderName(com.mojang.authlib.GameProfile profile, String rawText) {
        if (profile != null) {
            String name = profile.getName();
            if (name != null && !name.isBlank()) {
                return name;
            }
        }
        if (rawText != null) {
            Matcher m = CHAT_SENDER_PREFIX.matcher(rawText);
            if (m.find()) {
                return m.group(1).trim();
            }
        }
        return "";
    }

    private static String normalizeDim(String dim) {
        if (dim == null) return "ow";
        String lower = dim.toLowerCase();
        if (lower.contains("nether")) return "ne";
        if (lower.contains("end")) return "en";
        if (lower.contains("overworld")) return "ow";
        return lower.replace("minecraft:", "");
    }

    private static String normalizeReg(String reg) {
        if (reg == null) return "unknown";
        String lower = reg.toLowerCase();
        return lower.startsWith("minecraft:") ? lower.substring("minecraft:".length()) : lower;
    }
}
