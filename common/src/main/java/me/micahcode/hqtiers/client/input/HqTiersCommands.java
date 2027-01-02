package me.micahcode.hqtiers.client.input;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.config.HqTiersConfigScreen;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.fetching.MojangProfileResolver;
import me.micahcode.hqtiers.client.leaderboard.HqTiersLeaderboardScreen;
import me.micahcode.hqtiers.client.leaderboard.OpponentCard;
import me.micahcode.hqtiers.client.leaderboard.TrChange;
import me.micahcode.hqtiers.client.leaderboard.TrGained;
import me.micahcode.hqtiers.client.model.PvphqKit;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.function.BiConsumer;
import java.util.stream.Stream;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.micahcode.hqtiers.client.model.HqTiersLadder;

import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.HqTiersPlayerStatsScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.commands.suggestions.SerializableCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;

public final class HqTiersCommands {
    private static <S> SuggestionProvider<S> players() {
        return new Names(HqTiersCommands::onlinePlayerNames).toBrigadier();
    }

    private static <S> SuggestionProvider<S> ladders() {
        return new Names(() -> HqTiersLadder.ranked().stream()
                .map(ladder -> ladder == HqTiersLadder.LIMITED ? HqTiersClientConfig.limitedMode() : ladder.name())
                .map(name -> name.toLowerCase(Locale.ROOT))).toBrigadier();
    }

    private HqTiersCommands() {
    }

    private static Stream<String> onlinePlayerNames() {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return Stream.empty();
        return connection.getOnlinePlayers().stream().map(entry -> entry.getProfile().name());
    }

    // neoforge only takes minecraft's own suggestion type and crashes on a plain lambda
    private record Names(Supplier<Stream<String>> values) implements SerializableCustomSuggestion {
        @Override
        public CompletableFuture<Suggestions> generate(CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) {
            String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
            values.get().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(remaining)).forEach(builder::suggest);
            return builder.buildFuture();
        }

        @Override
        public Type<? extends SerializableCustomSuggestion> type() {
            return SerializableCustomSuggestion.singletonType(this);
        }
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
                .then(LiteralArgumentBuilder.<S>literal("card")
                        .then(RequiredArgumentBuilder.<S, String>argument("player", StringArgumentType.word()).suggests(players())
                                .executes(context -> showCard(StringArgumentType.getString(context, "player")))))
                .then(LiteralArgumentBuilder.<S>literal("today")
                        .executes(context -> showOwnToday(cache))
                        .then(RequiredArgumentBuilder.<S, String>argument("player", StringArgumentType.word()).suggests(players())
                                .executes(context -> resolvePlayer(StringArgumentType.getString(context, "player"),
                                        (uuid, name) -> showToday(cache, uuid, name)))))
                .then(LiteralArgumentBuilder.<S>literal("nametag")
                        .executes(context -> toggle("nametags",
                                !HqTiersClientConfig.nametagEnabled, value -> HqTiersClientConfig.nametagEnabled = value)))
                .then(LiteralArgumentBuilder.<S>literal("tab")
                        .executes(context -> toggle("tab list",
                                !HqTiersClientConfig.tabListEnabled, value -> HqTiersClientConfig.tabListEnabled = value)))
                .then(LiteralArgumentBuilder.<S>literal("chat")
                        .executes(context -> toggle("chat",
                                !HqTiersClientConfig.chatEnabled, value -> HqTiersClientConfig.chatEnabled = value)))
                .then(LiteralArgumentBuilder.<S>literal("leaderboard")
                        .executes(context -> openScreen(parent ->
                                new HqTiersLeaderboardScreen(HqTiersClientState.leaderboardClient()))))
                .then(LiteralArgumentBuilder.<S>literal("settings")
                        .executes(context -> openScreen(HqTiersConfigScreen::create)))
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

