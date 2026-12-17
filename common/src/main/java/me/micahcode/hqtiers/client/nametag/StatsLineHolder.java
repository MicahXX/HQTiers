package me.micahcode.hqtiers.client.nametag;

import net.minecraft.network.chat.Component;

// added to AvatarRenderState by AvatarRenderStateMixin, carries the stats line from extract to render
public interface StatsLineHolder {
    Component hqtiers$statsLine();

    void hqtiers$setStatsLine(Component line);
}
