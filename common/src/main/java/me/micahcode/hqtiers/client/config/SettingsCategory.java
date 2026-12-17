package me.micahcode.hqtiers.client.config;

import com.google.common.collect.ImmutableList;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.CustomTabProvider;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.gui.YACLScreen;
import dev.isxander.yacl3.gui.tab.TabExt;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

import java.util.function.BiFunction;

record SettingsCategory(ConfigCategory options, BiFunction<YACLScreen, ScreenRectangle, TabExt> factory)
        implements ConfigCategory, CustomTabProvider, LegacyTabProvider {
    static class AlignedTab extends YACLScreen.CategoryTab {
        AlignedTab(YACLScreen screen, ConfigCategory category, ScreenRectangle area) {
            super(screen, category, area);
        }

        @Override public void doLayout(ScreenRectangle area) {
            // yacl puts the right pane 1px below the tabs
            super.doLayout(new ScreenRectangle(area.left(), area.top() + 1, area.width(), area.height() - 1));
        }
    }

    @Override public Component name() { return options.name(); }
    @Override public Component tooltip() { return options.tooltip(); }
    @Override public ImmutableList<OptionGroup> groups() { return options.groups(); }
    @Override public TabExt createTab(YACLScreen screen, ScreenRectangle area) { return factory.apply(screen, area); }
}
