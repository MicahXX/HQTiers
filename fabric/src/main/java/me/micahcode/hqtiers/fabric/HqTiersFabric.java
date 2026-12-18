package me.micahcode.hqtiers.fabric;

import me.micahcode.hqtiers.client.HqTiersClient;
import me.micahcode.hqtiers.client.HqTiersMinecraftCompat;
import me.micahcode.hqtiers.client.input.HqTiersCommands;
import me.micahcode.hqtiers.client.input.HqTiersKeybinds;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.OpponentCard;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;

public final class HqTiersFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        HqTiersClient.init();
        KeyMapping.Category.register(HqTiersMinecraftCompat.KEY_CATEGORY.id());
        HqTiersKeybinds.all().forEach(KeyMappingHelper::registerKeyMapping);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(HqTiersCommands.<FabricClientCommandSource>build(HqTiersClientState.cache())));
        HudElementRegistry.addLast(OpponentCard.ID, (context, delta) -> OpponentCard.render(context));
        ClientTickEvents.END_CLIENT_TICK.register(HqTiersClient::endTick);
    }
}
