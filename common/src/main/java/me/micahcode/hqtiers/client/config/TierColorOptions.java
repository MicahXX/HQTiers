package me.micahcode.hqtiers.client.config;

import me.micahcode.hqtiers.client.model.HqTiersRankSystem;
import me.micahcode.hqtiers.client.model.HqTiersRanks;
import me.micahcode.soloconfiglib.api.Category;
import me.micahcode.soloconfiglib.api.Group;
import me.micahcode.soloconfiglib.api.gui.ControlContext;
import me.micahcode.soloconfiglib.api.option.BooleanOption;
import me.micahcode.soloconfiglib.api.option.CustomOption;
import net.minecraft.network.chat.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static me.micahcode.hqtiers.client.config.HqTiersConfigScreen.toggle;
import static me.micahcode.hqtiers.client.model.HqTiersRanks.*;

/**
 * The "Colors" tab: palette selector, the tier swatch grid, palette presets and where the colors
 * are used. Editing a swatch changes the active preset, or switches to Custom when PvPHQ is active.
 */
final class TierColorOptions {
    /** Grid order: one row per tier number, Low/Mid/High from left to right. */
    static final List<HqTiersRanks> RANKS = List.of(
            LT1, MT1, HT1, LT2, MT2, HT2, LT3, MT3, HT3, LT4, MT4, HT4, LT5, MT5, HT5);

    final CustomOption<TierPalettes> palettes;
    /** The player's own Custom palette, only the colors that differ from PvPHQ. */
    final CustomOption<Map<HqTiersRanks, Integer>> custom;
    final BooleanOption tier = toggle("coloredTier", "Tier labels", "Tint the tier beside a player name.", true,
            () -> HqTiersClientConfig.coloredTier, value -> HqTiersClientConfig.coloredTier = value);
    final BooleanOption rating = toggle("coloredRating", "Tier rating", "Tint TR values.", true,
            () -> HqTiersClientConfig.coloredElo, value -> HqTiersClientConfig.coloredElo = value);
    final BooleanOption position = toggle("coloredPosition", "Positions", "Tint leaderboard placement numbers.", true,
            () -> HqTiersClientConfig.coloredPosition, value -> HqTiersClientConfig.coloredPosition = value);

    TierColorOptions() {
        palettes = new CustomOption<>("palette", TierPalettes.DEFAULTS, HqTiersConfigScreen.unstored(TierPalettes.DEFAULTS),
                (context, option) -> new PickerControl(context, this::paletteNames, () -> option.pending().active(), this::selectPalette))
                .name("Active palette")
                .description("Choose PvPHQ, a saved preset, or your own Custom colors.")
                .bind(() -> HqTiersClientConfig.palettes, value -> HqTiersClientConfig.palettes = value)
                // reset only changes which palette is selected, saved presets stay
                .resetWith(() -> selectPalette(0), value -> value.active() == 0);
        custom = new CustomOption<Map<HqTiersRanks, Integer>>("tierColors", Map.of(), HqTiersConfigScreen.unstored(Map.of()),
                (context, option) -> new TierGridControl(context, this))
                .name("Tier colors")
                .description("Click a tier to pick its color. Right-click resets it to the PvPHQ color.")
                .keywords("palette", "swatch", "ht1", "lt5")
                .bind(() -> Map.copyOf(HqTiersClientConfig.tierColors), value -> {
                    HqTiersClientConfig.tierColors.clear();
                    HqTiersClientConfig.tierColors.putAll(value);
                })
                // resets the colors you see right now: the active preset's or the Custom ones
                .resetWith(this::resetVisibleColors,
                        value -> RANKS.stream().allMatch(rank -> previewRgb(rank) == HqTiersRankSystem.tierColor(rank)));
    }

