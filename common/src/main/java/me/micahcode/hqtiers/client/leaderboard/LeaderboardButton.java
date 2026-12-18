package me.micahcode.hqtiers.client.leaderboard;

import me.micahcode.soloconfiglib.api.gui.Rect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Looks like the buttons in the settings. */
final class LeaderboardButton extends Button {
    // getMessage() turns grey on an inactive button, and a selected one is inactive
    private final Component label;
    private final boolean selected;

    private LeaderboardButton(String label, int x, int y, int width, int height, boolean selected, Runnable action) {
        super(x, y, width, height, Component.literal(label), ignored -> action.run(), DEFAULT_NARRATION);
        this.label = Component.literal(label);
        this.selected = selected;
        this.active = !selected;
    }

    static Button create(String label, int x, int y, int width, int height, boolean selected, Runnable action) {
        return new LeaderboardButton(label, x, y, width, height, selected, action);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor ctx) {
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        var draw = ScreenStyle.draw(ctx);
        var area = new Rect(getX(), getY(), getWidth(), getHeight());
        if (selected) draw.accentButton(area, label, 1);
        else draw.button(area, label, isHovered() || isFocused() ? 1 : 0, active);
    }
}
