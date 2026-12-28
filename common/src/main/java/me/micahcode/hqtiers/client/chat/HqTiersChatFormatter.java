package me.micahcode.hqtiers.client.chat;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

public final class HqTiersChatFormatter {
    private static final int STATS_REFRESH_TICKS = 10;

    private static int lastConfigVersion = -1;
    private static long lastStatsRevision = -1;
    private static int ticksSinceRefresh;
    private static Map<String, UUID> players = Map.of();
    private static int playersTick = -1;
    private static WeakReference<ClientPacketListener> playersConnection = new WeakReference<>(null);

    private HqTiersChatFormatter() {}

    public static Component decorate(Component message) {
        if (!HqTiersClientConfig.chatEnabled) return message;
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return message;
        return ChatMessageDecorator.decorate(message, onlinePlayers(connection), HqTiersChatFormatter::statsFor);
    }

    // a refresh runs through the whole chat in one go, so the names are only collected once a tick
    private static Map<String, UUID> onlinePlayers(ClientPacketListener connection) {
        int tick = Minecraft.getInstance().gui.hud.getGuiTicks();
        if (tick != playersTick || connection != playersConnection.get()) {
            Map<String, UUID> names = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            connection.getOnlinePlayers().forEach(info -> names.put(info.getProfile().name(), info.getProfile().id()));
            players = names;
            playersTick = tick;
            playersConnection = new WeakReference<>(connection);
        }
        return players;
    }

    private static Optional<HqTiersStats> statsFor(UUID uuid) {
        return HqTiersClientState.cache().get(uuid);
    }

    public static boolean needsRefresh() {
        int configVersion = HqTiersClientConfig.configVersion();
        long statsRevision = HqTiersClientState.cache().revision();
        // stats come in one by one on a full server, so those wait a moment and go together
        boolean statsDue = ++ticksSinceRefresh >= STATS_REFRESH_TICKS && statsRevision != lastStatsRevision
                && HqTiersClientConfig.chatEnabled;
        if (configVersion == lastConfigVersion && !statsDue) return false;
        ticksSinceRefresh = 0;
        lastConfigVersion = configVersion;
        lastStatsRevision = statsRevision;
        return true;
    }
}
