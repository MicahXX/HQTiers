package me.micahcode.hqtiers.client.leaderboard;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.input.HqTiersCommands;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import me.micahcode.hqtiers.client.model.PvphqKit;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Shows in chat how much TR a ranked duel gave or cost you. PvPHQ doesn't tell the client about
 * results, so once your kit is gone this looks for a new match in your history.
 */
public final class TrGained {
    // the result can take a moment to arrive in the history
    private static final int[] CHECK_AFTER_SECONDS = {1, 4, 10, 20};

    private static final Map<HqTiersLadder, Long> reported = new EnumMap<>(HqTiersLadder.class);
    private static HqTiersLadder playing;
    private static Object arena;
    private static UUID self;
    private static CompletableFuture<Long> lastMatch;

    private TrGained() {}

    public static void update(Minecraft client) {
        var kit = HqTiersClientConfig.trGained && client.player != null ? PvphqKit.current() : null;
        if (kit == playing && (kit == null || client.level == arena)) return;
        if (playing != null) check(self, playing, lastMatch, 0);
        playing = kit;
        arena = kit == null ? null : client.level;
        if (kit == null) return;
        self = HqTiersCommands.selfUuid(client);
        long started = System.currentTimeMillis();
        lastMatch = history().recent(self, kit.name(), true).thenApply(TrGained::newest).exceptionally(error -> started);
    }

    /** Today's change per gamemode, without the ones you didn't play. */
    public static CompletableFuture<Map<String, TrChange>> today(UUID uuid, HqTiersStats stats) {
        return history().today(uuid, stats.ladders().values().stream()
                .filter(ladder -> !ladder.ladder().equals("GLOBAL") && ladder.hasPlayedRanked())
                .sorted(HqTiersStats.LadderStats.STANDINGS_ORDER).map(HqTiersStats.LadderStats::ladder).toList());
    }

    private static void check(UUID player, HqTiersLadder kit, CompletableFuture<Long> before, int attempt) {
        if (attempt == CHECK_AFTER_SECONDS.length) return;
        var later = CompletableFuture.delayedExecutor(CHECK_AFTER_SECONDS[attempt], TimeUnit.SECONDS);
        before.thenAcceptAsync(start -> history().recent(player, kit.name(), true)
                .whenComplete((points, error) -> Minecraft.getInstance().execute(() -> {
                    if (error != null || !report(player, kit, points, start)) check(player, kit, before, attempt + 1);
                })), later);
    }

    private static boolean report(UUID player, HqTiersLadder kit, List<RatingHistoryClient.Point> points, long start) {
        long since = Math.max(start, reported.getOrDefault(kit, 0L));
        if (newest(points) <= since) return false;
        reported.put(kit, newest(points));
        HqTiersClientState.cache().invalidate(player);
        var gained = TrChange.since(points, since + 1);
        if (!gained.played() || Minecraft.getInstance().player == null) return true;

        var message = Component.empty().append(HqTiersFormatter.icon(kit.name())).append(" " + kit.displayName() + " ").append(gained.text());
        var last = points.getLast();
        // only the part inside the new tier counts as TR, the number alone would look wrong
        if (points.size() > 1 && last.rank() != null && last.rank() != points.get(points.size() - 2).rank()) {
            message.append(Component.literal("  now " + last.rank().getDisplayName()).withColor(last.color()));
        }
        var today = TrChange.since(points, TrChange.startOfDay());
        if (today.wins() + today.losses() > gained.wins() + gained.losses()) {
            message.append(Component.literal("  Today ").withColor(0xB5A98E)).append(today.text()).append("  ").append(today.record());
        }
        HqTiersCommands.feedback(message);
        return true;
    }

    private static long newest(List<RatingHistoryClient.Point> points) {
        return points.isEmpty() ? 0 : HistoryRange.epochMillis(points.getLast().timestamp());
    }

    private static RatingHistoryClient history() {
        return HqTiersClientState.leaderboardClient().history();
    }
}
