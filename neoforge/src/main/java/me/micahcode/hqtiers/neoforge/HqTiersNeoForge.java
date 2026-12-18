package me.micahcode.hqtiers.neoforge;

import me.micahcode.hqtiers.Hqtiers;
import me.micahcode.hqtiers.client.HqTiersClient;
import me.micahcode.hqtiers.client.HqTiersMinecraftCompat;
import me.micahcode.hqtiers.client.HqTiersMinecraftCompat;
import me.micahcode.hqtiers.client.config.HqTiersConfigScreen;
import me.micahcode.hqtiers.client.input.HqTiersCommands;
import me.micahcode.hqtiers.client.input.HqTiersKeybinds;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.OpponentCard;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = Hqtiers.MOD_ID, dist = Dist.CLIENT)
public final class HqTiersNeoForge {
    public HqTiersNeoForge(IEventBus modBus, ModContainer container) {
        HqTiersClient.init();
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            event.registerCategory(HqTiersMinecraftCompat.KEY_CATEGORY);
            HqTiersKeybinds.all().forEach(event::register);
        });
        modBus.addListener(RegisterGuiLayersEvent.class, event ->
                event.registerAboveAll(OpponentCard.ID, (context, delta) -> OpponentCard.render(context)));
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class, event ->
                event.getDispatcher().register(HqTiersCommands.<CommandSourceStack>build(HqTiersClientState.cache())));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> HqTiersClient.endTick(Minecraft.getInstance()));
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> HqTiersConfigScreen.create(parent));
    }
}
