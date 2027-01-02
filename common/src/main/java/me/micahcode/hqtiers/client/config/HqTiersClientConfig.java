package me.micahcode.hqtiers.client.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import me.micahcode.hqtiers.client.nametag.StatPosition;
import me.micahcode.hqtiers.Hqtiers;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersRanks;
import me.micahcode.hqtiers.client.platform.Platform;
import net.minecraft.client.Minecraft;

public final class HqTiersClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = Platform.INSTANCE.configDir().resolve("hqtiers.json");

    public static boolean nametagEnabled = true;
    public static boolean tabListEnabled = false;
    public static boolean tabListAlwaysLeft = true;
    public static boolean chatEnabled = true;
    public static boolean chatAlwaysLeft = true;
    public static boolean versionCheckEnabled = true;
    public static boolean leaderboardHeads = false;
    public static boolean greenLimitedTab = false;
    public static boolean opponentCard = false;
    public static CardPosition opponentCardPosition = CardPosition.TOP_LEFT;
    public static int opponentCardSeconds = 10;
    public static boolean trGained = false;
    public static String preferredLadder = "SWORD";
    public static boolean ownLadderEnabled = false;
    public static String ownLadder = "SWORD";
    /** Every limited-time mode seen so far, the newest one last. */
    private static volatile List<String> limitedModes = List.of("CREEPER");
    public static DisplayMode displayMode = DisplayMode.CURRENT_KIT;
    public static boolean rankSectionEnabled = true;
    public static boolean shortTierNames = false;
    public static boolean coloredElo = true;
    public static NametagAlignment nametagAlignment = NametagAlignment.LEFT;
    public static Map<NametagComponent, NametagAlignment> componentSides = new EnumMap<>(NametagComponent.class);
    public static List<NametagAlignment> separatorSides = new ArrayList<>();
    public static boolean iconSpacing = true;
    public static StatPosition statPosition = StatPosition.INLINE;
    public static boolean nameSeparator = true;
    public static boolean gamemodeIconEnabled = true;
    public static boolean tierEnabled = true;
    public static boolean eloEnabled = false;
    public static boolean eloLabelEnabled = false;
    public static boolean redNegativeTr;
    public static boolean positionEnabled = false;
    public static boolean positionLabelEnabled = false;
    public static boolean globalRankEnabled = false;
    public static boolean globalRankLabelEnabled = true;
    public static boolean suppressRankedDuplicates = false;
    public static IconSet iconSet = IconSet.ORIGINAL;
    static NametagPresets nametagPresets = NametagPresets.EMPTY;
    public static TierPalettes palettes = TierPalettes.DEFAULTS;
    public static final Map<HqTiersRanks, Integer> tierColors = new EnumMap<>(HqTiersRanks.class);
    public static boolean coloredTier = true;
    public static boolean coloredPosition = true;
    public static boolean boldStats = false;
    public static boolean statsKeyRestored = false;
    public static List<NametagComponent> nametagOrder = defaultNametagOrder();
    public static boolean showUnranked = false;

    public static List<Boolean> nametagSeparatorStates = new ArrayList<>(defaultSeparatorStates());

    private static final AtomicInteger configVersion = new AtomicInteger(0);

    private HqTiersClientConfig() {}

    private static final Map<String, String> INTERNAL_TO_API = Map.of(
            "DIAMOND_POT", "POT",
            "CART", "HT_CART"
    );

    private static final Map<String, String> API_TO_INTERNAL = Map.of(
            "POT", "DIAMOND_POT",
            "HT_CART", "CART"
    );

    private static final Set<String> UNSUPPORTED_BY_API = Set.of("GLOBAL");

    public static Optional<String> toApiLadder(String internalLadder) {
        String normalized = normalizeLadder(internalLadder);
        if (UNSUPPORTED_BY_API.contains(normalized)) {
            return Optional.empty();
        }
        if (normalized.equals("LIMITED")) return Optional.of(limitedMode());
        return Optional.of(INTERNAL_TO_API.getOrDefault(normalized, normalized));
    }
    public static String fromApiLadder(String apiLadder) {
        String normalized = normalizeLadder(apiLadder);
        String internal = API_TO_INTERNAL.getOrDefault(normalized, normalized);
        if (HqTiersLadder.fromString(internal) == null) addLimitedMode(internal);
        return normalizeLadder(internal);
    }

    public static String limitedMode() {
        return limitedModes.getLast();
    }

    private static synchronized void addLimitedMode(String mode) {
        if (limitedModes.contains(mode)) return;
        var modes = new ArrayList<>(limitedModes);
        modes.add(mode);
        limitedModes = List.copyOf(modes);
        Minecraft.getInstance().execute(HqTiersClientConfig::save);
    }

    public static List<NametagComponent> defaultNametagOrder() {
        return new ArrayList<>(List.of(
                NametagComponent.GAMEMODE_ICON, NametagComponent.TIER, NametagComponent.SEPARATOR,
                NametagComponent.ELO, NametagComponent.SEPARATOR, NametagComponent.POSITION, NametagComponent.GLOBAL_RANK
        ));
    }

    private static List<Boolean> defaultSeparatorStates() {
        return List.of(false, false);
    }

    public static int configVersion() {
        return configVersion.get();
    }

    public static void load() {
        if (!Files.exists(CONFIG_PATH)) {
            save();
            return;
        }

        try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
            Data data = GSON.fromJson(reader, Data.class);
            if (data == null) return;

            nametagEnabled = data.nametagEnabled;
            tabListEnabled = data.tabListEnabled;
            tabListAlwaysLeft = data.tabListAlwaysLeft;
            chatEnabled = data.chatEnabled;
            chatAlwaysLeft = data.chatAlwaysLeft;
            leaderboardHeads = data.leaderboardHeads;
            greenLimitedTab = data.greenLimitedTab;
            opponentCard = data.opponentCard;
            opponentCardPosition = data.opponentCardPosition == null ? CardPosition.TOP_LEFT : data.opponentCardPosition;
            opponentCardSeconds = Math.clamp(data.opponentCardSeconds, 3, 30);
            trGained = data.trGained;
            versionCheckEnabled = data.versionCheckEnabled == null || data.versionCheckEnabled;
            if (data.limitedModes != null && !data.limitedModes.isEmpty()) limitedModes = List.copyOf(data.limitedModes);
            preferredLadder = normalizeLadder(data.preferredLadder == null ? "SWORD" : data.preferredLadder);
            ownLadderEnabled = data.ownLadderEnabled;
            ownLadder = normalizeLadder(data.ownLadder == null ? "SWORD" : data.ownLadder);
            displayMode = DisplayMode.fromName(data.displayMode);
            rankSectionEnabled = data.rankSectionEnabled;
            gamemodeIconEnabled = data.gamemodeIconEnabled;
            tierEnabled = data.tierEnabled;
            if (!rankSectionEnabled) {
                gamemodeIconEnabled = false;
                tierEnabled = false;
            }
            showUnranked = data.showUnranked;
            iconSet = data.iconSet == null ? IconSet.ORIGINAL : data.iconSet;
            nametagPresets = data.nametagPresets == null ? NametagPresets.EMPTY : data.nametagPresets;
            palettes = data.palettes;
            if (palettes == null) palettes = data.customTierColors ? TierPalettes.DEFAULTS.selectCustom() : TierPalettes.DEFAULTS;
            else {
                if (data.paletteRevision < 1) palettes = palettes.withNewPresets();
                else if (data.paletteRevision == 1) palettes = palettes.updateMaterialPreset();
                if (data.paletteRevision < 3) palettes = palettes.withNetheritePreset();
            }
            tierColors.clear();
            if (data.tierColors != null) data.tierColors.forEach((name, rgb) -> {
                var tier = HqTiersRanks.fromString(name);
                if (tier != null && rgb != null && rgb >= 0 && rgb <= 0xFFFFFF) tierColors.put(tier, rgb);
            });
            if ("PvPHQ".equals(nametagPresets.selected()) && nametagPresets.defaultIcons() == null) {
                var previous = nametagPresets.defaultPalette();
                if (previous != null && palettes.active() == 0) {
                    palettes = palettes.selectSnapshot(previous, TierPalettes.customSnapshot(tierColors));
                }
                nametagPresets = new NametagPresets(nametagPresets.saved(), "PvPHQ", nametagPresets.custom(), previous, iconSet);
                iconSet = IconSet.PVPHQ;
            }
            coloredTier = data.coloredTier;
            coloredPosition = data.coloredPosition;
            boldStats = data.boldStats;
            statsKeyRestored = data.statsKeyRestored;
            shortTierNames = data.shortTierNames;
            eloEnabled = data.eloEnabled;
            eloLabelEnabled = data.eloLabelEnabled;
            coloredElo = data.coloredElo;
            positionEnabled = data.positionEnabled;
            positionLabelEnabled = data.positionLabelEnabled;
            globalRankEnabled = data.globalRankEnabled;
            globalRankLabelEnabled = data.globalRankLabelEnabled;
            nametagAlignment = data.nametagAlignment == null ? NametagAlignment.LEFT :
                    parseSide(data.nametagAlignment);
            componentSides.clear();
            if (data.componentSides != null) {
                data.componentSides.forEach((key, value) -> {
                    try { componentSides.put(NametagComponent.valueOf(key), parseSide(value)); }
                    catch (IllegalArgumentException ignored) {}
                });
            }
            separatorSides = new ArrayList<>();
            if (data.separatorSides != null) data.separatorSides.forEach(side -> separatorSides.add(parseSide(side)));
            iconSpacing = data.iconSpacing;
            statPosition = data.statPosition == null ? StatPosition.INLINE : data.statPosition;
            nameSeparator = data.nameSeparator;
            suppressRankedDuplicates = data.suppressRankedDuplicates;
            if (data.nametagOrder != null && (data.editableLayout || !data.nametagOrder.isEmpty())) {
                nametagOrder = new ArrayList<>();
                for (String s : data.nametagOrder) {
                    try { nametagOrder.add(NametagComponent.valueOf(s)); } catch (Exception ignored) {}
                }
                if (nametagOrder.isEmpty() && !data.editableLayout) nametagOrder = defaultNametagOrder();
            } else {
                nametagOrder = defaultNametagOrder();
            }
            nametagSeparatorStates = data.nametagSeparatorStates != null
                    ? new ArrayList<>(data.nametagSeparatorStates)
                    : new ArrayList<>();
            normalizeNametagOrder(data.editableLayout);
            redNegativeTr = Boolean.TRUE.equals(data.redNegativeTr);
            if (data.redNegativeTr == null && NametagPresets.isPvphq(nametagPresets.selected())) {
                var prior = new NametagPresets.Layout(NametagLayoutOptions.loadRows(), statPosition, iconSpacing, nameSeparator,
                        true, true, positionLabelEnabled, globalRankLabelEnabled, null);
                if (nametagPresets.selected().equals(nametagPresets.active(prior))) {
                    eloLabelEnabled = true;
                    redNegativeTr = true;
                }
            }
            configVersion.incrementAndGet();
        } catch (IOException | RuntimeException exception) {
            Hqtiers.logger.warn("Failed to load HqTiers config.", exception);
            keepBrokenFile();
        }
    }

    // the next save would replace it, and the presets in it with it
    private static void keepBrokenFile() {
        try {
            Files.copy(CONFIG_PATH, CONFIG_PATH.resolveSibling("hqtiers.json.bak"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            Hqtiers.logger.warn("Could not back up the broken HqTiers config.", exception);
        }
    }

    public static void save() {
        configVersion.incrementAndGet();
        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            // written next to it first, a crash halfway would otherwise leave half a file
            Path temp = CONFIG_PATH.resolveSibling("hqtiers.json.tmp");
            try (Writer writer = Files.newBufferedWriter(temp)) {
                GSON.toJson(Data.fromCurrent(), writer);
            }
            Files.move(temp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            Hqtiers.logger.warn("Failed to save HqTiers config.", exception);
        }
    }

    public static String normalizeLadder(String ladder) {
        String normalized = ladder.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        return switch (normalized) {
            case "SPEARMACE", "SPEAR_MACE", "SPEAR" -> "SPEAR_MACE";
            case "CARTS", "MINECART", "MINECARTS" -> "CART";
            default -> normalized.equals(limitedMode()) ? "LIMITED" : normalized;
        };
    }

    public enum DisplayMode {
        PREFERRED_LADDER, HIGHEST_TIER, GLOBAL, CURRENT_KIT;

        public static DisplayMode fromName(String name) {
            if (name == null) return CURRENT_KIT;
            try {
                return DisplayMode.valueOf(name.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return CURRENT_KIT;
            }
        }
    }

    public enum NametagAlignment {
        LEFT, RIGHT
    }

    public enum NametagComponent {
        GAMEMODE_ICON, TIER, SEPARATOR, ELO, POSITION, GLOBAL_RANK
    }

    private static void normalizeNametagOrder(boolean editableLayout) {
        List<NametagComponent> normalized = new ArrayList<>();
        Set<NametagComponent> seen = java.util.EnumSet.noneOf(NametagComponent.class);
        int separators = 0;
        if (nametagOrder != null) {
            for (NametagComponent component : nametagOrder) {
                if (component == null) continue;
                if (component == NametagComponent.SEPARATOR) {
                    if (editableLayout || separators++ < 2) normalized.add(component);
                } else if (seen.add(component)) normalized.add(component);
            }
        }
        nametagOrder = normalized;
        if (!editableLayout) {
            for (NametagComponent component : NametagComponent.values()) {
                if (component != NametagComponent.SEPARATOR && seen.add(component)) normalized.add(component);
            }
            ensureSeparatorComponents();
        }
        ensureSeparatorStatesSize();
    }

    private static void ensureSeparatorComponents() {
        while (separatorCount() < 2) {
            int positionIndex = nametagOrder.indexOf(NametagComponent.POSITION);
            if (positionIndex > 0 && nametagOrder.get(positionIndex - 1) != NametagComponent.SEPARATOR) {
                nametagOrder.add(positionIndex, NametagComponent.SEPARATOR);
                continue;
            }

            int tierIndex = nametagOrder.indexOf(NametagComponent.TIER);
            if (tierIndex >= 0 && tierIndex < nametagOrder.size() - 1
                    && nametagOrder.get(tierIndex + 1) != NametagComponent.SEPARATOR) {
                nametagOrder.add(tierIndex + 1, NametagComponent.SEPARATOR);
            } else if (nametagOrder.isEmpty() || nametagOrder.getFirst() != NametagComponent.SEPARATOR) {
                nametagOrder.addFirst(NametagComponent.SEPARATOR);
            } else {
                nametagOrder.add(NametagComponent.SEPARATOR);
            }
        }
    }

    private static int separatorCount() {
        int count = 0;
        for (NametagComponent component : nametagOrder) {
            if (component == NametagComponent.SEPARATOR) count++;
        }
        return count;
    }

    private static void ensureSeparatorStatesSize() {
        int needed = separatorCount();
        while (nametagSeparatorStates.size() < needed) {
            nametagSeparatorStates.add(false);
        }
        while (nametagSeparatorStates.size() > needed) {
            nametagSeparatorStates.removeLast();
        }
    }

    public static boolean isSeparatorEnabled(int occurrenceIndex) {
        if (occurrenceIndex < 0 || occurrenceIndex >= nametagSeparatorStates.size()) {
            return true;
        }
        return Boolean.TRUE.equals(nametagSeparatorStates.get(occurrenceIndex));
    }

    public static void setSeparatorEnabled(int occurrenceIndex, boolean enabled) {
        ensureSeparatorStatesSize();
        if (occurrenceIndex >= 0 && occurrenceIndex < nametagSeparatorStates.size()) {
            nametagSeparatorStates.set(occurrenceIndex, enabled);
        }
    }

    private static NametagAlignment parseSide(String value) {
        try { return NametagAlignment.valueOf(value.toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException | NullPointerException ignored) { return NametagAlignment.LEFT; }
    }

    public static NametagAlignment side(NametagComponent component, int separator) {
        if (component == NametagComponent.SEPARATOR) {
            return separator >= 0 && separator < separatorSides.size() ? separatorSides.get(separator) : nametagAlignment;
        }
        return componentSides.getOrDefault(component, nametagAlignment);
    }

    public static void setSide(NametagComponent component, int separator, NametagAlignment side) {
        if (component == NametagComponent.SEPARATOR) {
            while (separatorSides.size() <= separator) separatorSides.add(nametagAlignment);
            separatorSides.set(separator, side);
        } else componentSides.put(component, side);
        changed();
    }

    public static void changed() {
        configVersion.incrementAndGet();
    }

    private static final class Data {
        boolean leaderboardHeads = false;
        boolean greenLimitedTab = false;
        boolean nametagEnabled = true;
        boolean tabListEnabled = false;
        boolean tabListAlwaysLeft = true;
        boolean chatEnabled = true;
        boolean chatAlwaysLeft = true;
        Boolean versionCheckEnabled = true;
        boolean opponentCard = false;
        CardPosition opponentCardPosition = CardPosition.TOP_LEFT;
        int opponentCardSeconds = 10;
        boolean trGained = false;
        String preferredLadder = "SWORD";
        boolean ownLadderEnabled = false;
        String ownLadder = "SWORD";
        List<String> limitedModes;
        String displayMode = DisplayMode.CURRENT_KIT.name();
        boolean rankSectionEnabled = true;
        boolean shortTierNames = false;
        boolean gamemodeIconEnabled = true;
        boolean tierEnabled = true;
        boolean eloEnabled = false;
        boolean eloLabelEnabled = false;
        Boolean redNegativeTr;
        boolean coloredElo = true;
        boolean positionEnabled = false;
        boolean positionLabelEnabled = false;
        boolean globalRankEnabled = false;
        boolean globalRankLabelEnabled = true;
        String nametagAlignment = NametagAlignment.LEFT.name();
        Map<String, String> componentSides;
        List<String> separatorSides;
        boolean iconSpacing = true;
        StatPosition statPosition = StatPosition.INLINE;
        boolean nameSeparator = true;
        boolean editableLayout;
        List<String> nametagOrder = null;
        List<Boolean> nametagSeparatorStates = null;
        boolean suppressRankedDuplicates = false;
        boolean customTierColors; // only read from old 5.3 configs
        IconSet iconSet = IconSet.ORIGINAL;
        int paletteRevision;
        NametagPresets nametagPresets;
        TierPalettes palettes;
        Map<String, Integer> tierColors;
        boolean coloredTier = true;
        boolean coloredPosition = true;
        boolean boldStats = false;
        boolean statsKeyRestored = false;
        boolean showUnranked = false;

        static Data fromCurrent() {
            Data data = new Data();
            data.nametagEnabled = HqTiersClientConfig.nametagEnabled;
            data.tabListEnabled = HqTiersClientConfig.tabListEnabled;
            data.tabListAlwaysLeft = HqTiersClientConfig.tabListAlwaysLeft;
            data.chatEnabled = HqTiersClientConfig.chatEnabled;
            data.chatAlwaysLeft = HqTiersClientConfig.chatAlwaysLeft;
            data.versionCheckEnabled = HqTiersClientConfig.versionCheckEnabled;
            data.leaderboardHeads = HqTiersClientConfig.leaderboardHeads;
            data.greenLimitedTab = HqTiersClientConfig.greenLimitedTab;
            data.opponentCard = HqTiersClientConfig.opponentCard;
            data.opponentCardPosition = HqTiersClientConfig.opponentCardPosition;
            data.opponentCardSeconds = HqTiersClientConfig.opponentCardSeconds;
            data.trGained = HqTiersClientConfig.trGained;
            data.preferredLadder = HqTiersClientConfig.preferredLadder;
            data.ownLadderEnabled = HqTiersClientConfig.ownLadderEnabled;
            data.ownLadder = HqTiersClientConfig.ownLadder;
            data.limitedModes = HqTiersClientConfig.limitedModes;
            data.displayMode = HqTiersClientConfig.displayMode.name();
            data.rankSectionEnabled = HqTiersClientConfig.gamemodeIconEnabled || HqTiersClientConfig.tierEnabled;
            data.gamemodeIconEnabled = HqTiersClientConfig.gamemodeIconEnabled;
            data.tierEnabled = HqTiersClientConfig.tierEnabled;
            data.shortTierNames = HqTiersClientConfig.shortTierNames;
            data.eloEnabled = HqTiersClientConfig.eloEnabled;
            data.eloLabelEnabled = HqTiersClientConfig.eloLabelEnabled;
            data.redNegativeTr = HqTiersClientConfig.redNegativeTr;
            data.coloredElo = HqTiersClientConfig.coloredElo;
            data.positionEnabled = HqTiersClientConfig.positionEnabled;
            data.positionLabelEnabled = HqTiersClientConfig.positionLabelEnabled;
            data.globalRankEnabled = HqTiersClientConfig.globalRankEnabled;
            data.globalRankLabelEnabled = HqTiersClientConfig.globalRankLabelEnabled;
            data.nametagAlignment = HqTiersClientConfig.nametagAlignment.name();
            data.componentSides = new java.util.HashMap<>();
            HqTiersClientConfig.componentSides.forEach((key, value) -> data.componentSides.put(key.name(), value.name()));
            data.separatorSides = HqTiersClientConfig.separatorSides.stream().map(Enum::name).toList();
            data.iconSpacing = HqTiersClientConfig.iconSpacing;
            data.statPosition = HqTiersClientConfig.statPosition;
            data.nameSeparator = HqTiersClientConfig.nameSeparator;
            data.editableLayout = true;
            data.nametagOrder = HqTiersClientConfig.nametagOrder.stream()
                    .map(Enum::name).collect(Collectors.toList());
            data.nametagSeparatorStates = new ArrayList<>(HqTiersClientConfig.nametagSeparatorStates);
            data.suppressRankedDuplicates = HqTiersClientConfig.suppressRankedDuplicates;
            data.iconSet = HqTiersClientConfig.iconSet;
            data.paletteRevision = 3;
            data.nametagPresets = HqTiersClientConfig.nametagPresets;
            data.palettes = HqTiersClientConfig.palettes;
            data.customTierColors = data.palettes.isCustom();
            data.tierColors = new java.util.HashMap<>();
            HqTiersClientConfig.tierColors.forEach((tier, color) -> data.tierColors.put(tier.name(), color));
            data.coloredTier = HqTiersClientConfig.coloredTier;
            data.coloredPosition = HqTiersClientConfig.coloredPosition;
            data.boldStats = HqTiersClientConfig.boldStats;
            data.statsKeyRestored = HqTiersClientConfig.statsKeyRestored;
            data.showUnranked = HqTiersClientConfig.showUnranked;
            return data;
        }
    }
}