    void addTo(Category tab) {
        Group palette = tab.group("palette").name("Palette");
        palette.add(palettes);
        palette.add(custom);

        Group presets = tab.group("presets").name("Presets");
        presets.button("savePalette", context -> namePreset(context, false))
                .name("Save as preset")
                .description("Store the colors shown above as a new palette.")
                .label("Save…");
        presets.button("renamePalette", context -> namePreset(context, true))
                .name("Rename preset")
                .label("Rename…")
                .visibleWhen(() -> palettes.pending().isPreset());
        presets.button("deletePalette", context -> context.batch(() -> palettes.setPending(palettes.pending().delete())))
                .name("Delete preset")
                .description("The active palette goes back to PvPHQ.")
                .label("Delete")
                .confirmFirst(Component.literal("The active palette goes back to PvPHQ."))
                .visibleWhen(() -> palettes.pending().isPreset());

        Group apply = tab.group("apply").name("Apply rank colors to");
        apply.add(tier);
        apply.add(rating);
        apply.add(position);
    }

    private List<Component> paletteNames() {
        var value = palettes.pending();
        return IntStream.range(0, value.presets().size() + 2)
                .mapToObj(index -> (Component) Component.literal(value.select(index).name())).toList();
    }

    private void namePreset(ControlContext context, boolean rename) {
        var current = palettes.pending();
        context.prompt(Component.literal(rename ? "Rename preset" : "Save as preset"), rename ? current.name() : "",
                name -> name.isEmpty() ? Component.literal("Enter a name")
                        : current.nameAvailable(name, rename) ? null : Component.literal("That name is already in use"),
                name -> {
                    context.batch(() -> {
                        if (rename) {
                            palettes.setPending(current.rename(name));
                        } else {
                            var snapshot = new EnumMap<HqTiersRanks, Integer>(HqTiersRanks.class);
                            for (var rank : RANKS) snapshot.put(rank, previewRgb(rank));
                            palettes.setPending(current.add(name, snapshot));
                        }
                    });
                    context.toast(Component.literal((rename ? "Renamed to " : "Saved ") + name));
                });
    }

    private void resetVisibleColors() {
        if (palettes.pending().isPreset()) {
            for (var rank : RANKS) editColor(rank, HqTiersRankSystem.tierColor(rank));
        } else {
            custom.setPending(Map.of());
        }
    }

    private void selectPalette(int index) {
        palettes.setPending(palettes.pending().select(index));
    }

    TierPalettes.Preset paletteSnapshot() {
        return snapshot(palettes.pending());
    }

    private TierPalettes.Preset snapshot(TierPalettes value) {
        if (value.active() == 0) return new TierPalettes.Preset("PvPHQ", Map.of());
        if (value.isPreset()) return value.presets().get(value.active() - 1);
        return TierPalettes.customSnapshot(custom.pending());
    }

    void selectSnapshot(TierPalettes.Preset wanted) {
        var value = palettes.pending();
        palettes.setPending(value.selectSnapshot(wanted, snapshot(value.selectCustom())));
    }

    /** The color a tier shows with the pending palette, as 0xRRGGBB. */
    int previewRgb(HqTiersRanks rank) {
        int base = HqTiersRankSystem.tierColor(rank);
        return palettes.pending().rgb(rank, base, custom.pending().getOrDefault(rank, base));
    }

    /** Recolors the active preset, or the Custom palette (switching to it when PvPHQ is active). */
    void editColor(HqTiersRanks rank, int rgb) {
        var current = palettes.pending();
        if (current.isPreset()) {
            palettes.setPending(current.recolor(rank, rgb));
            return;
        }
        var colors = new EnumMap<HqTiersRanks, Integer>(HqTiersRanks.class);
        colors.putAll(custom.pending());
        if (rgb == HqTiersRankSystem.tierColor(rank)) colors.remove(rank);
        else colors.put(rank, rgb);
        custom.setPending(Map.copyOf(colors));
        if (!current.isCustom()) palettes.setPending(current.selectCustom());
    }
}
