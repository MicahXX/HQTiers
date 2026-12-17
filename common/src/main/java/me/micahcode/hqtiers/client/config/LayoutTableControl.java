package me.micahcode.hqtiers.client.config;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagComponent;
import me.micahcode.hqtiers.client.config.NametagLayoutOptions.Row;
import me.micahcode.soloconfiglib.api.Theme;
import me.micahcode.soloconfiglib.api.gui.Colors;
import me.micahcode.soloconfiglib.api.gui.Control;
import me.micahcode.soloconfiglib.api.gui.ControlContext;
import me.micahcode.soloconfiglib.api.gui.Draw;
import me.micahcode.soloconfiglib.api.gui.Rect;
import me.micahcode.soloconfiglib.api.gui.Sounds;
import me.micahcode.soloconfiglib.api.option.CustomOption;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagAlignment.LEFT;
import static me.micahcode.hqtiers.client.config.HqTiersClientConfig.NametagAlignment.RIGHT;

/**
 * Table of nametag stats: drag the grip to reorder, arrows to move, a placement button that
 * cycles Left, Right and Hidden, and × to remove. "+ Add stat" lists the stats not in the layout.
 * Keyboard: arrows pick a cell, Enter or Space presses it.
 */
final class LayoutTableControl extends Control {
    private enum Column { UP, DOWN, PLACEMENT, REMOVE }

    private static final Column[] COLUMNS = Column.values();
    private static final int ROW = 18;
    private static final int GAP = 2;
    private static final int GRIP = 14;

    private final CustomOption<List<Row>> option;
    private boolean adding;
    private int draggedRow = -1;
    private double dragY;
    private int focusRow;
    private int focusColumn = Column.PLACEMENT.ordinal();

    LayoutTableControl(ControlContext context, CustomOption<List<Row>> option) {
        super(context);
        this.option = option;
    }

    @Override
    public Layout layout() {
        return Layout.BLOCK;
    }

    @Override
    public int height(int width) {
        int lines = rows().size() + 1 + (adding ? choices().size() : 0);
        return lines * (ROW + GAP) - GAP;
    }

    private List<Row> rows() {
        return option.pending();
    }

    /** Stats that can still be added. Dividers can be added any number of times. */
    private List<NametagComponent> choices() {
        var rows = rows();
        return Arrays.stream(NametagComponent.values())
                .filter(kind -> kind == NametagComponent.SEPARATOR || rows.stream().noneMatch(row -> row.kind() == kind))
                .toList();
    }

    private Rect line(int index) {
        return new Rect(area.x(), area.y() + index * (ROW + GAP), area.width(), ROW);
    }

    private static int columnWidth(Column column) {
        return column == Column.PLACEMENT ? 52 : 16;
    }

    private Rect cell(int row, Column column) {
        Rect line = line(row);
        int right = line.right() - 1;
        for (int i = COLUMNS.length - 1; i > column.ordinal(); i--) right -= columnWidth(COLUMNS[i]) + 2;
        int width = columnWidth(column);
        return new Rect(right - width, line.y() + 1, width, ROW - 2);
    }

    private int lineAt(double mouseY) {
        return (int) Math.floor((mouseY - area.y()) / (ROW + GAP));
    }

    private boolean usable(int row, Column column) {
        return switch (column) {
            case UP -> row > 0;
            case DOWN -> row + 1 < rows().size();
            default -> true;
        };
    }

    @Override
    protected void draw(Draw d, int mouseX, int mouseY, boolean enabled) {
        Theme theme = d.theme();
        var rows = rows();
        boolean keyboard = context.isFocused(this);
        int dividers = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            Rect line = line(i);
            boolean dragged = i == draggedRow;
            d.fill(line, dragged ? Colors.fade(theme.accent(), 0.3) : line.contains(mouseX, mouseY) ? theme.rowHover() : theme.groupTone());

            Rect grip = new Rect(line.x(), line.y(), GRIP, ROW);
            boolean overGrip = enabled && grip.contains(mouseX, mouseY);
            d.gripIcon(line.x() + 5, line.y() + 7, overGrip || dragged ? theme.text() : theme.faint());
            if (overGrip) d.graphics().requestCursor(dragged ? CursorTypes.RESIZE_NS : CursorTypes.POINTING_HAND);

            String name = row.kind() == NametagComponent.SEPARATOR ? "Divider " + (++dividers) : row.name();
            int nameX = line.x() + GRIP;
            int nameRight = cell(i, Column.UP).x() - 4;
            d.text(Component.literal(name), nameX, line.centerY() - 4, nameRight - nameX,
                    !enabled ? theme.disabledText() : row.shown() ? theme.text() : theme.faint(), enabled);

            for (Column column : COLUMNS) {
                Rect cell = cell(i, column);
                boolean active = enabled && usable(i, column);
                boolean hot = active && (cell.contains(mouseX, mouseY) || keyboard && focusRow == i && focusColumn == column.ordinal());
                drawCell(d, theme, cell, row, column, active, hot);
                if (active && cell.contains(mouseX, mouseY)) {
                    d.graphics().requestCursor(CursorTypes.POINTING_HAND);
                    d.graphics().setTooltipForNextFrame(d.font(), Component.literal(help(column) + " (" + row.name() + ")"), mouseX, mouseY);
                }
            }
        }

        // where the dragged stat lands
        if (draggedRow >= 0 && !rows.isEmpty()) {
            int target = Math.clamp(lineAt(dragY), 0, rows.size() - 1);
            Rect line = line(target);
            int y = target > draggedRow ? line.bottom() : line.y() - 2;
            d.fill(line.x(), y, line.right(), y + 2, theme.accent());
        }

