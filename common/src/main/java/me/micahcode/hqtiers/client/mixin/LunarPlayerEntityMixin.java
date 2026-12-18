package me.micahcode.hqtiers.client.mixin;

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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class LunarPlayerEntityMixin {

    // I'm not entirely sure if this is needed
    @Unique
    private static final String LUNAR_MOD_ID = "ichor";

    @Inject(
            method = "getDisplayName",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private void hqtiers$appendLunarNametagStats(CallbackInfoReturnable<Component> cir) {
        try {
            if (!Platform.INSTANCE.isModLoaded(LUNAR_MOD_ID)) return;
            if (!HqTiersClientConfig.nametagEnabled || HqTiersClientConfig.statPosition != StatPosition.INLINE) return;

            Player player = (Player) (Object) this;
            if (!player.level().isClientSide()) return;

            if (hasTextDisplayPassenger(player)) return;

            Component original = cir.getReturnValue();

            if (HqTiersClientConfig.suppressRankedDuplicates) {
                String text = original == null ? "" : original.getString();
                if (NametagDuplicateDetector.hasTierLabel(text, player.getScoreboardName())) {
                    return;
                }
            }

            HqTiersClientState.cache().get(player.getUUID()).ifPresent(stats -> {
                Component base = original == null ? player.getName() : original;

                if (base.getString().startsWith(" ")) {
                    base = Component.literal(base.getString().stripLeading()).setStyle(base.getStyle());
                }

                Component tier = HqTiersFormatter.compact(stats);
                if (tier.getString().isEmpty()) return;

                Component merged = HqTiersFormatter.decorateName(stats, base);

                cir.setReturnValue(merged);
            });
        } catch (Throwable ignored) {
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