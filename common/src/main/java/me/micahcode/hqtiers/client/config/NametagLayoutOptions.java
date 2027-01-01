package me.micahcode.hqtiers.client.config;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig.DisplayMode;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagAlignment;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagComponent;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersRanks;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import me.micahcode.hqtiers.client.nametag.NametagComposer;
import me.micahcode.hqtiers.client.nametag.NametagParts;
import me.micahcode.hqtiers.client.nametag.StatPosition;
import me.micahcode.soloconfiglib.api.Category;
import me.micahcode.soloconfiglib.api.Group;
import me.micahcode.soloconfiglib.api.option.BooleanOption;
import me.micahcode.soloconfiglib.api.option.ChoiceOption;
import me.micahcode.soloconfiglib.api.option.CustomOption;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagAlignment.LEFT;
import static me.micahcode.hqtiers.client.config.HqTiersConfigScreen.toggle;

/** The "Nametag layout" tab: live preview, layout presets, the stat table and label toggles. */
final class NametagLayoutOptions {
    record Row(NametagComponent kind, boolean shown, NametagAlignment side) {
        String name() {
            return switch (kind) {
                case GAMEMODE_ICON -> "Mode icon";
                case TIER -> "Tier";
                case ELO -> "TR";
                case POSITION -> "Position";
                case GLOBAL_RANK -> "Global rank";
                case SEPARATOR -> "Divider";
            };
        }

        String placement() {
            return !shown ? "Hidden" : side == LEFT ? "Left" : "Right";
        }
    }

    private final ChoiceOption<DisplayMode> mode;
    private final ChoiceOption<HqTiersLadder> ladder;
    private final BooleanOption ownLadderEnabled;
    private final ChoiceOption<HqTiersLadder> ownLadder;
    private final ChoiceOption<IconSet> icons;
    private final TierColorOptions colors;
    private final NametagPresetOptions presets;

    private final ChoiceOption<StatPosition> statPosition = ChoiceOption.ofEnum("statPosition", StatPosition.INLINE)
            .name("Stat position")
            .description("Show stats beside the player name or on a separate line above or below it.")
            .format(value -> Component.literal(value.label))
            .bind(() -> HqTiersClientConfig.statPosition, value -> HqTiersClientConfig.statPosition = value);
    private final CustomOption<List<Row>> order;
    private final BooleanOption spacing = toggle("iconSpacing", "Icon spacing", "Leave a space between a gamemode icon and the next stat.", true,
            () -> HqTiersClientConfig.iconSpacing, v -> HqTiersClientConfig.iconSpacing = v);
    private final BooleanOption divider = toggle("nameDivider", "Divider beside name", "Put a vertical bar between your name and the stats on each side.", true,
            () -> HqTiersClientConfig.nameSeparator, v -> HqTiersClientConfig.nameSeparator = v);
    private final BooleanOption bold = toggle("boldStats", "Bold stats", "Make the tier, rating and position text thicker. Icons stay the same.", false,
            () -> HqTiersClientConfig.boldStats, v -> HqTiersClientConfig.boldStats = v);
    private final BooleanOption trLabel = toggle("trSuffix", "TR suffix", "Show TR after the tier rating.", false,
            () -> HqTiersClientConfig.eloLabelEnabled, v -> HqTiersClientConfig.eloLabelEnabled = v);
    private final BooleanOption negativeTr = toggle("redNegativeTr", "Red negative TR", "Show negative tier ratings in red.", false,
            () -> HqTiersClientConfig.redNegativeTr, v -> HqTiersClientConfig.redNegativeTr = v);
    private final BooleanOption posLabel = toggle("positionPrefix", "Position prefix", "Show # before the gamemode position.", false,
            () -> HqTiersClientConfig.positionLabelEnabled, v -> HqTiersClientConfig.positionLabelEnabled = v);
    private final BooleanOption globalLabel = toggle("globalPrefix", "Global rank prefix", "Show # before the additional global rank.", true,
            () -> HqTiersClientConfig.globalRankLabelEnabled, v -> HqTiersClientConfig.globalRankLabelEnabled = v);