        var choices = adding ? choices() : List.<NametagComponent>of();
        for (int i = 0; i <= choices.size(); i++) {
            int index = rows.size() + i;
            Rect line = line(index);
            boolean hot = enabled && (line.contains(mouseX, mouseY) || keyboard && focusRow == index);
            Component label = Component.literal(i == 0 ? (adding ? "Close" : "+ Add stat") : "+ " + new Row(choices.get(i - 1), true, LEFT).name());
            d.button(line, label, hot ? 1 : 0, enabled);
            if (hot && line.contains(mouseX, mouseY)) d.graphics().requestCursor(CursorTypes.POINTING_HAND);
        }
    }

    private static void drawCell(Draw d, Theme theme, Rect cell, Row row, Column column, boolean active, boolean hot) {
        double hover = hot ? 1 : 0;
        int ink = active ? theme.text() : theme.disabledText();
        switch (column) {
            case UP -> {
                d.frame(cell, hover, active);
                d.chevronUp(cell.centerX() - 2, cell.centerY() - 1, ink);
            }
            case DOWN -> {
                d.frame(cell, hover, active);
                d.chevronDown(cell.centerX() - 2, cell.centerY() - 1, ink);
            }
            case PLACEMENT -> {
                d.frame(cell, hover, active);
                int color = !active ? theme.disabledText() : !row.shown() ? theme.faint() : row.side() == LEFT ? theme.accentText() : theme.text();
                d.centeredText(Component.literal(row.placement()), cell, color, active);
            }
            case REMOVE -> {
                d.frame(cell, hover, active);
                d.crossIcon(cell.centerX() - 2, cell.centerY() - 2, active ? Colors.mix(theme.text(), theme.error(), hot ? 0.8 : 0.4) : ink);
            }
        }
    }

    private static String help(Column column) {
        return switch (column) {
            case UP -> "Move up";
            case DOWN -> "Move down";
            case PLACEMENT -> "Change placement";
            case REMOVE -> "Remove from layout";
        };
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !area.contains(mouseX, mouseY)) return false;
        int index = lineAt(mouseY);
        if (index < 0) return false;
        context.focus(this);
        focusRow = index;
        if (index >= rows().size()) {
            addRow(index);
            return true;
        }
        for (Column column : COLUMNS) {
            if (cell(index, column).contains(mouseX, mouseY)) {
                if (!usable(index, column)) return true;
                focusColumn = column.ordinal();
                press();
                return true;
            }
        }
        // the grip and the name both start a drag
        draggedRow = index;
        dragY = mouseY;
        return true;
    }

    @Override
    public void mouseDragged(MouseButtonEvent event) {
        dragY = event.y();
    }

    @Override
    public void mouseReleased(MouseButtonEvent event) {
        int source = draggedRow;
        draggedRow = -1;
        var rows = new ArrayList<>(rows());
        if (source < 0 || source >= rows.size()) return;
        int target = Math.clamp(lineAt(event.y()), 0, rows.size() - 1);
        if (target == source) return;
        rows.add(target, rows.remove(source));
        focusRow = target;
        option.setPending(List.copyOf(rows));
        Sounds.click();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!context.isFocused(this)) return false;
        int last = rows().size() + (adding ? choices().size() : 0);
        int key = event.key();
        if (key == InputConstants.KEY_LEFT) focusColumn = Math.max(0, focusColumn - 1);
        else if (key == InputConstants.KEY_RIGHT) focusColumn = Math.min(COLUMNS.length - 1, focusColumn + 1);
        else if (key == InputConstants.KEY_UP) focusRow = Math.max(0, focusRow - 1);
        else if (key == InputConstants.KEY_DOWN) focusRow = Math.min(last, focusRow + 1);
        else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) press();
        else return false;
        return true;
    }

    @Override
    public void focusChanged(boolean focused) {
        if (!focused) draggedRow = -1;
    }

    @Override
    public boolean activate() {
        context.focus(this);
        press();
        return true;
    }

    private void press() {
        var rows = new ArrayList<>(rows());
        if (focusRow >= rows.size()) {
            addRow(focusRow);
            return;
        }
        Column column = COLUMNS[focusColumn];
        if (!usable(focusRow, column)) return;
        var row = rows.get(focusRow);
        switch (column) {
            case UP, DOWN -> {
                int target = focusRow + (column == Column.UP ? -1 : 1);
                Collections.swap(rows, focusRow, target);
                focusRow = target;
            }
            case PLACEMENT -> rows.set(focusRow, !row.shown() ? new Row(row.kind(), true, LEFT)
                    : row.side() == LEFT ? new Row(row.kind(), true, RIGHT) : new Row(row.kind(), false, RIGHT));
            case REMOVE -> {
                rows.remove(focusRow);
                focusRow = Math.min(focusRow, Math.max(0, rows.size() - 1));
            }
        }
        option.setPending(List.copyOf(rows));
        Sounds.click();
    }

    /** {@code index} is the "+ Add stat" line (opens or closes the list) or one of the stats below it. */
    private void addRow(int index) {
        var rows = new ArrayList<>(rows());
        var choices = choices();
        Sounds.click();
        if (index == rows.size()) {
            adding = !adding;
            return;
        }
        int choice = index - rows.size() - 1;
        if (!adding || choice < 0 || choice >= choices.size()) return;
        rows.add(new Row(choices.get(choice), true, LEFT));
        adding = false;
        focusRow = rows.size() - 1;
        focusColumn = Column.PLACEMENT.ordinal();
        option.setPending(List.copyOf(rows));
    }

    @Override
    public Component narration() {
        return Component.literal(rows().size() + " stats");
    }
}
