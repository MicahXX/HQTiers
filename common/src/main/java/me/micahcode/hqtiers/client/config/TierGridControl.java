package me.micahcode.hqtiers.client.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import me.micahcode.hqtiers.client.model.HqTiersRankSystem;
import me.micahcode.hqtiers.client.model.HqTiersRanks;
import me.micahcode.soloconfiglib.api.gui.Colors;
import me.micahcode.soloconfiglib.api.gui.Control;
import me.micahcode.soloconfiglib.api.gui.ControlContext;
import me.micahcode.soloconfiglib.api.gui.Draw;
import me.micahcode.soloconfiglib.api.gui.Rect;
import me.micahcode.soloconfiglib.api.gui.Sounds;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 3 x 5 grid of tier swatches. Left click opens the color picker (edits show up live in the
 * swatch and the preview), right click restores the PvPHQ color.
 */
final class TierGridControl extends Control {
    private static final List<HqTiersRanks> RANKS = TierColorOptions.RANKS;
    private static final int COLUMNS = 3;
    private static final int CELL_HEIGHT = 18;
    private static final int GAP = 3;

    private final TierColorOptions colors;

    TierGridControl(ControlContext context, TierColorOptions colors) {
        super(context);
        this.colors = colors;
    }

    @Override
    public Layout layout() {
        return Layout.BLOCK;
    }

    @Override
    public int height(int width) {
        int rows = RANKS.size() / COLUMNS;
        return rows * CELL_HEIGHT + (rows - 1) * GAP;
    }

    private Rect cell(int index) {
        int width = (area.width() - GAP * (COLUMNS - 1)) / COLUMNS;
        int column = index % COLUMNS;
        int row = index / COLUMNS;
        return new Rect(area.x() + column * (width + GAP), area.y() + row * (CELL_HEIGHT + GAP), width, CELL_HEIGHT);
    }

    @Override
    protected void draw(Draw d, int mouseX, int mouseY, boolean enabled) {
        for (int i = 0; i < RANKS.size(); i++) {
            var rank = RANKS.get(i);
            Rect cell = cell(i);
            int rgb = colors.previewRgb(rank);
            boolean hovered = enabled && cell.contains(mouseX, mouseY);
            boolean changed = rgb != HqTiersRankSystem.tierColor(rank);

            d.swatch(cell, 0xFF000000 | rgb);
            if (hovered) d.outline(cell, 0xFFFFFFFF);
            int label = Colors.textOn(rgb);
            d.centeredText(Component.literal(rank.name()), cell, label, false);
            // a corner dot marks colors that differ from PvPHQ
            if (changed) d.fill(cell.right() - 4, cell.y() + 2, cell.right() - 2, cell.y() + 4, label);
            if (hovered) {
                d.graphics().requestCursor(CursorTypes.POINTING_HAND);
                d.graphics().setTooltipForNextFrame(d.font(), Component.literal(changed
                        ? "Edit " + rank.name() + " (right-click to restore PvPHQ)" : "Edit " + rank.name()), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < RANKS.size(); i++) {
            Rect cell = cell(i);
            if (!cell.contains(event.x(), event.y())) continue;
            var rank = RANKS.get(i);
            boolean restore = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
            if (!restore && event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
            Sounds.click();
            if (restore) {
                context.batch(() -> colors.editColor(rank, HqTiersRankSystem.tierColor(rank)));
            } else {
                context.pickColor(cell, Component.literal(rank.name()), 0xFF000000 | colors.previewRgb(rank), false, List.of(),
                        argb -> colors.editColor(rank, argb & 0xFFFFFF));
            }
            return true;
        }
        return false;
    }

    @Override
    public Component narration() {
        return Component.literal("Tier colors");
    }
}
