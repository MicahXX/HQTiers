package me.micahcode.hqtiers.client.model;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.leaderboard.OpponentCard;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * PvPHQ doesn't tell the client about a duel, so one counts as started when you have a ranked kit
 * and exactly one other player is around.
 */
public final class DuelTracker {
    private static final long ROUND_BREAK_NANOS = TimeUnit.SECONDS.toNanos(5);

    private static Duel seen;
    private static Duel active;
    private static long lastActive;

    private DuelTracker() {}

    private record Duel(UUID opponent, HqTiersLadder kit) {}

    public static void update(Minecraft client) {
        var kit = PvphqKit.current();
        Player opponent = kit == null || !HqTiersClientConfig.opponentCard ? null : opponent(client);
        var duel = opponent == null ? null : new Duel(opponent.getUUID(), kit);
        // twice in a row, players don't all show up in the same tick
        boolean steady = duel != null && duel.equals(seen);
        seen = duel;
        if (!steady) return;

        long now = System.nanoTime();
        boolean sameDuel = duel.equals(active) && now - lastActive < ROUND_BREAK_NANOS;
        active = duel;
        lastActive = now;
        if (!sameDuel) OpponentCard.show(duel.opponent(), opponent.getScoreboardName(), kit);
    }

    private static Player opponent(Minecraft client) {
        if (client.player == null || client.level == null) return null;
        Player found = null;
        for (Player player : client.level.players()) {
            if (player == client.player || player.isSpectator() || !HqTiersCache.isRealPlayer(player.getUUID())) continue;
            if (found != null) return null;
            found = player;
        }
        return found;
    }
}