    NametagLayoutOptions(ChoiceOption<DisplayMode> mode, ChoiceOption<HqTiersLadder> ladder, BooleanOption ownLadderEnabled,
                         ChoiceOption<HqTiersLadder> ownLadder, ChoiceOption<IconSet> icons, TierColorOptions colors) {
        this.mode = mode;
        this.ladder = ladder;
        this.ownLadderEnabled = ownLadderEnabled;
        this.ownLadder = ownLadder;
        this.icons = icons;
        this.colors = colors;
        var defaults = HqTiersClientConfig.defaultNametagOrder().stream()
                .map(kind -> new Row(kind, kind == NametagComponent.GAMEMODE_ICON || kind == NametagComponent.TIER, LEFT)).toList();
        order = new CustomOption<>("statOrder", defaults, HqTiersConfigScreen.unstored(defaults), LayoutTableControl::new)
                .name("Stat placement")
                .description("Drag a stat to reorder it, or use the arrows. Click the placement to cycle through Left, Right and Hidden.")
                .keywords("order", "tier", "rating", "position", "divider", "icon")
                .bind(NametagLayoutOptions::loadRows, NametagLayoutOptions::saveRows);
        presets = new NametagPresetOptions(this::snapshot, this::apply, icons);
    }

    void addTo(Category tab) {
        Group layout = tab.group("layout").name("Layout");
        layout.widget("preview", new NametagPreview(this::preview))
                .name("Your nametag")
                .description("Updates as you change settings, before you save.");
        layout.add(presets.selector);
        layout.add(statPosition);
        layout.add(order);

        Group labels = tab.group("labels").name("Spacing and labels");
        labels.add(spacing);
        labels.add(divider);
        labels.add(bold);
        labels.add(trLabel);
        labels.add(negativeTr);
        labels.add(posLabel);
        labels.add(globalLabel);

        presets.addManagement(tab.group("saved").name("Saved layouts").collapsed());
    }

    private NametagPresets.Layout snapshot() {
        return new NametagPresets.Layout(order.pending(), statPosition.pending(), spacing.pending(), divider.pending(),
                trLabel.pending(), negativeTr.pending(), posLabel.pending(), globalLabel.pending(), colors.paletteSnapshot());
    }

    private void apply(NametagPresets.Layout layout, TierPalettes.Preset palette) {
        order.setPending(layout.rows());
        statPosition.setPending(layout.position());
        spacing.setPending(layout.spacing());
        divider.setPending(layout.divider());
        trLabel.setPending(layout.ratingSuffix());
        negativeTr.setPending(layout.redNegativeTr());
        posLabel.setPending(layout.positionPrefix());
        globalLabel.setPending(layout.globalPrefix());
        colors.selectSnapshot(palette);
    }

    static List<Row> loadRows() {
        List<Row> rows = new ArrayList<>();
        int separator = -1;
        for (var kind : HqTiersClientConfig.nametagOrder) {
            if (kind == NametagComponent.SEPARATOR) separator++;
            boolean shown = switch (kind) {
                case GAMEMODE_ICON -> HqTiersClientConfig.gamemodeIconEnabled;
                case TIER -> HqTiersClientConfig.tierEnabled;
                case SEPARATOR -> HqTiersClientConfig.isSeparatorEnabled(separator);
                case ELO -> HqTiersClientConfig.eloEnabled;
                case POSITION -> HqTiersClientConfig.positionEnabled;
                case GLOBAL_RANK -> HqTiersClientConfig.globalRankEnabled;
            };
            rows.add(new Row(kind, shown, HqTiersClientConfig.side(kind, separator)));
        }
        return List.copyOf(rows);
    }

