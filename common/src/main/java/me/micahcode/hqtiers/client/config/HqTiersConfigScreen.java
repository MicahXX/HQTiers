package me.micahcode.hqtiers.client.config;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig.DisplayMode;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import me.micahcode.soloconfiglib.api.Category;
import me.micahcode.soloconfiglib.api.Group;
import me.micahcode.soloconfiglib.api.SoloConfig;
import me.micahcode.soloconfiglib.api.Theme;
import me.micahcode.soloconfiglib.api.option.BooleanOption;
import me.micahcode.soloconfiglib.api.option.ChoiceOption;
import me.micahcode.soloconfiglib.api.option.NumberOption;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The HQTiers settings screen, built with SoloConfigLib. Values still live in
 * {@link HqTiersClientConfig}: every option is bound to its field and HQTiers saves its own file.
 */
public final class HqTiersConfigScreen {
    /** Listed under the "soloconfiglib" entrypoint and NeoForge mod property, so SCL finds it at startup. */
    public static final SoloConfig CONFIG = build();

    private HqTiersConfigScreen() {}

    public static Screen create(Screen parent) {
        return CONFIG.screen(parent);
    }

    private static SoloConfig build() {
        var config = SoloConfig.of("hqtiers").title("HQTiers").theme(Theme.GOLD).saveWith(() -> {
            HqTiersClientConfig.save();
            if (HqTiersClientConfig.iconSet == IconSet.CUSTOM) CustomIcons.enable();
        });

        // made before they're added, the ladder names show the icons of the pending icon set
        var icons = ChoiceOption.ofEnum("iconSet", IconSet.ORIGINAL)
                .name("Gamemode icons")
                .description("Choose the icons used for gamemodes throughout HQTiers.")
                .format(value -> Component.literal(value.label))
                .bind(() -> HqTiersClientConfig.iconSet, value -> HqTiersClientConfig.iconSet = value);
        var mode = ChoiceOption.ofEnum("displayMode", DisplayMode.CURRENT_KIT)
                .name("Display mode")
                .description("Which stat a player gets beside their name.")
                .format(value -> Component.literal(switch (value) {
                    case HIGHEST_TIER -> "Highest tier";
                    case PREFERRED_LADDER -> "Preferred gamemode";
                    case CURRENT_KIT -> "Current PvPHQ kit";
                    case GLOBAL -> "Global rank";
                }))
                .valueDescriptions(value -> Component.literal(switch (value) {
                    case HIGHEST_TIER -> "Show each player's strongest ranked gamemode.";
                    case PREFERRED_LADDER -> "Use your chosen gamemode. If the player has no completed placement there, use their strongest gamemode.";
                    case CURRENT_KIT -> "On PvPHQ, use your inventory to identify the current kit. Fall back to each player's highest tier when the kit or their tier is unknown.";
                    case GLOBAL -> "Show each player's overall leaderboard position.";
                }))
                .bind(() -> HqTiersClientConfig.displayMode, value -> HqTiersClientConfig.displayMode = value);
        var ladder = ChoiceOption.ofEnum("preferredLadder", HqTiersLadder.SWORD)
                .name("Preferred gamemode")
                .description("The gamemode used by the Preferred gamemode display mode.")
                .format(value -> Component.empty().append(HqTiersFormatter.icon(value.name(), icons.pending())).append(" " + value.displayName()))
                .visibleWhen(mode, value -> value == DisplayMode.PREFERRED_LADDER)
                .bind(() -> Objects.requireNonNullElse(HqTiersLadder.fromString(HqTiersClientConfig.preferredLadder), HqTiersLadder.SWORD),
                        value -> HqTiersClientConfig.preferredLadder = value.name());

        var ownLadderEnabled = toggle("ownLadderEnabled", "Own gamemode for yourself", "Choose which gamemode is shown beside your own name. Everyone else still follows the display mode. Only you see this.", false,
                () -> HqTiersClientConfig.ownLadderEnabled, value -> HqTiersClientConfig.ownLadderEnabled = value);
        var ownLadder = ChoiceOption.ofEnum("ownLadder", HqTiersLadder.SWORD)
                .name("Your gamemode")
                .description("The gamemode shown beside your own name. If you have no tier there, the display mode is used.")
                .format(value -> Component.empty().append(HqTiersFormatter.icon(value.name(), icons.pending())).append(" " + value.displayName()))
                .visibleWhen(ownLadderEnabled)
                .bind(() -> Objects.requireNonNullElse(HqTiersLadder.fromString(HqTiersClientConfig.ownLadder), HqTiersLadder.SWORD),
                        value -> HqTiersClientConfig.ownLadder = value.name());

        var colors = new TierColorOptions();
        var layout = new NametagLayoutOptions(mode, ladder, ownLadderEnabled, ownLadder, icons, colors);
        display(config.category("display").name("Display"), mode, ladder, ownLadderEnabled, ownLadder, icons);
        layout.addTo(config.category("layout").name("Nametag layout"));
        colors.addTo(config.category("colors").name("Colors"));
        config.card(new PlayerCard(layout::preview), new PlayerCard.Details());
        return config;
    }

