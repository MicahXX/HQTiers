package me.micahcode.hqtiers.client.leaderboard;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.input.HqTiersCommands;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Your opponent's stats on the HUD, for a few seconds when a duel starts. */
public final class OpponentCard {
    public static final Identifier ID = Identifier.fromNamespaceAndPath("hqtiers", "opponent_card");

    private static final int WIDTH = 156;
    private static final int HEADER = 30;
    private static final int ROW = 11;
    private static final long FADE_IN = 220;
    private static final long FADE_OUT = 400;
    private static final long LOAD_LIMIT = 10_000;

    private static final int LABEL = 0xFFB9AA8B;
    private static final int TEXT = 0xFFFFF8E8;
    private static final int DIM = 0xFF8F7A42;
    private static final int WIN = 0x4ADE80;
    private static final int LOSS = 0xF87171;

    private static OpponentCard shown;

    private final UUID uuid;
    private final UUID self;
    private final String name;
    private final HqTiersLadder kit;
    private final long shownAt = LoadingVisuals.now();
    private long loadedAt;
    private CompletableFuture<RatingHistoryClient.Duels> duels;

    private record Row(String label, Component value) {}

    private OpponentCard(UUID uuid, UUID self, String name, HqTiersLadder kit) {
        this.uuid = uuid;
        this.self = self;
        this.name = name;
        this.kit = kit;
    }

    /** Without a kit it shows the player's best gamemode. */
    public static void show(UUID uuid, String name, HqTiersLadder kit) {
        var client = Minecraft.getInstance();
        if (client.player == null) return;
        UUID self = HqTiersCommands.selfUuid(client);
        HqTiersClientState.cache().fetchVisible(uuid);
        HqTiersClientState.cache().fetchVisible(self);
        shown = new OpponentCard(uuid, self, name, kit);
    }

    public static void render(GuiGraphicsExtractor ctx) {
        var client = Minecraft.getInstance();
        if (shown == null) return;
        if (client.level == null || client.player == null) {
            shown = null;
            return;
        }
        if (client.gui.hud.isHidden() || client.getDebugOverlay().showDebugScreen()) return;
        if (!shown.draw(ctx, client)) shown = null;
    }

    private boolean draw(GuiGraphicsExtractor ctx, Minecraft client) {
        var cache = HqTiersClientState.cache();
        var stats = cache.get(uuid).orElse(null);
        long now = LoadingVisuals.now();
        boolean loading = stats == null && cache.status(uuid) == HqTiersCache.Status.LOADING;
        if (loadedAt == 0 && (!loading || now - shownAt > LOAD_LIMIT)) loadedAt = now;

        // the time only starts once there is something to read
        long left = loadedAt == 0 ? Long.MAX_VALUE : loadedAt + HqTiersClientConfig.opponentCardSeconds * 1000L - now;
        if (left <= -FADE_OUT) return false;
        float alpha = left >= 0 ? LoadingVisuals.ease(now - shownAt, FADE_IN) : 1f + (float) left / FADE_OUT;
        // text this faint would be drawn solid
        if (alpha < 0.05f) return true;

        var ladder = ladder(stats);
        if (ladder != null && duels == null && !self.equals(uuid)) {
            duels = HqTiersClientState.leaderboardClient().history().duels(self, uuid, ladder.name());
        }
        var rows = rows(stats, ladder, loading, cache);
        int height = HEADER + 5 + rows.size() * ROW + 3;
        int x = switch (HqTiersClientConfig.opponentCardPosition) {
            case TOP_LEFT, LEFT -> 6;
            case TOP -> (ctx.guiWidth() - WIDTH) / 2;
            case TOP_RIGHT -> ctx.guiWidth() - WIDTH - 6;
        };
        int y = switch (HqTiersClientConfig.opponentCardPosition) {
            case TOP_LEFT -> 6;
            // below the boss bars
            case TOP -> 34;
            // below the potion effects
            case TOP_RIGHT -> client.player.getActiveEffects().isEmpty() ? 6 : 56;
            case LEFT -> (ctx.guiHeight() - height) / 2;
        };
        y -= Math.round((1f - alpha) * 5);

        ctx.fill(x - 1, y - 1, x + WIDTH + 1, y + height + 1, LoadingVisuals.fade(0xFF6B5520, alpha));
        ctx.fill(x, y, x + WIDTH, y + height, LoadingVisuals.fade(0xF215120D, alpha));
        ctx.fillGradient(x, y, x + WIDTH, y + HEADER, LoadingVisuals.fade(0x5533260F, alpha), 0x00000000);
        ctx.fill(x, y, x + WIDTH, y + 2, LoadingVisuals.fade(0xFFD4AF37, alpha));
        header(ctx, client.font, stats, ladder, loading, x, y, alpha);

        ctx.fill(x + 6, y + HEADER, x + WIDTH - 6, y + HEADER + 1, LoadingVisuals.fade(0x446B5520, alpha));
        int rowY = y + HEADER + 5;
        for (Row row : rows) {
            ctx.text(client.font, row.label(), x + 6, rowY, LoadingVisuals.fade(LABEL, alpha), true);
            ctx.text(client.font, row.value(), x + WIDTH - 6 - client.font.width(row.value()), rowY, LoadingVisuals.fade(TEXT, alpha), true);
            rowY += ROW;
        }
        return true;
    }