        var players = Stream.concat(Stream.of(selfUuid(client)), client.level.players().stream().map(player -> player.getUUID())).toList();
        if (!cache.refreshPlayers(players)) {
            error(Component.translatable("message.hqtiers.refresh_cooldown"));
            return 0;
        }
        feedback(Component.literal("HQTiers cache refreshed.").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int showSelf(HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            error(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }

        return showUuid(cache, selfUuid(client), client.player.getName().getString());
    }

    private static int showPlayer(HqTiersCache cache, String player) {
        return resolvePlayer(player, (uuid, name) -> showUuid(cache, uuid, name));
    }

    private static int showUuid(HqTiersCache cache, UUID uuid, String name) {
        feedback(Component.literal("Fetching PvPHQ stats...").withStyle(ChatFormatting.GRAY));
        cache.fetchNow(uuid).thenAccept(stats -> Minecraft.getInstance().execute(() -> {
            if (stats == null || !stats.hasPlayedRanked()) {
                String message = stats != null || cache.status(uuid) == HqTiersCache.Status.MISSING
                        ? name + " has not played PvPHQ ranked." : "Could not load PvPHQ stats. Please try again.";
                feedback(Component.literal(message).withStyle(ChatFormatting.YELLOW));
                return;
            }

            feedback(HqTiersFormatter.details(name));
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

        return openStatsScreen(selfUuid(client), client.player.getName().getString());
    }

    private static int showPlayerGui(String player) {
        return resolvePlayer(player, HqTiersCommands::openStatsScreen);
    }

    private static int showCard(String player) {
        return resolvePlayer(player, (uuid, name) -> OpponentCard.show(uuid, name, PvphqKit.current()));
    }

    private static int showOwnToday(HqTiersCache cache) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            error(Component.literal("You need to be in-game to use HQTiers."));
            return 0;
        }
        showToday(cache, selfUuid(client), client.player.getName().getString());
        return 1;
    }

    private static void showToday(HqTiersCache cache, UUID uuid, String name) {
        cache.fetchNow(uuid).thenCompose(stats -> stats == null ? CompletableFuture.completedFuture(null) : TrGained.today(uuid, stats))
                .exceptionally(error -> null)
                .thenAccept(today -> Minecraft.getInstance().execute(() -> {
                    if (today == null) {
                        String message = cache.status(uuid) == HqTiersCache.Status.MISSING
                                ? name + " has not played PvPHQ ranked." : "Could not load PvPHQ stats. Please try again.";
                        feedback(Component.literal(message).withStyle(ChatFormatting.YELLOW));
                        return;
                    }
                    if (today.isEmpty()) {
                        feedback(Component.literal(name + " has not played ranked today.").withStyle(ChatFormatting.YELLOW));
                        return;
                    }
                    TrChange total = TrChange.sum(today.values());
                    feedback(Component.literal(name + " today: ").withStyle(ChatFormatting.GOLD).append(total.text()).append("  ").append(total.record()));
                    today.forEach((ladder, change) -> feedback(Component.empty().append(HqTiersFormatter.icon(ladder))
                            .append(" " + HqTiersFormatter.displayName(ladder) + "  ").append(change.text()).append("  ").append(change.record())));
                }));
    }

    private static int openStatsScreen(UUID uuid, String name) {
        return openScreen(parent -> new HqTiersPlayerStatsScreen(parent, uuid.toString(), name));
    }

    // scheduled, the chat closes itself right after the command ran
    private static int openScreen(UnaryOperator<Screen> screen) {
        Minecraft client = Minecraft.getInstance();
        client.schedule(() -> client.gui.setScreen(screen.apply(null)));
        return 1;
    }

    /** On offline servers the player only has a made up UUID, the account has the real one. */
    public static UUID selfUuid(Minecraft client) {
        UUID uuid = client.player.getUUID();
        return HqTiersCache.isRealPlayer(uuid) ? uuid : client.getUser().getProfileId();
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
        var online = onlineProfile(player);
        if (online != null && HqTiersCache.isRealPlayer(online.id())) {
            onResolved.accept(online.id(), online.name());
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

    private static GameProfile onlineProfile(String name) {
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null) {
            return null;
        }

        String lowerName = name.toLowerCase(Locale.ROOT);
        for (PlayerInfo entry : client.getConnection().getOnlinePlayers()) {
            if (entry.getProfile().name().toLowerCase(Locale.ROOT).equals(lowerName)) {
                return entry.getProfile();
            }
        }

        return null;
    }

    public static void feedback(Component message) {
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