package me.micahcode.hqtiers.client.nametag;

import me.micahcode.hqtiers.client.config.IconSet;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersRankSystem;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

public final class HqTiersFormatter {
    private HqTiersFormatter() {
    }

    public static final List<String> KNOWN_LADDERS = HqTiersLadder.ranked().stream()
            .map(Enum::name)
            .toList();

    private record CompactCacheEntry(int configVersion, NametagParts parts) {}

    private static final Map<HqTiersStats, CompactCacheEntry> COMPACT_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<HqTiersStats, CompactCacheEntry> LEFT_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    public static NametagParts parts(HqTiersStats stats, boolean alwaysLeft) {
        var cache = alwaysLeft ? LEFT_CACHE : COMPACT_CACHE;
        int version = HqTiersClientConfig.configVersion();
        CompactCacheEntry cached = cache.get(stats);
        if (cached != null && cached.configVersion() == version) {
            return cached.parts();
        }

        HqTiersStats.LadderStats ladder = stats.displayLadder().orElse(null);
        NametagParts parts;
        if (HqTiersClientConfig.displayMode == HqTiersClientConfig.DisplayMode.GLOBAL
                && (ladder == null || !ladder.hasPlayedRanked() || !ladder.hasPosition())) {
            parts = NametagParts.empty();
        } else {
            parts = NametagComposer.compose(ladder, stats.ladder("GLOBAL").orElse(null), alwaysLeft);
        }
        cache.put(stats, new CompactCacheEntry(version, parts));
        return parts;
    }

    public static Component compact(HqTiersStats stats) {
        return parts(stats, false).combined();
    }

    public static Component decorateName(HqTiersStats stats, Component name) {
        NametagParts parts = parts(stats, false);
        return parts.surrounds(name) ? name : parts.around(name);
    }

    // no colon, chat stats would take the line for a message from that player
    public static Component details(String name) {
        return Component.literal("PvPHQ stats for ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(name).withStyle(ChatFormatting.WHITE));
    }

    public static List<Component> ladderDetails(HqTiersStats stats) {
        List<Component> lines = new ArrayList<>();
        stats.ladder("GLOBAL").ifPresent(global -> lines.add(ladderDetailLine(global)));
        stats.ladders().values().stream()
                .filter(HqTiersStats.LadderStats::hasPlayedRanked)
                .filter(ladder -> isGamemode(ladder.ladder()))
                .sorted(HqTiersStats.LadderStats.STANDINGS_ORDER)
                .forEach(ladder -> lines.add(ladderDetailLine(ladder)));
        return lines;
    }

    private static Component ladderDetailLine(HqTiersStats.LadderStats ladder) {
        var line = Component.literal("  ")
                .append(icon(ladder.ladder()))
                .append(Component.literal(" "))
                .append(Component.literal(displayName(ladder.ladder())).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(ladder.tierLabel()).withColor(ladder.tierColorInt()));
        if (!ladder.ladder().equals("GLOBAL")) {
            line.append(Component.literal(" | ").withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(ladder.progressText(true)).setStyle(Style.EMPTY.withColor(ladder.tierColorInt())));
        }
        return line.append(Component.literal(" | ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(ladder.wins() + "W/" + ladder.losses() + "L").withStyle(ChatFormatting.WHITE))
                .append(positionDetails(ladder));
    }

    private static Component positionDetails(HqTiersStats.LadderStats ladder) {
        if (!ladder.hasPosition()) {
            return Component.empty();
        }

        return Component.literal(" | #").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(Integer.toString(ladder.position())).withStyle(ChatFormatting.WHITE));
    }

    public static String tierLabel(HqTiersStats.LadderStats ladder) {
        if (!HqTiersClientConfig.shortTierNames) {
            return ladder.tierLabel();
        }

        String tag = ladder.tierLabel().strip();
        if (tag.matches("(?i)[LMH]T[1-5]")) {
            return tag.toUpperCase(Locale.ROOT);
        }

        String[] words = tag.split("\\s+");
        if (words.length < 2) {
            return tag;
        }

        return words[0].substring(0, 1).toUpperCase(Locale.ROOT) + shortDivision(words[1]);
    }

    private static String shortDivision(String division) {
        return switch (division.toUpperCase(Locale.ROOT)) {
            case "I" -> "1";
            case "II" -> "2";
            case "III" -> "3";
            case "IV" -> "4";
            case "V" -> "5";
            default -> division;
        };
    }

    public static Component kitIcon() {
        return Component.literal("\uE00D").setStyle(IconSet.ORIGINAL.style);
    }

    public static Component icon(String ladder) {
        return icon(ladder, HqTiersClientConfig.iconSet);
    }

    public static Component icon(String ladder, IconSet icons) {
        return Component.literal(String.valueOf(iconGlyph(ladder))).setStyle(icons.style);
    }

    public static String ratingText(int rating) {
        return rating + " " + HqTiersRankSystem.RATING_LABEL;
    }

    private static char iconGlyph(String ladder) {
        HqTiersLadder resolved = HqTiersLadder.fromString(HqTiersClientConfig.normalizeLadder(ladder));
        return resolved != null ? resolved.glyph() : HqTiersLadder.GLOBAL.glyph();
    }

    public static boolean isGamemode(String ladder) {
        HqTiersLadder resolved = HqTiersLadder.fromString(HqTiersClientConfig.normalizeLadder(ladder));
        return resolved != null && resolved != HqTiersLadder.GLOBAL;
    }

    public static String displayName(String ladder) {
        String normalized = HqTiersClientConfig.normalizeLadder(ladder);
        HqTiersLadder resolved = HqTiersLadder.fromString(normalized);
        return resolved != null ? resolved.displayName() : normalized;
    }

    public static Optional<HqTiersStats.LadderStats> bestLadder(Map<String, HqTiersStats.LadderStats> ladders) {
        return ladders.values().stream()
                .filter(HqTiersStats.LadderStats::hasPlayedRanked)
                .filter(ladder -> isGamemode(ladder.ladder()))
                .filter(ladder -> !ladder.unranked())
                .filter(ladder -> ladder.placementGames() >= ladder.placementTarget())
                .min(HqTiersStats.LadderStats.STANDINGS_ORDER);
    }
}