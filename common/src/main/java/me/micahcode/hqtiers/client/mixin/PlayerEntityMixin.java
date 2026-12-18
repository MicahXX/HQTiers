package me.micahcode.hqtiers.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import me.micahcode.hqtiers.client.nametag.StatPosition;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import me.micahcode.hqtiers.client.nametag.NametagDuplicateDetector;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.platform.Platform;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public class PlayerEntityMixin {

    // this is for every other launcher besides Lunar
    @Unique
    private static final String LUNAR_MOD_ID = "ichor";

    @ModifyReturnValue(method = "getDisplayName", at = @At("RETURN"), require = 0)
    private Component hqtiers$appendNametagStats(Component original) {
        try {
            if (!HqTiersClientConfig.nametagEnabled || HqTiersClientConfig.statPosition != StatPosition.INLINE) return original;

            Player player = (Player) (Object) this;
            // in singleplayer the server's players come through here too
            if (!player.level().isClientSide()) return original;
            if (Platform.INSTANCE.isModLoaded(LUNAR_MOD_ID)) return original;

            if (hasTextDisplayPassenger(player)) return original;

            if (HqTiersClientConfig.suppressRankedDuplicates) {
                String text = original == null ? "" : original.getString();
                if (NametagDuplicateDetector.hasTierLabel(text, player.getScoreboardName())) {
                    return original;
                }
            }


            return HqTiersClientState.cache()
                    .get(player.getUUID())
                    .map(stats -> {
                        Component base = original == null ? player.getName() : original;

                        if (base.getString().startsWith(" ")) {
                            base = Component.literal(base.getString().stripLeading()).setStyle(base.getStyle());
                        }

                        Component tier = HqTiersFormatter.compact(stats);

                        if (tier.getString().isEmpty()) return base;

                        return HqTiersFormatter.decorateName(stats, base);
                    })
                    .orElse(original);

        } catch (Throwable ignored) {
            return original;
        }
    }

    @Unique
    private static boolean hasTextDisplayPassenger(Player player) {
        for (var passenger : player.getPassengers()) {
            if (passenger instanceof Display.TextDisplay) {
                return true;
            }
        }
        return false;
    }

}