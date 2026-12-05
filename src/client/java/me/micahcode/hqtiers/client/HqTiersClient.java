package me.micahcode.hqtiers.client;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.input.HqTiersCommands;
import me.micahcode.hqtiers.client.input.HqTiersKeybinds;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.model.PvphqKit;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.world.entity.player.Player;

import java.util.Comparator;

public class HqTiersClient implements ClientModInitializer {
    private static final double NEARBY_SQR = 32 * 32;
    private int prefetchTicks;
    private boolean leaderboardWarmed;

    @Override
    public void onInitializeClient() {
        HqTiersClientConfig.load();
        HqTiersCache cache = HqTiersClientState.cache();
        HqTiersCommands.register(cache);
        HqTiersKeybinds.register();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++prefetchTicks % 5 != 0) return;
            PvphqKit.update(client);
            if (client.player == null || client.level == null) return;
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
        });
    }
}
