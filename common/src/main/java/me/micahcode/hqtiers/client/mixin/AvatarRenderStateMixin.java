package me.micahcode.hqtiers.client.mixin;

import me.micahcode.hqtiers.client.nametag.StatsLineHolder;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public class AvatarRenderStateMixin implements StatsLineHolder {
    @Unique private Component hqtiers$statsLine;

    @Override
    public Component hqtiers$statsLine() {
        return hqtiers$statsLine;
    }

    @Override
    public void hqtiers$setStatsLine(Component line) {
        this.hqtiers$statsLine = line;
    }
}