    private static void display(Category tab, ChoiceOption<DisplayMode> mode, ChoiceOption<HqTiersLadder> ladder,
                                BooleanOption ownLadderEnabled, ChoiceOption<HqTiersLadder> ownLadder, ChoiceOption<IconSet> icons) {
        Group ranking = tab.group("ranking").name("Player ranking");
        ranking.add(mode);
        ranking.add(ladder);
        ranking.add(ownLadderEnabled);
        ranking.add(ownLadder);
        ranking.add(icons);
        ranking.button("customIconFolder", CustomIcons::openFolder)
                .name("Custom icon folder")
                .description("Replace the PNGs in this folder and save. Use F3 + T to reload later edits.")
                .label("Open")
                .visibleWhen(icons, value -> value == IconSet.CUSTOM);
        ranking.add(toggle("showUnranked", "Show unranked", "Show an Unranked label for players without a tier.", false,
                () -> HqTiersClientConfig.showUnranked, value -> HqTiersClientConfig.showUnranked = value));

        Group nametags = tab.group("nametags").name("Nametags");
        nametags.add(toggle("nametagEnabled", "Show nametag stats", "Add PvPHQ stats to names above players.", true,
                () -> HqTiersClientConfig.nametagEnabled, value -> HqTiersClientConfig.nametagEnabled = value));
        nametags.add(toggle("skipDuplicates", "Skip duplicate tiers", "Hide the HQTiers stats when a nametag already contains a tier such as HT3 or LT2.", false,
                () -> HqTiersClientConfig.suppressRankedDuplicates, value -> HqTiersClientConfig.suppressRankedDuplicates = value));

        Group tabList = tab.group("tablist").name("Tablist");
        var tabListShown = tabList.add(toggle("tabListEnabled", "Show tablist stats", "Add PvPHQ stats beside names in the tablist.", false,
                () -> HqTiersClientConfig.tabListEnabled, value -> HqTiersClientConfig.tabListEnabled = value));
        tabList.add(toggle("tabListLeft", "Keep tablist stats on the left", "Place all stats before the name. Turn off to follow your nametag layout.", true,
                () -> HqTiersClientConfig.tabListAlwaysLeft, value -> HqTiersClientConfig.tabListAlwaysLeft = value))
                .enabledWhen(tabListShown);

        Group chat = tab.group("chat").name("Chat");
        var chatShown = chat.add(toggle("chatEnabled", "Show chat stats", "Add PvPHQ stats beside the sender's name in chat.", true,
                () -> HqTiersClientConfig.chatEnabled, value -> HqTiersClientConfig.chatEnabled = value));
        chat.add(toggle("chatLeft", "Keep chat stats on the left", "Place all stats before the sender's name. Turn off to follow your nametag layout.", true,
                () -> HqTiersClientConfig.chatAlwaysLeft, value -> HqTiersClientConfig.chatAlwaysLeft = value))
                .enabledWhen(chatShown);

        Group duels = tab.group("duels").name("Duels");
        duels.add(toggle("trGained", "Show TR gained", "After a ranked duel on PvPHQ, show the TR you won or lost in chat. See your whole day with /hqtiers today.", false,
                () -> HqTiersClientConfig.trGained, value -> HqTiersClientConfig.trGained = value));
        var cardShown = duels.add(toggle("opponentCard", "Show opponent card", "When a duel starts on PvPHQ, show your opponent's tier, record and your results against them.", false,
                () -> HqTiersClientConfig.opponentCard, value -> HqTiersClientConfig.opponentCard = value));
        duels.add(ChoiceOption.ofEnum("opponentCardPosition", CardPosition.TOP_LEFT))
                .name("Card position")
                .description("Where the opponent card appears. Try it in a world with /hqtiers card <player>.")
                .format(value -> Component.literal(value.label))
                .bind(() -> HqTiersClientConfig.opponentCardPosition, value -> HqTiersClientConfig.opponentCardPosition = value)
                .enabledWhen(cardShown);
        duels.add(NumberOption.ofInt("opponentCardSeconds", 10))
                .range(3, 30).slider().unit("s")
                .name("Card time")
                .description("How long the opponent card stays once the stats have loaded.")
                .bind(() -> HqTiersClientConfig.opponentCardSeconds, value -> HqTiersClientConfig.opponentCardSeconds = value)
                .enabledWhen(cardShown);

        Group leaderboard = tab.group("leaderboard").name("Leaderboard");
        leaderboard.add(toggle("leaderboardHeads", "Show player heads", "Load a skin portrait beside each visible leaderboard entry.", false,
                () -> HqTiersClientConfig.leaderboardHeads, value -> HqTiersClientConfig.leaderboardHeads = value));
        leaderboard.add(toggle("greenLimitedTab", "Green limited-time tab", "Make the tab of PvPHQ's limited-time mode green.", false,
                () -> HqTiersClientConfig.greenLimitedTab, value -> HqTiersClientConfig.greenLimitedTab = value));
    }

    static BooleanOption toggle(String id, String name, String help, boolean defaultValue, Supplier<Boolean> getter, Consumer<Boolean> setter) {
        return new BooleanOption(id, defaultValue).name(name).description(help).bind(getter, setter);
    }

    /**
     * For values only HQTiers stores. The lib needs a codec for every option but never uses it
     * here, since {@link SoloConfig#saveWith} hands saving to HQTiers.
     */
    static <T> Codec<T> unstored(T fallback) {
        return MapCodec.unitCodec(fallback);
    }
}
