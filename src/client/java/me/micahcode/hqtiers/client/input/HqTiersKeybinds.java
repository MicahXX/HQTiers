package me.micahcode.hqtiers.client.input;

import me.micahcode.hqtiers.client.HqTiersMinecraftCompat;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import me.micahcode.hqtiers.client.leaderboard.HqTiersClientState;
import me.micahcode.hqtiers.client.leaderboard.HqTiersLeaderboardScreen;
import me.micahcode.hqtiers.client.leaderboard.HqTiersPlayerStatsScreen;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

public final class HqTiersKeybinds {
    private HqTiersKeybinds() {
    }

    // change default keybinds here if you want (the L keybind is kinda
    // bad for some use cases as it disables the advancements screen)
    public static void register() {
        KeyMapping leaderboard = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.open_leaderboard",
                InputConstants.KEY_L
        ));

        KeyMapping cycleForward = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.cycle_mode",
                InputConstants.KEY_RIGHT
        ));

        KeyMapping cycleBack = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.cycle_mode_back",
                InputConstants.KEY_LEFT
        ));

        KeyMapping viewStats = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.view_stats",
                InputConstants.KEY_K
        ));

        KeyMapping tablist = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.tablist",
                InputConstants.KEY_DOWN
        ));

        KeyMapping nametag = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.nametag",
                InputConstants.KEY_UP
        ));

        KeyMapping chat = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.chat",
                InputConstants.KEY_U
        ));

        KeyMapping refreshTiers = KeyMappingHelper.registerKeyMapping(HqTiersMinecraftCompat.keyBinding(
                "key.hqtiers.refresh_tiers",
                InputConstants.UNKNOWN.getValue()
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            unbindAdvancementsIfConflicting(client.options, leaderboard);
            if (!HqTiersClientConfig.statsKeyRestored) restoreStatsKey(client.options, viewStats);

            while (leaderboard.consumeClick()) {
                if (client.gui.screen() instanceof HqTiersPlayerStatsScreen) {
                    client.gui.setScreen(null);
                } else {
                    client.gui.setScreen(new HqTiersLeaderboardScreen(HqTiersClientState.leaderboardClient()));
                }
            }

            while (cycleForward.consumeClick()) {
                cycleLadder(client, 1);
            }

            while (cycleBack.consumeClick()) {
                cycleLadder(client, -1);
            }

            while (viewStats.consumeClick()) {
                if (client.player != null) {
                    client.gui.setScreen(new HqTiersPlayerStatsScreen(
                            null,
                            client.player.getUUID().toString(),
                            client.player.getName().getString()
                    ));
                }
            }

            while (tablist.consumeClick()) {
                toggleTablist(client);
            }

            while (chat.consumeClick()) {
                toggleChat(client);
            }

            while (nametag.consumeClick()) {
                toggleNametag(client);
            }

            while (refreshTiers.consumeClick()) {
                if (client.player != null && client.level != null) {
                    boolean queued = HqTiersClientState.cache().refreshPlayers(
                            client.level.players().stream().map(player -> player.getUUID()).toList());
                    client.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.translatable(
                            queued ? "message.hqtiers.refresh_queued" : "message.hqtiers.refresh_cooldown"
                    ).withStyle(ChatFormatting.GOLD), false);
                }
            }
        });
    }

    private static final List<Object> CYCLE = buildCycle();

    private static List<Object> buildCycle() {
        List<Object> cycle = new ArrayList<>();
        cycle.add(HqTiersClientConfig.DisplayMode.GLOBAL);
        cycle.add(HqTiersClientConfig.DisplayMode.HIGHEST_TIER);
        cycle.add(HqTiersClientConfig.DisplayMode.CURRENT_KIT);
        cycle.addAll(HqTiersLadder.ranked());
        return cycle;
    }

    private static void cycleLadder(net.minecraft.client.Minecraft client, int direction) {
        Object current = switch (HqTiersClientConfig.displayMode) {
            case GLOBAL, HIGHEST_TIER, CURRENT_KIT -> HqTiersClientConfig.displayMode;
            case PREFERRED_LADDER -> HqTiersLadder.fromString(HqTiersClientConfig.preferredLadder);
        };

        int idx = CYCLE.indexOf(current);
        if (idx < 0) idx = direction > 0 ? -1 : 0;
        Object next = CYCLE.get(Math.floorMod(idx + direction, CYCLE.size()));

        // could be done with switch case
        String label;
        if (next == HqTiersClientConfig.DisplayMode.GLOBAL) {
            HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.GLOBAL;
            label = "Global";
        } else if (next == HqTiersClientConfig.DisplayMode.HIGHEST_TIER) {
            HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.HIGHEST_TIER;
            label = "Highest Tier";
        } else if (next == HqTiersClientConfig.DisplayMode.CURRENT_KIT) {
            HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.CURRENT_KIT;
            label = "Current PvPHQ kit";
        } else {
            HqTiersLadder nextLadder = (HqTiersLadder) next;
            HqTiersClientConfig.displayMode = HqTiersClientConfig.DisplayMode.PREFERRED_LADDER;
            HqTiersClientConfig.preferredLadder = nextLadder.name();
            label = nextLadder.displayName();
        }

        HqTiersClientConfig.save();

        if (client.player != null) {
            net.minecraft.network.chat.MutableComponent msg = net.minecraft.network.chat.Component.literal("HQTiers: " + label + " ")
                    .withStyle(ChatFormatting.GOLD);

            if (next == HqTiersClientConfig.DisplayMode.HIGHEST_TIER) msg.append("\u2191");
            else if (next == HqTiersClientConfig.DisplayMode.CURRENT_KIT) msg.append(HqTiersFormatter.kitIcon());
            else msg.append(HqTiersFormatter.icon(next instanceof HqTiersLadder ladder ? ladder.name() : "GLOBAL"));

            client.gui.hud.setOverlayMessage(msg, false);
        }
    }

    private static void toggleTablist(net.minecraft.client.Minecraft client) {
        HqTiersClientConfig.tabListEnabled = !HqTiersClientConfig.tabListEnabled;
        HqTiersClientConfig.save();

        if (client.player != null) {
            net.minecraft.network.chat.MutableComponent msg = net.minecraft.network.chat.Component.literal(
                    "HQTiers: Tablist " + (HqTiersClientConfig.tabListEnabled ? "enabled" : "disabled")
            ).withStyle(ChatFormatting.GOLD);
            client.gui.hud.setOverlayMessage(msg, false);
        }
    }

    private static void toggleNametag(net.minecraft.client.Minecraft client) {
        HqTiersClientConfig.nametagEnabled = !HqTiersClientConfig.nametagEnabled;
        HqTiersClientConfig.save();

        if (client.player != null) {
            net.minecraft.network.chat.MutableComponent msg = net.minecraft.network.chat.Component.literal(
                    "HQTiers: Nametag " + (HqTiersClientConfig.nametagEnabled ? "enabled" : "disabled")
            ).withStyle(ChatFormatting.GOLD);
            client.gui.hud.setOverlayMessage(msg, false);
        }
    }

    private static void toggleChat(net.minecraft.client.Minecraft client) {
        HqTiersClientConfig.chatEnabled = !HqTiersClientConfig.chatEnabled;
        HqTiersClientConfig.save();

        if (client.player != null) {
            var msg = net.minecraft.network.chat.Component.literal(
                    "HQTiers: Chat " + (HqTiersClientConfig.chatEnabled ? "enabled" : "disabled")
            ).withStyle(ChatFormatting.GOLD);
            client.gui.hud.setOverlayMessage(msg, false);
        }
    }

    private static void restoreStatsKey(Options options, KeyMapping viewStats) {
        HqTiersClientConfig.statsKeyRestored = true;
        if (viewStats.isUnbound()) {
            viewStats.setKey(viewStats.getDefaultKey());
            KeyMapping.resetMapping();
            options.save();
        }
        HqTiersClientConfig.save();
    }

    // disables advancements if it coincides with leaderboard keybind
    private static void unbindAdvancementsIfConflicting(Options options, KeyMapping leaderboardKey) {
        KeyMapping advancementsKey = options.keyAdvancements;
        if (leaderboardKey.saveString().equals("key.keyboard.l")
                && advancementsKey.saveString().equals("key.keyboard.l")) {
            advancementsKey.setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            options.save();
        }
    }
}