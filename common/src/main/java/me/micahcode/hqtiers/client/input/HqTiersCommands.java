package me.micahcode.hqtiers.client.input;

import me.micahcode.hqtiers.client.HqTiersMinecraftCompat;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.fetching.MojangProfileResolver;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.micahcode.hqtiers.client.model.HqTiersLadder;

import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.HqTiersPlayerStatsScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

public final class HqTiersCommands {
    private static <S> SuggestionProvider<S> players() {
        return (context, builder) -> suggest(onlinePlayerNames(), builder);
    }

    private static <S> SuggestionProvider<S> ladders() {
        return (context, builder) -> suggest(
                HqTiersLadder.ranked().stream().map(ladder -> ladder.name().toLowerCase(Locale.ROOT)), builder);
    }

    private HqTiersCommands() {
    }

    private static Stream<String> onlinePlayerNames() {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return Stream.empty();
        return connection.getOnlinePlayers().stream().map(entry -> HqTiersMinecraftCompat.profileName(entry.getProfile()));
    }

    private static CompletableFuture<Suggestions> suggest(Stream<String> values, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        values.filter(value -> value.toLowerCase(Locale.ROOT).startsWith(remaining)).forEach(builder::suggest);
        return builder.buildFuture();
    }

    // generic over the command source so fabric and neoforge can both register it
    public static <S> LiteralArgumentBuilder<S> build(HqTiersCache cache) {
        return LiteralArgumentBuilder.<S>literal("hqtiers")
                .executes(context -> showSelf(cache))
                .then(LiteralArgumentBuilder.<S>literal("player")
                        .then(RequiredArgumentBuilder.<S, String>argument("player", StringArgumentType.word()).suggests(players())
                                .executes(context -> showPlayer(cache, StringArgumentType.getString(context, "player")))))
                .then(LiteralArgumentBuilder.<S>literal("stats")
                        .executes(context -> showSelfGui())
                        .then(RequiredArgumentBuilder.<S, String>argument("player", StringArgumentType.word()).suggests(players())
                                .executes(context -> showPlayerGui(StringArgumentType.getString(context, "player")))))
                .then(LiteralArgumentBuilder.<S>literal("nametag")
                        .executes(context -> toggle("nametags",
                                !HqTiersClientConfig.nametagEnabled, value -> HqTiersClientConfig.nametagEnabled = value)))
                .then(LiteralArgumentBuilder.<S>literal("tab")
                        .executes(context -> toggle("tab list",
                                !HqTiersClientConfig.tabListEnabled, value -> HqTiersClientConfig.tabListEnabled = value)))
                .then(LiteralArgumentBuilder.<S>literal("ladder")
                        .then(RequiredArgumentBuilder.<S, String>argument("ladder", StringArgumentType.word()).suggests(ladders())
                                .executes(context -> setLadder(StringArgumentType.getString(context, "ladder")))))
                .then(LiteralArgumentBuilder.<S>literal("refresh")
                        .executes(context -> refresh(cache)));
    }

    private static int refresh(HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            error(Component.literal("You need to be in-game."));
            return 0;
        }

        UUID uuid = client.player.getUUID();
        cache.invalidate(uuid);
        cache.fetch(uuid);
        feedback(Component.literal("HQTiers cache refreshed.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int showSelf(HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            error(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }

        return showUuid(cache, client.player.getUUID());
    }

    private static int showPlayer(HqTiersCache cache, String player) {
        return resolvePlayer(player, (uuid, name) -> showUuid(cache, uuid));
    }

    private static int showUuid(HqTiersCache cache, UUID uuid) {
        feedback(Component.literal("Fetching HQPvP stats...").withStyle(ChatFormatting.GRAY));
        cache.fetchVisible(uuid).thenAccept(stats -> Minecraft.getInstance().execute(() -> {
            if (stats == null) {
                String message = cache.status(uuid) == HqTiersCache.Status.MISSING
                        ? "No HQPvP ranked stats found." : "Could not load HQPvP stats. Please try again.";
                feedback(Component.literal(message).withStyle(ChatFormatting.YELLOW));
                return;
            }

            feedback(HqTiersFormatter.details(stats));
            for (Component line : HqTiersFormatter.ladderDetails(stats)) {
                feedback(line);
            }
        }));
        return 1;
    }

    private static int showSelfGui() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            error(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }

        return openStatsScreen(client.player.getUUID(), client.player.getName().getString());
    }