    private static void saveRows(List<Row> rows) {
        HqTiersClientConfig.nametagOrder = new ArrayList<>(rows.stream().map(Row::kind).toList());
        HqTiersClientConfig.separatorSides = new ArrayList<>();
        HqTiersClientConfig.nametagSeparatorStates = new ArrayList<>();
        HqTiersClientConfig.gamemodeIconEnabled = false;
        HqTiersClientConfig.tierEnabled = false;
        HqTiersClientConfig.eloEnabled = false;
        HqTiersClientConfig.positionEnabled = false;
        HqTiersClientConfig.globalRankEnabled = false;
        for (Row row : rows) {
            switch (row.kind()) {
                case GAMEMODE_ICON -> HqTiersClientConfig.gamemodeIconEnabled = row.shown();
                case TIER -> HqTiersClientConfig.tierEnabled = row.shown();
                case ELO -> HqTiersClientConfig.eloEnabled = row.shown();
                case POSITION -> HqTiersClientConfig.positionEnabled = row.shown();
                case GLOBAL_RANK -> HqTiersClientConfig.globalRankEnabled = row.shown();
                case SEPARATOR -> {
                    HqTiersClientConfig.nametagSeparatorStates.add(row.shown());
                    HqTiersClientConfig.separatorSides.add(row.side());
                }
            }
            if (row.kind() != NametagComponent.SEPARATOR) HqTiersClientConfig.componentSides.put(row.kind(), row.side());
        }
    }

    /** Your own name with sample stats, built from the pending (unsaved) values. */
    List<Component> preview() {
        var rows = order.pending();
        var shown = ownLadderEnabled.pending() ? ownLadder.pending() : switch (mode.pending()) {
            case GLOBAL -> HqTiersLadder.GLOBAL;
            case PREFERRED_LADDER -> ladder.pending();
            case HIGHEST_TIER, CURRENT_KIT -> HqTiersLadder.SWORD;
        };
        boolean global = shown == HqTiersLadder.GLOBAL;
        String sampleLadder = shown.name();
        var sampleTier = HqTiersRanks.HT3;
        int rgb = colors.previewRgb(sampleTier);
        boolean hasTier = rows.stream().anyMatch(row -> row.kind() == NametagComponent.TIER && row.shown());
        var left = new NametagComposer.Line(spacing.pending());
        var right = new NametagComposer.Line(spacing.pending());
        for (var row : rows) {
            if (!row.shown()) continue;
            var line = statPosition.pending() != StatPosition.INLINE || row.side() == LEFT ? left : right;
            if (row.kind() == NametagComponent.SEPARATOR) {
                line.divider();
                continue;
            }
            Component value = switch (row.kind()) {
                case GAMEMODE_ICON -> HqTiersFormatter.icon(sampleLadder, icons.pending());
                case TIER -> bolded(global ? Component.literal("#3299") : sample(sampleTier.name(), colors.tier, rgb));
                case ELO -> global ? Component.empty() : bolded(NametagComposer.rating(-4, trLabel.pending(),
                        negativeTr.pending(), colors.rating.pending() ? rgb : 0xFFFFFF));
                case POSITION -> global && hasTier ? Component.empty() : bolded(global ? Component.literal("#3299")
                        : sample(posLabel.pending() ? "#123" : "123", colors.position, rgb));
                case GLOBAL_RANK -> global ? Component.empty() : Component.empty().append(HqTiersFormatter.icon("GLOBAL", icons.pending()))
                        .append(" ").append(bolded(Component.literal(globalLabel.pending() ? "#3299" : "3299")));
                case SEPARATOR -> throw new IllegalStateException("Divider already handled");
            };
            line.append(row.kind(), value);
        }
        var name = Component.literal(Minecraft.getInstance().getUser().getName());
        return statPosition.pending().lines(new NametagParts(left.text(), right.text()), name, divider.pending());
    }

    private Component bolded(Component value) {
        return bold.pending() ? value.copy().withStyle(ChatFormatting.BOLD) : value;
    }

    private static Component sample(String value, BooleanOption colored, int rgb) {
        return Component.literal(value).withColor(colored.pending() ? rgb : 0xFFFFFF);
    }
}
