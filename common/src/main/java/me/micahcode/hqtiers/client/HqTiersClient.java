package me.micahcode.hqtiers.client;

import me.micahcode.hqtiers.Hqtiers;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.input.HqTiersKeybinds;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.TrGained;
import me.micahcode.hqtiers.client.model.DuelTracker;
import me.micahcode.hqtiers.client.model.PvphqKit;
import me.micahcode.hqtiers.client.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;

// init() and endTick() get called from HqTiersFabric / HqTiersNeoForge
public final class HqTiersClient {
    private static final double NEARBY_SQR = 32 * 32;
    private static int prefetchTicks;
    private static boolean leaderboardWarmed;

    private HqTiersClient() {
    }

    public static void init() {
        Hqtiers.logger.info("HQTiers has started on {}.", Platform.INSTANCE.name());
        HqTiersClientConfig.load();
        HqTiersKeybinds.create();
    }

    public static void endTick(Minecraft client) {
        HqTiersKeybinds.tick(client);
        if (++prefetchTicks % 5 != 0) return;
        PvphqKit.update(client);
        DuelTracker.update(client);
        TrGained.update(client);
        if (client.player == null || client.level == null) return;
        HqTiersCache cache = HqTiersClientState.cache();
        if (!leaderboardWarmed) {
            HqTiersClientState.leaderboardClient().load("GLOBAL");
            leaderboardWarmed = true;
        }
        cache.get(client.player.getUUID());
        if (!HqTiersClientConfig.nametagEnabled && !HqTiersClientConfig.tabListEnabled) return;
        var self = client.player;
        client.level.players().stream()
                .sorted(Comparator.comparingDouble((Player player) -> player.distanceToSqr(self)).reversed())
                .forEach(player -> {
                    if (player.distanceToSqr(self) <= NEARBY_SQR) cache.fetchVisible(player.getUUID());
                    else cache.get(player.getUUID());
                });
    }
}
