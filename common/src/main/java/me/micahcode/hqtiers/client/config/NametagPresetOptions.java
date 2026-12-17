package me.micahcode.hqtiers.client.config;

import me.micahcode.hqtiers.client.config.NametagPresets.Entry;
import me.micahcode.hqtiers.client.config.NametagPresets.Layout;
import me.micahcode.soloconfiglib.api.Group;
import me.micahcode.soloconfiglib.api.gui.ControlContext;
import me.micahcode.soloconfiglib.api.option.ChoiceOption;
import me.micahcode.soloconfiglib.api.option.CustomOption;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * Built-in and saved nametag layouts. Picking one rewrites the other layout options. The
 * selector shows whichever preset matches the current settings.
 */
final class NametagPresetOptions {
    final CustomOption<NametagPresets> selector;
    private final Supplier<Layout> snapshot;
    private final BiConsumer<Layout, TierPalettes.Preset> apply;
    private final ChoiceOption<IconSet> icons;

    NametagPresetOptions(Supplier<Layout> snapshot, BiConsumer<Layout, TierPalettes.Preset> apply, ChoiceOption<IconSet> icons) {
        this.snapshot = snapshot;
        this.apply = apply;
        this.icons = icons;
        selector = new CustomOption<>("nametagPreset", NametagPresets.EMPTY, HqTiersConfigScreen.unstored(NametagPresets.EMPTY),
                (context, option) -> new PickerControl(context, this::names, this::activeIndex, index -> select(index, false)))
                .name("Layout preset")
                .description("Custom keeps your personal layout and colors. PvPHQ uses those colors with PvPHQ icons.")
                .bind(() -> HqTiersClientConfig.nametagPresets, value -> HqTiersClientConfig.nametagPresets = value)
                .resetWith(() -> select(0, true), value -> "Default".equals(value.active(snapshot.get())));
    }

    /** The built-in "Default" entry is the player's own layout, so it's shown as "Custom". */
    private static Component label(String name) {
        return Component.literal("Default".equals(name) ? "Custom" : name);
    }

    private List<Component> names() {
        return selector.pending().entries().stream().map(entry -> label(entry.name())).toList();
    }

    private String activeName() {
        return selector.pending().active(snapshot.get());
    }

    private int activeIndex() {
        var entries = selector.pending().entries();
        String name = activeName();
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).name().equals(name)) return i;
        return 0;
    }

    private boolean activeIsSaved() {
        String name = activeName();
        return selector.pending().saved().stream().anyMatch(entry -> entry.name().equals(name));
    }

    private void select(int index, boolean reset) {
        var library = selector.pending();
        var current = snapshot.get();
        var active = library.active(current);
        var target = library.entries().get(index);
        var previous = library.rememberPalette(current);
        var previousIcons = library.rememberIcons(icons.pending());
        var custom = active.equals("Custom") ? current : library.custom();
        if (reset) custom = null;
        var layout = index == 0 && custom != null ? custom : target.layout();
        apply.accept(layout, NametagPresets.usesDefaultPalette(target.name()) ? previous : target.layout().palette());
        icons.setPending(target.name().equals("PvPHQ") ? IconSet.PVPHQ : previousIcons);
        selector.setPending(new NametagPresets(library.saved(), target.name(), custom, previous, previousIcons));
    }

    void addManagement(Group group) {
        group.button("saveLayout", context -> name(context, false))
                .name("Save as preset")
                .description("Store the current layout and colors under a new name.")
                .label("Save…");
        group.button("renameLayout", context -> name(context, true))
                .name("Rename preset")
                .label("Rename…")
                .visibleWhen(this::activeIsSaved);
        group.button("deleteLayout", this::delete)
                .name("Delete preset")
                .description("Your current layout and colors stay applied.")
                .label("Delete")
                .confirmFirst(Component.literal("Your current layout and colors stay applied."))
                .visibleWhen(this::activeIsSaved);
    }

    private void delete(ControlContext context) {
        var library = selector.pending();
        String active = activeName();
        var saved = library.saved().stream().filter(entry -> !entry.name().equals(active)).toList();
        context.batch(() -> selector.setPending(
                new NametagPresets(saved, "Custom", snapshot.get(), library.defaultPalette(), library.defaultIcons())));
    }

    private void name(ControlContext context, boolean rename) {
        var library = selector.pending();
        var current = snapshot.get();
        String active = library.active(current);
        if (rename && !activeIsSaved()) return;
        context.prompt(Component.literal(rename ? "Rename preset" : "Save as preset"), rename ? active : "",
                text -> text.isEmpty() ? Component.literal("Enter a name")
                        : library.available(text, rename ? active : null) ? null : Component.literal("That name is already in use"),
                text -> {
                    context.batch(() -> {
                        var saved = new ArrayList<>(library.saved());
                        if (rename) saved.replaceAll(entry -> entry.name().equals(active) ? new Entry(text, current) : entry);
                        else saved.add(new Entry(text, current));
                        var previousIcons = library.rememberIcons(icons.pending());
                        icons.setPending(previousIcons);
                        selector.setPending(new NametagPresets(saved, text, "Custom".equals(active) ? current : library.custom(),
                                library.rememberPalette(current), previousIcons));
                    });
                    context.toast(Component.literal((rename ? "Renamed to " : "Saved ") + text));
                });
    }
}
