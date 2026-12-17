package me.micahcode.hqtiers.client.config;

import me.micahcode.soloconfiglib.api.gui.Draw;
import me.micahcode.soloconfiglib.api.gui.Rect;
import me.micahcode.soloconfiglib.api.gui.Widget;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Supplier;

/** Your nametag with sample stats, scaled up to fill the row. Follows every unsaved change. */
final class NametagPreview implements Widget {
    private final Supplier<List<Component>> lines;

    NametagPreview(Supplier<List<Component>> lines) {
        this.lines = lines;
    }

    @Override
    public int height(int width) {
        return 40;
    }

    @Override
    public void render(Draw d, Rect area, int mouseX, int mouseY) {
        d.well(area);
        drawLines(d, new Rect(area.x() + 6, area.y() + 4, area.width() - 12, area.height() - 8), lines.get(), 2);
    }

    /** Centers the lines in the area, as large as fits up to maxScale. */
    static void drawLines(Draw d, Rect area, List<Component> lines, float maxScale) {
        if (lines.isEmpty()) return;
        Font font = d.font();
        int lineHeight = font.lineHeight + 1;
        int widest = Math.max(1, lines.stream().mapToInt(font::width).max().orElse(1));
        float scale = Math.min(maxScale, (float) area.width() / widest);
        scale = Math.min(scale, (float) area.height() / (lineHeight * lines.size()));
        var pose = d.graphics().pose();
        pose.pushMatrix();
        pose.translate(area.centerX(), area.centerY());
        pose.scale(scale, scale);
        int y = -(lines.size() * lineHeight - 1) / 2;
        for (Component line : lines) {
            d.text(line, -font.width(line) / 2, y, 0xFFFFFFFF, true);
            y += lineHeight;
        }
        pose.popMatrix();
    }
}