    private static int showPlayerGui(String player) {
        return resolvePlayer(player, HqTiersCommands::openStatsScreen);
    }

    private static int openStatsScreen(UUID uuid, String name) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> client.gui.setScreen(new HqTiersPlayerStatsScreen(client.gui.screen(), uuid.toString(), name)));
        return 1;
    }

    private static int toggle(String label, boolean value, BooleanSetter setter) {
        setter.set(value);
        HqTiersClientConfig.save();
        feedback(Component.literal("HQTiers " + label + " " + (value ? "enabled" : "disabled") + ".")
                .withStyle(value ? ChatFormatting.GREEN : ChatFormatting.RED));
        return 1;
    }

    private static int setLadder(String raw) {
        HqTiersLadder ladder = HqTiersLadder.fromString(HqTiersClientConfig.normalizeLadder(raw));
        if (ladder == null || ladder == HqTiersLadder.GLOBAL) {
            error(Component.literal("Unknown ladder '" + raw + "'. Press Tab to see the options."));
            return 0;
        }
        HqTiersClientConfig.preferredLadder = ladder.name();
        HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.PREFERRED_LADDER;
        HqTiersClientConfig.save();
        feedback(Component.literal("HQTiers now shows " + ladder.displayName() + " tiers.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int resolvePlayer(String player, BiConsumer<UUID, String> onResolved) {
        UUID onlineUuid = resolveOnlineUuid(player);
        if (onlineUuid != null) {
            onResolved.accept(onlineUuid, player);
            return 1;
        }

        if (looksLikeUuid(player)) {
            UUID uuid;
            try {
                uuid = parseUuid(player);
            } catch (IllegalArgumentException e) {
                error(Component.literal("That UUID is invalid."));
                return 0;
            }
            onResolved.accept(uuid, player);
            return 1;
        }

        feedback(Component.literal("Resolving Minecraft username...").withStyle(ChatFormatting.GRAY));
        HqTiersClientState.profileResolver().resolve(player).thenAccept(result -> Minecraft.getInstance().execute(() -> {
            if (result.status() == MojangProfileResolver.Status.NOT_FOUND) {
                error(Component.literal("Minecraft player '" + player + "' does not exist."));
                return;
            }

            if (result.status() == MojangProfileResolver.Status.ERROR) {
                error(Component.literal("Could not contact Mojang to resolve '" + player + "'. Try again later."));
                return;
            }

            feedback(Component.literal("Resolved " + result.profile().name() + ".").withStyle(ChatFormatting.GRAY));
            onResolved.accept(result.profile().uuid(), result.profile().name());
        }));
        return 1;
    }

    private static UUID resolveOnlineUuid(String name) {
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null) {
            return null;
        }

        String lowerName = name.toLowerCase(Locale.ROOT);
        for (PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
            if (HqTiersMinecraftCompat.profileName(entry.getProfile()).toLowerCase(Locale.ROOT).equals(lowerName)) {
                return HqTiersMinecraftCompat.profileId(entry.getProfile());
            }
        }

        return null;
    }

    private static void feedback(Component message) {
        Minecraft client = Minecraft.getInstance();
        client.gui.hud.getChat().addClientSystemMessage(message);
        client.getNarrator().saySystemChatQueued(message);
    }

    private static void error(Component message) {
        feedback(Component.empty().append(message).withStyle(ChatFormatting.RED));
    }

    private static boolean looksLikeUuid(String player) {
        return player.indexOf('-') >= 0 || player.length() == 32 || player.length() == 36;
    }

    private static UUID parseUuid(String player) {
        if (player.length() != 32) {
            return UUID.fromString(player);
        }

        return UUID.fromString(player.replaceFirst(
                "([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})",
                "$1-$2-$3-$4-$5"
        ));
    }

    @FunctionalInterface
    private interface BooleanSetter {
        void set(boolean value);
    }
}