package me.micahcode.hqtiers.client.leaderboard;

import me.micahcode.soloconfiglib.api.gui.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A text field that looks like the ones in the settings. */
final class LeaderboardField extends EditBox {
    private final Rect frame;

    LeaderboardField(Font font, int x, int y, int width, int height, String label) {
        super(font, x + 5, y + (height - 8) / 2, width - 10, 9, Component.literal(label));
        frame = new Rect(x, y, width, height);
        setBordered(false);
    }

    // the frame around the text belongs to the field too
    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return visible && frame.contains(mouseX, mouseY);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor ctx) {
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        ScreenStyle.draw(ctx).textField(frame, isFocused(), frame.contains(mouseX, mouseY) ? 1 : 0, false);
        super.extractWidgetRenderState(ctx);
    }
}
