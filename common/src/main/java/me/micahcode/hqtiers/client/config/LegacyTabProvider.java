package me.micahcode.hqtiers.client.config;

import dev.isxander.yacl3.gui.YACLScreen;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * Mirrors {@code CustomTabProvider#createTab} as declared by YACL before 3.9.8, which returned
 * {@link Tab} instead of {@code TabExt}. Implementing it next to {@code CustomTabProvider} makes
 * javac emit a {@code Tab}-returning bridge method, so the same jar works with old and new YACL.
 */
interface LegacyTabProvider {
    Tab createTab(YACLScreen screen, ScreenRectangle area);
}
