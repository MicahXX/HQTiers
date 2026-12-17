package me.micahcode.hqtiers.client.config;

import com.mojang.authlib.GameProfile;
import me.micahcode.soloconfiglib.api.gui.Draw;
import me.micahcode.soloconfiglib.api.gui.Rect;
import me.micahcode.soloconfiglib.api.gui.Widget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** The card above the search field: your head next to your nametag, on every tab. */
final class PlayerCard implements Widget {
    private static final int FACE = 24;

    private final Supplier<List<Component>> nametag;
    private CompletableFuture<Optional<PlayerSkin>> skin;

    PlayerCard(Supplier<List<Component>> nametag) {
        this.nametag = nametag;
    }

    @Override
    public int height(int width) {
        return FACE + 10;
    }

    @Override
    public void render(Draw d, Rect area, int mouseX, int mouseY) {
        d.well(area);
        int faceY = area.y() + (area.height() - FACE) / 2;
        PlayerFaceExtractor.extractRenderState(d.graphics(), skin(), area.x() + 5, faceY, FACE);
        Rect text = new Rect(area.x() + FACE + 9, area.y() + 3, area.width() - FACE - 13, area.height() - 6);
        NametagPreview.drawLines(d, text, nametag.get(), 1);
    }

    /** Your own skin, the default one until it has loaded. */
    private PlayerSkin skin() {
        Minecraft minecraft = Minecraft.getInstance();
        GameProfile profile = minecraft.getGameProfile();
        if (skin == null) skin = minecraft.getSkinManager().get(profile);
        return skin.getNow(Optional.empty()).orElseGet(() -> DefaultPlayerSkin.get(profile));
    }

    /** Shown in the details panel while pointing at the card. */
    static final class Details implements Widget {
        private static final Component TITLE = Component.literal("Your nametag");
        private static final Component TEXT = Component.literal("How your name looks to you with sample stats. "
                + "It follows every change right away, before you save.");

        @Override
        public int height(int width) {
            return 70;
        }

        @Override
        public void render(Draw d, Rect area, int mouseX, int mouseY) {
            int y = d.wrappedText(TITLE, area.x(), area.y(), area.width(), d.theme().text(), true);
            d.wrappedText(TEXT, area.x(), y + 4, area.width(), d.theme().description(), false);
        }
    }
}
