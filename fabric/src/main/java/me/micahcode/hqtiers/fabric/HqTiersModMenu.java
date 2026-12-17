package me.micahcode.hqtiers.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.micahcode.hqtiers.client.config.HqTiersConfigScreen;

public final class HqTiersModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return HqTiersConfigScreen::create;
    }
}
