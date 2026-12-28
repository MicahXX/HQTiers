package me.micahcode.hqtiers.client.leaderboard;

import com.mojang.blaze3d.platform.InputConstants;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.fetching.MojangProfileResolver;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class PlayerComparisonScreen extends Screen {
    private static final int SWAP_WIDTH = 20;
    private static final int TOP = ScreenStyle.HEADER_TOP;
    private final Screen parent;
    private final Column first;
    private final Column second = new Column("");
    private final List<String> rows = new ArrayList<>();
    private int tableTop() { return TOP + 101; }
    private boolean initialLookup;
    private ComparisonView view = ComparisonView.STANDINGS;
    private int scroll;
    private Button compare;
    private long rowsShownAt;

    PlayerComparisonScreen(Screen parent, String name, String other) {
        super(Component.literal("Compare players"));
        this.parent = parent;
        first = new Column(name);
        second.name = other;
        initialLookup = valid(name) && valid(other) && !name.equalsIgnoreCase(other);
        rebuildRows();
    }

    @Override
    protected void init() {
        int left = left();
        int half = panelWidth() / 2;
        int fieldWidth = half - SWAP_WIDTH / 2 - 44;
        field(first, "First player", left + 40, fieldWidth);
        field(second, "Second player", left + panelWidth() - 40 - fieldWidth, fieldWidth);
        addRenderableWidget(LeaderboardButton.create("⇄", left + half - SWAP_WIDTH / 2, TOP + 11, SWAP_WIDTH, 18, false, this::swap))
                .setTooltip(Tooltip.create(Component.literal("Swap players")));
        int tabWidth = Math.min(78, (panelWidth() - 8) / ComparisonView.values().length);
        for (var tab : ComparisonView.values()) {
            var button = addRenderableWidget(LeaderboardButton.create(tab.label, left + tab.ordinal() * (tabWidth + 3), TOP + 44, tabWidth, 17, tab == view, () -> {
                view = tab;
                scroll = 0;
                refreshCells();
                rowsShownAt = LoadingVisuals.now();
                clearWidgets();
                init();
            }));
            button.active = tab != view;
        }
        compare = addRenderableWidget(LeaderboardButton.create("Compare", rightEdge() - 116, height - 22, 58, 18, false, this::compare));
        addRenderableWidget(LeaderboardButton.create("Back", rightEdge() - 54, height - 22, 54, 18, false, this::onClose));
        updateButton();
        if (initialLookup) {
            initialLookup = false;
            lookup(first);
            lookup(second);
        }
    }

    private void compare() {
        scroll = 0;
        lookup(first);
        lookup(second);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && getFocused() instanceof EditBox && compare.active) {
            compare();
            return true;
        }
        return super.keyPressed(event);
    }

    private int rightEdge() {
        return left() + panelWidth();
    }

    private void field(Column column, String label, int x, int w) {
        var input = new LeaderboardField(font, x, TOP + 11, w, 18, label);
        input.setHint(Component.literal(label));
        input.setMaxLength(16);
        input.setValue(column.name);
        input.setResponder(value -> {
            column.name = value.trim();
            column.request++;
            column.uuid = null;
            update(column, null);
            column.status = "";
            updateButton();
        });
        addRenderableWidget(input);
    }

    private void swap() {
        String name = first.name;
        first.name = second.name;
        second.name = name;
        String status = first.status;
        first.status = second.status;
        second.status = status;
        HqTiersStats stats = first.stats;
        first.stats = second.stats;
        second.stats = stats;
        UUID uuid = first.uuid;
        first.uuid = second.uuid;
        second.uuid = uuid;
        first.request++;
        second.request++;
        refreshCells();
        clearWidgets();
        init();
        for (Column column : List.of(first, second)) {
            // a lookup still running for the old side was just cancelled
            if ((column.loading() || column.stats == null && !column.status.isEmpty()) && valid(column.name)) lookup(column);
        }
    }

    private void update(Column column, HqTiersStats stats) {
        column.stats = stats;
        refreshCells();
    }

    private void refreshCells() {
        first.update(first.stats, view, second.stats);
        second.update(second.stats, view, first.stats);
        rebuildRows();
    }

    private void rebuildRows() {
        int before = rows.size();
        rows.clear();
        rows.add("GLOBAL");
        for (String ladder : HqTiersFormatter.KNOWN_LADDERS) {
            boolean loaded = first.stats != null || second.stats != null;
            if (!loaded || first.cells.containsKey(ladder) || second.cells.containsKey(ladder)) rows.add(ladder);
        }
        if (rows.size() != before) rowsShownAt = LoadingVisuals.now();
    }

    private void updateButton() {
        if (compare != null) compare.active = valid(first.name) && valid(second.name)
                && !first.name.equalsIgnoreCase(second.name);
    }

    private static boolean valid(String name) {
        return name.matches("[A-Za-z0-9_]{1,16}");
    }

    private void lookup(Column column) {
        int request = ++column.request;
        column.status = "Loading";
        update(column, null);
        var known = HqTiersClientState.leaderboardClient().knownUuid(column.name);
        if (known != null) {
            loadStats(column, request, known);
            return;
        }
        HqTiersClientState.profileResolver().resolve(column.name).whenComplete((result, error) -> minecraft.execute(() -> {
            if (column.request != request) return;
            if (error != null || result.status() == MojangProfileResolver.Status.ERROR) column.status = "Lookup failed";
            else if (result.status() == MojangProfileResolver.Status.NOT_FOUND) column.status = "Player not found";
            else loadStats(column, request, result.profile().uuid());
        }));
    }

    @Override
    public void tick() {
        super.tick();
        retryStats(first);
        retryStats(second);
    }

    private void retryStats(Column column) {
        if (column.uuid == null || column.stats != null || column.loading()) return;
        var cache = HqTiersClientState.cache();
        var stats = cache.get(column.uuid).orElse(null);
        if (stats != null) {
            column.status = "";
            update(column, stats);
        } else if (cache.status(column.uuid) == HqTiersCache.Status.FAILED) {
            cache.fetchVisible(column.uuid);
        }
    }

    private void loadStats(Column column, int request, UUID uuid) {
        var cache = HqTiersClientState.cache();
        column.uuid = uuid;
        var future = cache.fetchVisible(uuid);
        update(column, cache.get(uuid).orElse(null));
        future.whenComplete((stats, error) -> minecraft.execute(() -> {
            if (column.request != request) return;
            update(column, stats);
            column.status = stats != null ? "" : cache.status(uuid) == HqTiersCache.Status.MISSING
                    ? "No ranked stats" : "Stats unavailable";
        }));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        int left = left();
        int right = left + panelWidth();
        int labelWidth = Math.min(90, panelWidth() / 4);
        int columnWidth = (panelWidth() - labelWidth) / 2;
        ScreenStyle.background(ctx, width, height);
        ScreenStyle.header(ctx, left, right);
        face(ctx, first, left + 8);
        face(ctx, second, right - 8 - ScreenStyle.FACE);
        ctx.fill(left, TOP + 65, right, height - 28, 0xCC1A1408);
        ctx.fill(left, TOP + 65, right, TOP + 81, 0xDD2A1E0C);
        ctx.fill(left, TOP + 80, right, TOP + 81, 0xFFD4AF37);
        super.extractRenderState(ctx, mx, my, delta);
        int x1 = left + labelWidth;
        int x2 = x1 + columnWidth;
        draw(ctx, "Gamemode", left + 6, TOP + 69, 0xFFFFE7A3);
        header(ctx, first, x1, columnWidth, mx, my);
        header(ctx, second, x2, columnWidth, mx, my);
        draw(ctx, "Best", left + 6, TOP + 86, 0xFFB9AA8B);
        best(ctx, first, x1, columnWidth);
        best(ctx, second, x2, columnWidth);
        if (first.stats == null && second.stats == null) {
            if (first.loading() || second.loading()) skeleton(ctx, left, right, x1, x2, columnWidth);
            return;
        }
        int capacity = capacity();
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - capacity));
        int firstLeads = 0, secondLeads = 0, even = 0;
        for (String ladder : rows) {
            int lead = lead(ladder);
            if (lead > 0) firstLeads++;
            else if (lead < 0) secondLeads++;
            else if (first.cells.containsKey(ladder) && second.cells.containsKey(ladder)) even++;
        }
        long now = LoadingVisuals.now();
        for (int index = scroll; index < Math.min(rows.size(), scroll + capacity); index++) {
            float reveal = LoadingVisuals.ease(now - rowsShownAt - (index - scroll) * 25L, 180);
            if (reveal <= 0f) continue;
            int y = tableTop() + (index - scroll) * view.rowHeight + Math.round((1f - reveal) * 5);
            String ladder = rows.get(index);
            if ((index & 1) == 0) ctx.fill(left, y - 2, right, y + view.rowHeight - 3, LoadingVisuals.fade(0x332F2611, reveal));
            int lead = lead(ladder);
            if (lead != 0) {
                int cellLeft = lead > 0 ? x1 - 4 : x2 - 4;
                int cellRight = lead > 0 ? x2 - 5 : right;
                ctx.fill(cellLeft, y - 2, cellRight, y + view.rowHeight - 3, LoadingVisuals.fade(0x1E4ADE80, reveal));
                ctx.fill(cellLeft, y - 2, cellLeft + 2, y + view.rowHeight - 3, LoadingVisuals.fade(0xCC4ADE80, reveal));
            }
            ctx.fill(left + 6, y + view.rowHeight - 3, right - 6, y + view.rowHeight - 2, 0x225C503A);
            ctx.fill(x2 - 5, y - 2, x2 - 4, y + view.rowHeight - 3, 0x225C503A);
            ctx.text(font, HqTiersFormatter.icon(ladder), left + 6, y, LoadingVisuals.fade(0xFFFFFFFF, reveal), true);
            draw(ctx, font.plainSubstrByWidth(HqTiersFormatter.displayName(ladder), labelWidth - 24),
                    left + 20, y, LoadingVisuals.fade(0xFFFFF8E8, reveal));
            drawStats(ctx, first, ladder, x1, y, columnWidth, index);
            drawStats(ctx, second, ladder, x2, y, columnWidth, index);
        }
        String page = (scroll + 1) + "–" + Math.min(rows.size(), scroll + capacity) + " / " + rows.size();
        if (first.stats != null && second.stats != null) {
            int limit = rightEdge() - 122 - (rows.size() > capacity ? font.width(page) + 6 : 0);
            Component tally = Component.literal(first.name + " leads " + firstLeads).withColor(firstLeads >= secondLeads ? ComparisonView.AHEAD : ComparisonView.NEUTRAL)
                    .append(Component.literal("  ·  ").withColor(ComparisonView.NEUTRAL))
                    .append(Component.literal(second.name + " leads " + secondLeads).withColor(secondLeads >= firstLeads ? ComparisonView.AHEAD : ComparisonView.NEUTRAL))
                    .append(Component.literal(even > 0 ? "  ·  " + even + " even" : "").withColor(ComparisonView.NEUTRAL));
            ctx.enableScissor(left, height - 20, limit, height - 6);
            ctx.text(font, tally, left + 2, height - 17, 0xFFFFFFFF, true);
            ctx.disableScissor();
        }
        if (rows.size() > capacity) {
            draw(ctx, page, rightEdge() - 122 - font.width(page), height - 17, 0xFFAA9875);
        }
    }

    private int lead(String ladder) {
        if (first.stats == null || second.stats == null) return 0;
        return view.lead(first.stats.ladder(ladder).orElse(null), second.stats.ladder(ladder).orElse(null));
    }

    private void face(GuiGraphicsExtractor ctx, Column column, int x) {
        if (column.uuid != null) LeaderboardHeads.draw(ctx, column.uuid.toString(), x, TOP + 8, ScreenStyle.FACE);
        else draw(ctx, "?", x + 10, TOP + 16, 0xFF8F7A42);
    }

    private void header(GuiGraphicsExtractor ctx, Column column, int x, int w, int mx, int my) {
        int textX = x;
        if (column.uuid != null) {
            LeaderboardHeads.draw(ctx, column.uuid.toString(), x, TOP + 68, 9);
            textX += 12;
        }
        String name = font.plainSubstrByWidth(column.name, w - (textX - x) - 3);
        boolean hovered = column.uuid != null && overHeader(column, x, w, mx, my);
        ctx.text(font, name, textX, TOP + 69, hovered ? 0xFFFFFFFF : 0xFFFFE7A3, true);
        if (hovered) ctx.fill(textX, TOP + 78, textX + font.width(name), TOP + 79, 0xFFFFE7A3);
    }

    private boolean overHeader(Column column, int x, int w, double mx, double my) {
        return mx >= x && mx < x + w - 4 && my >= TOP + 65 && my < TOP + 81 && !column.name.isEmpty();
    }

    private void best(GuiGraphicsExtractor ctx, Column column, int x, int w) {
        if (column.loading()) {
            LoadingVisuals.spinner(ctx, x + 4, TOP + 89, 0xFFE6C888);
            draw(ctx, "Loading" + LoadingVisuals.dots(), x + 12, TOP + 86, 0xFFE6C888);
            return;
        }
        if (!column.status.isEmpty()) {
            draw(ctx, font.plainSubstrByWidth(column.status, w - 4), x, TOP + 86, 0xFFE6C888);
            return;
        }
        if (column.stats == null) return;
        var bestLadder = column.stats.bestLadder().orElse(null);
        if (bestLadder == null) {
            draw(ctx, "Unranked", x, TOP + 86, ComparisonView.NEUTRAL);
            return;
        }
        Component text = Component.empty().append(HqTiersFormatter.icon(bestLadder.ladder())).append(" ")
                .append(Component.literal(bestLadder.tierLabel()).withColor(bestLadder.tierColorInt()))
                .append(Component.literal("  " + HqTiersFormatter.displayName(bestLadder.ladder())).withColor(ComparisonView.NEUTRAL));
        ctx.enableScissor(x, TOP + 84, x + w - 4, TOP + 96);
        ctx.text(font, text, x, TOP + 86, 0xFFFFFFFF, true);
        ctx.disableScissor();
    }

    private void skeleton(GuiGraphicsExtractor ctx, int left, int right, int x1, int x2, int w) {
        int rowsShown = Math.min(rows.size(), capacity());
        for (int i = 0; i < rowsShown; i++) {
            int y = tableTop() + i * view.rowHeight;
            if ((i & 1) == 0) ctx.fill(left, y - 2, right, y + view.rowHeight - 3, 0x332F2611);
            LoadingVisuals.shimmer(ctx, left + 6, y, left + 54, y + 7, 0x22FFE7A3, i * 80L);
            if (first.loading()) LoadingVisuals.shimmer(ctx, x1, y, x1 + w * 2 / 3, y + 7, 0x22FFE7A3, i * 80L + 40);
            if (second.loading()) LoadingVisuals.shimmer(ctx, x2, y, x2 + w * 2 / 3, y + 7, 0x22FFE7A3, i * 80L + 80);
        }
    }

    private void drawStats(GuiGraphicsExtractor ctx, Column column, String ladder, int x, int y, int w, int index) {
        var cell = column.cells.get(ladder);
        if (cell == null) {
            if (column.loading()) LoadingVisuals.shimmer(ctx, x, y, x + w * 2 / 3, y + 7, 0x22FFE7A3, index * 80L);
            else draw(ctx, "—", x, y, 0xFF96876A);
            return;
        }
        drawCell(ctx, cell.first(), x, y, w);
        if (!cell.second().getString().isEmpty()) drawCell(ctx, cell.second(), x, y + 11, w);
    }

    private void drawCell(GuiGraphicsExtractor ctx, Component text, int x, int y, int w) {
        ctx.enableScissor(x, y - 1, x + w - 3, y + 10);
        ctx.text(font, text, x, y, 0xFFFFFFFF, true);
        ctx.disableScissor();
    }

    private void draw(GuiGraphicsExtractor ctx, String text, int x, int y, int color) {
        ctx.text(font, text, x, y, color, true);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean focused) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int labelWidth = Math.min(90, panelWidth() / 4);
            int columnWidth = (panelWidth() - labelWidth) / 2;
            int x1 = left() + labelWidth;
            for (Column column : List.of(first, second)) {
                int x = column == first ? x1 : x1 + columnWidth;
                if (column.uuid != null && overHeader(column, x, columnWidth, click.x(), click.y())) {
                    minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, column.uuid.toString(), column.name));
                    return true;
                }
            }
        }
        return super.mouseClicked(click, focused);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        scroll = Math.clamp(scroll - (int) Math.signum(vertical), 0, Math.max(0, rows.size() - capacity()));
        return true;
    }

    private int capacity() {
        return Math.max(1, (height - 26 - tableTop()) / view.rowHeight);
    }

    private int panelWidth() {
        return ScreenStyle.panelWidth(width);
    }

    private int left() {
        return (width - panelWidth()) / 2;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class Column {
        String name;
        String status = "";
        int request;
        UUID uuid;
        HqTiersStats stats;
        final Map<String, ComparisonView.Cell> cells = new HashMap<>();

        boolean loading() {
            return status.equals("Loading");
        }

        void update(HqTiersStats value, ComparisonView view, HqTiersStats opponent) {
            stats = value;
            cells.clear();
            if (value == null) return;
            for (var ladder : value.ladders().values()) {
                if (!ladder.ladder().equals("GLOBAL") && !HqTiersFormatter.isGamemode(ladder.ladder())) continue;
                if (ladder.hasPlayedRanked()) cells.put(ladder.ladder(), view.cell(ladder, opponent == null ? null : opponent.ladder(ladder.ladder()).orElse(null)));
            }
        }

        Column(String name) {
            this.name = name;
        }
    }
}
