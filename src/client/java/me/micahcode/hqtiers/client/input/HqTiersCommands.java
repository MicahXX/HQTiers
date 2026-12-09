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
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.micahcode.hqtiers.client.model.HqTiersLadder;

import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.HqTiersPlayerStatsScreen;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

public final class HqTiersCommands {
    private static final SuggestionProvider<FabricClientCommandSource> PLAYERS =
            (context, builder) -> suggest(onlinePlayerNames(), builder);
    private static final SuggestionProvider<FabricClientCommandSource> LADDERS =
            (context, builder) -> suggest(
                    HqTiersLadder.ranked().stream().map(ladder -> ladder.name().toLowerCase(Locale.ROOT)), builder);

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

    // d1 way to register commands, could be done better
    public static void register(HqTiersCache cache) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("hqtiers")
                        .executes(context -> showSelf(context.getSource(), cache))
                        .then(ClientCommands.literal("player")
                                .then(ClientCommands.argument("player", StringArgumentType.word()).suggests(PLAYERS)
                                        .executes(context -> showPlayer(context.getSource(),
                                                cache, StringArgumentType.getString(context, "player")))))
                        .then(ClientCommands.literal("stats")
                                .executes(context -> showSelfGui(context.getSource()))
                                .then(ClientCommands.argument("player", StringArgumentType.word()).suggests(PLAYERS)
                                        .executes(context -> showPlayerGui(context.getSource(),
                                                StringArgumentType.getString(context, "player")))))
                        .then(ClientCommands.literal("nametag")
                                .executes(context -> toggle(context.getSource(), "nametags",
                                        !HqTiersClientConfig.nametagEnabled, value -> HqTiersClientConfig.nametagEnabled = value)))
                        .then(ClientCommands.literal("tab")
                                .executes(context -> toggle(context.getSource(), "tab list",
                                        !HqTiersClientConfig.tabListEnabled, value -> HqTiersClientConfig.tabListEnabled = value)))
                        .then(ClientCommands.literal("ladder")
                                .then(ClientCommands.argument("ladder", StringArgumentType.word()).suggests(LADDERS)
                                        .executes(context -> setLadder(context.getSource(),
                                                StringArgumentType.getString(context, "ladder")))))
                        .then(ClientCommands.literal("refresh")
                                .executes(context -> refresh(context.getSource(), cache)))
        ));
    }

    private static int refresh(FabricClientCommandSource source, HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            source.sendError(Component.literal("You need to be in-game."));
            return 0;
        }

        UUID uuid = client.player.getUUID();
        cache.invalidate(uuid);
        cache.fetch(uuid);
        source.sendFeedback(Component.literal("HQTiers cache refreshed.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int showSelf(FabricClientCommandSource source, HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            source.sendError(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }

        return showUuid(source, cache, client.player.getUUID());
    }

    private static int showPlayer(FabricClientCommandSource source, HqTiersCache cache, String player) {
        return resolvePlayer(source, player, (uuid, name) -> showUuid(source, cache, uuid));
    }

    private static int showUuid(FabricClientCommandSource source, HqTiersCache cache, UUID uuid) {
        source.sendFeedback(Component.literal("Fetching HQPvP stats...").withStyle(ChatFormatting.GRAY));
        cache.fetchVisible(uuid).thenAccept(stats -> Minecraft.getInstance().execute(() -> {
            if (stats == null) {
                String message = cache.status(uuid) == HqTiersCache.Status.MISSING
                        ? "No HQPvP ranked stats found." : "Could not load HQPvP stats. Please try again.";
                source.sendFeedback(Component.literal(message).withStyle(ChatFormatting.YELLOW));
                return;
            }

            source.sendFeedback(HqTiersFormatter.details(stats));
            for (Component line : HqTiersFormatter.ladderDetails(stats)) {
                source.sendFeedback(line);
            }
        }));
        return 1;
    }

    private static int showSelfGui(FabricClientCommandSource source) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            source.sendError(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }

        return openStatsScreen(client.player.getUUID(), client.player.getName().getString());
    }

    private static int showPlayerGui(FabricClientCommandSource source, String player) {
        return resolvePlayer(source, player, HqTiersCommands::openStatsScreen);
    }

    private static int openStatsScreen(UUID uuid, String name) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> client.gui.setScreen(new HqTiersPlayerStatsScreen(client.gui.screen(), uuid.toString(), name)));
        return 1;
    }

    private static int toggle(FabricClientCommandSource source, String label, boolean value, BooleanSetter setter) {
        setter.set(value);
        HqTiersClientConfig.save();
        source.sendFeedback(Component.literal("HQTiers " + label + " " + (value ? "enabled" : "disabled") + ".")
                .withStyle(value ? ChatFormatting.GREEN : ChatFormatting.RED));
        return 1;
    }

    private static int setLadder(FabricClientCommandSource source, String raw) {
        HqTiersLadder ladder = HqTiersLadder.fromString(HqTiersClientConfig.normalizeLadder(raw));
        if (ladder == null || ladder == HqTiersLadder.GLOBAL) {
            source.sendError(Component.literal("Unknown ladder '" + raw + "'. Press Tab to see the options."));
            return 0;
        }
        HqTiersClientConfig.preferredLadder = ladder.name();
        HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.PREFERRED_LADDER;
        HqTiersClientConfig.save();
        source.sendFeedback(Component.literal("HQTiers now shows " + ladder.displayName() + " tiers.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int resolvePlayer(FabricClientCommandSource source, String player, BiConsumer<UUID, String> onResolved) {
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
                source.sendError(Component.literal("That UUID is invalid."));
                return 0;
            }
            onResolved.accept(uuid, player);
            return 1;
        }

        source.sendFeedback(Component.literal("Resolving Minecraft username...").withStyle(ChatFormatting.GRAY));
        HqTiersClientState.profileResolver().resolve(player).thenAccept(result -> Minecraft.getInstance().execute(() -> {
            if (result.status() == MojangProfileResolver.Status.NOT_FOUND) {
                source.sendError(Component.literal("Minecraft player '" + player + "' does not exist."));
                return;
            }

            if (result.status() == MojangProfileResolver.Status.ERROR) {
                source.sendError(Component.literal("Could not contact Mojang to resolve '" + player + "'. Try again later."));
                return;
            }

            source.sendFeedback(Component.literal("Resolved " + result.profile().name() + ".").withStyle(ChatFormatting.GRAY));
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