    private void header(GuiGraphicsExtractor ctx, Font font, HqTiersStats stats, HqTiersLadder ladder, boolean loading, int x, int y, float alpha) {
        LeaderboardHeads.draw(ctx, uuid.toString(), x + 6, y + 6, 20, LoadingVisuals.fade(0xFFFFFFFF, alpha));
        var global = stats == null ? null : stats.ladder("GLOBAL").orElse(null);
        Component rank = global == null || !global.hasPosition() ? Component.empty()
                : Component.empty().append(HqTiersFormatter.icon("GLOBAL")).append(" #" + global.position());
        int rankWidth = font.width(rank);
        ctx.text(font, rank, x + WIDTH - 6 - rankWidth, y + 7, LoadingVisuals.fade(0xFFFFD86B, alpha), true);
        ctx.text(font, font.plainSubstrByWidth(name, WIDTH - 42 - rankWidth), x + 31, y + 7, LoadingVisuals.fade(TEXT, alpha), true);

        Component line;
        if (ladder != null) {
            line = Component.empty().append(HqTiersFormatter.icon(ladder.name())).append(" ")
                    .append(tier(stats == null ? null : stats.ladder(ladder.name()).orElse(null), stats == null && loading));
        } else {
            line = Component.literal(loading ? "Loading stats" + LoadingVisuals.dots() : "Unranked").withColor(DIM);
        }
        ctx.text(font, line, x + 31, y + 18, LoadingVisuals.fade(TEXT, alpha), true);
    }

    private HqTiersLadder ladder(HqTiersStats stats) {
        if (kit != null) return kit;
        return stats == null ? null : stats.bestLadder().map(best -> HqTiersLadder.fromString(best.ladder())).orElse(null);
    }

    private List<Row> rows(HqTiersStats stats, HqTiersLadder ladder, boolean loading, HqTiersCache cache) {
        var rows = new ArrayList<Row>();
        if (stats == null || !stats.hasPlayedRanked()) {
            String text = loading ? "Loading stats" + LoadingVisuals.dots()
                    : stats != null || cache.status(uuid) == HqTiersCache.Status.MISSING ? "Never played ranked" : "Couldn't load stats";
            rows.add(new Row(text, Component.empty()));
            return rows;
        }
        if (ladder != null) {
            var played = stats.ladder(ladder.name()).orElse(null);
            rows.add(new Row("Record", played == null ? none("None") : record(played.wins(), played.losses(), true)));
        }
        stats.bestLadder().filter(best -> ladder == null || !best.ladder().equals(ladder.name())).ifPresent(best -> rows.add(new Row("Best tier",
                Component.empty().append(HqTiersFormatter.icon(best.ladder())).append(" ").append(tier(best, false)))));
        if (ladder == null || self.equals(uuid)) return rows;

        var own = cache.get(self).orElse(null);
        var ownStatus = cache.status(self);
        if (own != null || ownStatus == HqTiersCache.Status.LOADING || ownStatus == HqTiersCache.Status.MISSING) {
            rows.add(new Row("You", tier(own == null ? null : own.ladder(ladder.name()).orElse(null),
                    own == null && ownStatus == HqTiersCache.Status.LOADING)));
        }
        if (!duels.isDone()) {
            rows.add(new Row("You vs them", none("...")));
        } else if (!duels.isCompletedExceptionally()) {
            var result = duels.join();
            rows.add(new Row("You vs them", result.wins() + result.losses() == 0 ? none("No duels found")
                    : record(result.wins(), result.losses(), false)));
        }
        return rows;
    }

    private static Component none(String text) {
        return Component.literal(text).withColor(DIM);
    }

    private static Component tier(HqTiersStats.LadderStats ladder, boolean loading) {
        if (loading) return none("...");
        if (ladder == null || ladder.tier() == null || ladder.unranked() || ladder.placementGames() < ladder.placementTarget()) return none("Unranked");
        return Component.literal(ladder.tierLabel() + "  " + ladder.progressText(true)).withColor(ladder.tierColorInt());
    }

    private static Component record(int wins, int losses, boolean rate) {
        var text = Component.literal(wins + "W ").withColor(WIN).append(Component.literal(losses + "L").withColor(LOSS));
        if (rate && wins + losses > 0) {
            text.append(Component.literal(String.format(Locale.ROOT, "  %.0f%%", 100.0 * wins / (wins + losses))).withColor(TEXT & 0xFFFFFF));
        }
        return text;
    }
}
