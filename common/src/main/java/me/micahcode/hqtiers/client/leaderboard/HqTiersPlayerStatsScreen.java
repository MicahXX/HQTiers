package me.micahcode.hqtiers.client.leaderboard;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import me.micahcode.soloconfiglib.api.gui.Rect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HqTiersPlayerStatsScreen extends Screen {
    private static final DateTimeFormatter HOVER_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm", java.util.Locale.ENGLISH);

    private static final int BG_PANEL = 0xCC1A1408;
    private static final int BG_HEADER = 0xDD2A1E0C;
    private static final int BG_ROW_ALT = 0x18FFF4CC;
    private static final int BG_ROW_HOVER = 0x44D4AF37;
    private static final int BG_GRAPH = 0x33000000;

    private static final int ACCENT_GOLD = 0xFFD4AF37;
    private static final int ACCENT_DIM = 0x66D4AF37;

    private static final int BORDER = 0x446B5520;

    private static final int TEXT_TITLE = 0xFFFFD86B;
    private static final int TEXT_HEADER = 0xFFFFE7A3;
    private static final int TEXT_DIM = 0xFF8F7A42;
    private static final int TEXT_WHITE = 0xFFFFF8E8;

    private static final int AXIS_LINE = 0x33FFE7A3;
    private static final int COMPACT_WIDTH = 360;

    private static final int FOOTER_HEIGHT = 26;
    private static final int TILE_GAP = 3;
    private static final int COLUMN_HEADER_HEIGHT = 16;
    private static final int MIN_ROW_HEIGHT = 11;

    private final Screen parent;
    private final UUID uuid;
    private final String fallbackName;
    private HqTiersStats displayedStats;

    private record Tile(String label, Component value, int color) {}

    private int tablePage;
    private boolean paged;
    private List<HqTiersStats.LadderStats> visibleLadders = List.of();
    private String selectedLadder;
    private HistoryRange historyRange = HistoryRange.MONTH;
    private boolean historyFailed;
    private List<RatingHistoryClient.Point> historyPoints = null;
    private boolean historyLoading = false;
    private TrChange historyToday;
    private Map<String, TrChange> today = Map.of();
    private boolean todayRequested;
    private int historyRequest;
    private boolean historyRequested;
    private List<RatingHistoryClient.Point> plottedSource;
    private MatchPlot plot;
    private int plotWidth;
    private int minRating;
    private int maxRating;
    private int[] graphXPositions = null;
    private int[] graphYPositions = null;
    private long plotShownAt;
    private long tableShownAt;
    private long lastFrame;
    private float[] hoverMix = new float[0];
    private int tooltipIndex = -1;
    private long tooltipSince;
    private RangeSummary summary;

    public HqTiersPlayerStatsScreen(Screen parent, String uuid, String fallbackName, String autoOpenLadder) {
        super(Component.literal("HqTiers Player Stats"));
        this.parent = parent;
        this.uuid = UUID.fromString(uuid);
        this.fallbackName = fallbackName;
        this.selectedLadder = autoOpenLadder == null || autoOpenLadder.equalsIgnoreCase("GLOBAL")
                ? null : autoOpenLadder.toLowerCase(java.util.Locale.ROOT);
        if (selectedLadder != null) this.historyLoading = true;
    }

    public HqTiersPlayerStatsScreen(Screen parent, String uuid, String fallbackName) {
        this(parent, uuid, fallbackName, null);
    }

    private int panelWidth() {
        return ScreenStyle.panelWidth(width);
    }

    private boolean compact() {
        return panelWidth() < COMPACT_WIDTH;
    }

    private int panelLeft() {
        return width / 2 - panelWidth() / 2;
    }

    private int panelRight() {
        return width / 2 + panelWidth() / 2;
    }

    private int headerTop() {
        return ScreenStyle.HEADER_TOP;
    }

    private int headerBottom() {
        return ScreenStyle.HEADER_BOTTOM;
    }

    private int tableTop() {
        return headerBottom() + 4;
    }

    private int tableBottom() {
        return height - FOOTER_HEIGHT;
    }

    private int rowBoundary(int index) {
        int top = tableTop() + 4 + COLUMN_HEADER_HEIGHT;
        return top + (tableBottom() - top) * index / Math.max(1, visibleLadders.size());
    }

    @Override
    protected void init() {
        clearWidgets();

        int backWidth = compact() ? 56 : 78;
        addRenderableWidget(LeaderboardButton.create("Back", panelRight() - backWidth - 4, height - FOOTER_HEIGHT + 4,
                backWidth, 18, false, this::onClose));
        if (selectedLadder == null) {
            addRenderableWidget(LeaderboardButton.create("Compare", panelRight() - 2 * backWidth - 7, height - FOOTER_HEIGHT + 4,
                    backWidth, 18, false, this::openComparison));
        }

        HqTiersClientState.cache().fetchNow(uuid);
        displayedStats = HqTiersClientState.cache().get(uuid).orElse(null);
        if (selectedLadder == null && displayedStats != null) {
            addLadderButtons(displayedStats);
            if (!todayRequested) loadToday(displayedStats);
        }

        if (selectedLadder != null) addRangeButtons(backWidth);
        if (selectedLadder != null && historyFailed && displayedStats != null) {
            addRenderableWidget(LeaderboardButton.create("Retry history", width / 2 - 42, (tableTop() + tableBottom()) / 2 + 14,
                    84, 18, false, () -> {
                loadHistory();
                init();
            }));
        }
        if (selectedLadder != null && historyPoints == null && !historyRequested) {
            loadHistory();
        }
    }

    @Override
    public void tick() {
        super.tick();
        HqTiersStats stats = HqTiersClientState.cache().get(uuid).orElse(null);
        if (stats == null && HqTiersClientState.cache().status(uuid) == HqTiersCache.Status.FAILED) {
            HqTiersClientState.cache().fetchVisible(uuid);
        }
        if (stats != displayedStats) {
            displayedStats = stats;
            todayRequested = false;
            if (selectedLadder == null || historyFailed) init();
        }
    }

    // a request per gamemode, so only for yourself
    private void loadToday(HqTiersStats stats) {
        todayRequested = true;
        if (!uuid.equals(minecraft.getUser().getProfileId())) return;
        TrGained.today(uuid, stats).thenAccept(changes -> minecraft.execute(() -> today = changes));
    }

    private void loadHistory() {
        historyRequested = true;
        historyLoading = true;
        int request = ++historyRequest;
        String ladder = selectedLadder;
        historyFailed = false;
        HqTiersClientState.leaderboardClient().history().load(uuid, ladder, historyRange)
                .whenComplete((points, error) -> minecraft.execute(() -> {
                    if (request != historyRequest || !ladder.equals(selectedLadder)) return;
                    historyLoading = false;
                    historyFailed = error != null;
                    historyPoints = historyFailed ? List.of() : points;
                    historyToday = TrChange.since(historyPoints, TrChange.startOfDay());
                    if (historyFailed) init();
                }));
    }

    private void addRangeButtons(int backWidth) {
        int left = panelLeft() + 4;
        int available = Math.min(240, panelWidth() - backWidth - 14);
        HistoryRange[] ranges = HistoryRange.values();
        for (int i = 0; i < ranges.length; i++) {
            HistoryRange range = ranges[i];
            int x = left + available * i / (ranges.length + 1);
            int right = range == HistoryRange.ALL_TIME ? left + available
                    : left + available * (i + 1) / (ranges.length + 1);
            addRenderableWidget(LeaderboardButton.create(range.label, x, height - FOOTER_HEIGHT + 4, right - x - 1, 18,
                    range == historyRange, () -> {
                historyRange = range;
                loadHistory();
                init();
            }));
        }
    }

    private void addLadderButtons(HqTiersStats stats) {
        List<HqTiersStats.LadderStats> ladders = sortedLadders(stats);
        int capacity = Math.max(1, (tableBottom() - tableTop() - 4 - COLUMN_HEADER_HEIGHT) / MIN_ROW_HEIGHT);
        int lastPage = Math.max(0, (ladders.size() - 1) / capacity);
        tablePage = Math.min(tablePage, lastPage);
        int pageSize = Math.ceilDiv(ladders.size(), lastPage + 1);
        int first = tablePage * pageSize;
        visibleLadders = ladders.subList(first, Math.min(ladders.size(), first + pageSize));
        paged = lastPage > 0;
        if (paged) {
            addPageButton("<", panelLeft() + 4, -1, tablePage > 0);
            addPageButton(">", panelLeft() + 27, 1, tablePage < lastPage);
        }
        for (int i = 0; i < visibleLadders.size(); i++) {
            String id = visibleLadders.get(i).ladder();
            int top = rowBoundary(i);
            Button button = Button.builder(Component.literal(HqTiersFormatter.displayName(id)), b -> openLadder(id))
                    .bounds(panelLeft() + 2, top, panelWidth() - 4, rowBoundary(i + 1) - top).build();
            addWidget(button);
        }
    }

    private void addPageButton(String label, int x, int step, boolean enabled) {
        Button button = LeaderboardButton.create(label, x, height - FOOTER_HEIGHT + 4, 20, 18, false, () -> {
            tablePage += step;
            tableShownAt = LoadingVisuals.now();
            init();
        });
        button.active = enabled;
        addRenderableWidget(button);
    }

    private void openComparison() {
        // opened with a UUID there's no name to compare
        boolean self = fallbackName.length() > 16 || fallbackName.equalsIgnoreCase(minecraft.getUser().getName());
        minecraft.gui.setScreen(new PlayerComparisonScreen(this, minecraft.getUser().getName(), self ? "" : fallbackName));
    }

    private void openLadder(String id) {
        historyRange = HistoryRange.MONTH;
        historyFailed = false;
        selectedLadder = id.toLowerCase(java.util.Locale.ROOT);
        historyRequest++;
        historyRequested = false;
        historyPoints = null;
        historyToday = null;
        graphXPositions = null;
        graphYPositions = null;
        init();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX();
        int my = ctx.mouseY();
        int pl = panelLeft(), pr = panelRight();
        int ht = headerTop(), hb = headerBottom();
        int tt = tableTop(), tb = tableBottom();

        ScreenStyle.background(ctx, width, height);
        ctx.fillGradient(pl - 3, ht - 2, pr + 3, tb + 3, 0x552A1E0C, 0x00000000);

        ctx.fill(pl, tt, pr, height, BG_PANEL);
        ctx.fill(pl, tt, pr, tt + 1, BORDER);
        ctx.fill(pl, tb - 1, pr, tb, BORDER);
        ctx.fill(pl, tt, pl + 1, height, BORDER);
        ctx.fill(pr - 1, tt, pr, height, BORDER);

        super.extractRenderState(ctx);

        // the rows are made for these, newer ones come with the next tick
        HqTiersStats playerStats = displayedStats;
        renderHeader(ctx, playerStats, pl, pr, ht);
        if (playerStats == null) {
            HqTiersCache.Status status = HqTiersClientState.cache().status(uuid);
            String msg = switch (status) {
                case MISSING -> "No ranked stats found for this player.";
                case FAILED -> "Could not load stats. Retrying…";
                default -> "";
            };
            if (msg.isEmpty()) {
                if (selectedLadder == null) renderTableSkeleton(ctx, pl, pr, tt, tb);
                LoadingVisuals.panel(ctx, font, "Loading stats", width / 2, (tt + tb) / 2);
                return;
            }
            ctx.centeredText(font, msg, width / 2, tt + 40, 0xFFFFD166);
            if (status == HqTiersCache.Status.FAILED) LoadingVisuals.spinner(ctx, width / 2, tt + 58, 0xFFFFD166);
            return;
        }

        if (tableShownAt == 0) tableShownAt = LoadingVisuals.now();

        if (selectedLadder != null) {
            renderGraph(ctx, playerStats, pl, pr, tt, tb, mx, my);
        } else {
            renderTable(ctx, playerStats, pl, pr, tt, tb, mx, my);
        }
    }

    private void renderTableSkeleton(GuiGraphicsExtractor ctx, int pl, int pr, int tt, int tb) {
        int pw = pr - pl;
        boolean compact = compact();
        int hy = tt + 4;
        ctx.fill(pl + 2, hy, pr - 2, hy + COLUMN_HEADER_HEIGHT - 2, BG_HEADER);
        ctx.fill(pl + 2, hy + COLUMN_HEADER_HEIGHT - 2, pr - 2, hy + COLUMN_HEADER_HEIGHT - 1, ACCENT_DIM);
        int top = tt + 4 + COLUMN_HEADER_HEIGHT;
        int rows = HqTiersFormatter.KNOWN_LADDERS.size();
        int columns = compact ? 4 : 6;
        for (int i = 0; i < rows; i++) {
            int y = top + (tb - top) * i / rows;
            int bottom = top + (tb - top) * (i + 1) / rows;
            if (i % 2 == 0) ctx.fill(pl + 2, y, pr - 2, bottom, BG_ROW_ALT);
            int textY = (y + bottom - font.lineHeight) / 2 + 1;
            for (int c = 0; c < columns; c++) {
                int x = pl + col(pw, c, compact);
                int w = c == 0 ? 54 + (i * 13 % 24) : 24;
                LoadingVisuals.shimmer(ctx, x, textY, x + w, textY + 7, 0x22FFE7A3, i * 70L + c * 25L);
            }
        }
    }

    private void renderHeader(GuiGraphicsExtractor ctx, HqTiersStats stats, int left, int right, int top) {
        var draw = ScreenStyle.draw(ctx);
        ScreenStyle.header(ctx, left, right);
        LeaderboardHeads.draw(ctx, uuid.toString(), left + 8, top + 8, ScreenStyle.FACE);
        int nameX = left + 40;

        var tiles = stats == null ? new ArrayList<Tile>() : selectedLadder == null ? globalTiles(stats) : ladderTiles(stats);
        int tilesX = right - 6 - tilesWidth(tiles);
        // the last one matters least
        while (tiles.size() > 1 && tilesX - nameX - 6 < font.width(fallbackName)) {
            tiles.removeLast();
            tilesX = right - 6 - tilesWidth(tiles);
        }
        int textWidth = tilesX - nameX - 6;
        draw.text(Component.literal(fallbackName), nameX, top + 11, textWidth, TEXT_WHITE, true);
        draw.text(subtitle(stats), nameX, top + 23, textWidth, TEXT_WHITE, true);

        for (Tile tile : tiles) {
            var box = new Rect(tilesX, top + 6, tileWidth(tile), 28);
            draw.well(box);
            draw.text(tile.label(), box.x() + 6, box.y() + 5, 0xFFB5A98E, true);
            draw.text(tile.value(), box.x() + 6, box.y() + 16, tile.color(), true);
            tilesX = box.right() + TILE_GAP;
        }
    }

    private int tileWidth(Tile tile) {
        return Math.max(font.width(tile.label()), font.width(tile.value())) + 12;
    }

    private int tilesWidth(List<Tile> tiles) {
        return tiles.stream().mapToInt(this::tileWidth).sum() + Math.max(0, tiles.size() - 1) * TILE_GAP;
    }

    private Component subtitle(HqTiersStats stats) {
        if (selectedLadder != null) {
            return Component.empty().append(HqTiersFormatter.icon(selectedLadder))
                    .append(Component.literal(" " + HqTiersFormatter.displayName(selectedLadder) + " history").withColor(0xFFE7A3));
        }
        var best = stats == null ? null : stats.bestLadder().orElse(null);
        if (best == null) return Component.literal(stats == null ? "" : "Unranked").withColor(0x8F7A42);
        return Component.empty().append(HqTiersFormatter.icon(best.ladder()))
                .append(Component.literal(" " + best.tierLabel()).withColor(best.tierColorInt()))
                .append(Component.literal(" " + HqTiersFormatter.displayName(best.ladder())).withColor(0xB5A98E));
    }

    private List<Tile> globalTiles(HqTiersStats stats) {
        var tiles = new ArrayList<Tile>();
        var global = stats.ladders().get("GLOBAL");
        if (global == null) return tiles;
        tiles.add(new Tile("Global", Component.empty().append(HqTiersFormatter.icon("GLOBAL"))
                .append(Component.literal(global.hasPosition() ? " #" + global.position() : " Unranked").withColor(0xFFD86B)), TEXT_WHITE));
        if (!today.isEmpty()) tiles.add(new Tile("Today", TrChange.sum(today.values()).text(), TEXT_WHITE));
        tiles.add(new Tile("Record", record(global), TEXT_WHITE));
        tiles.add(new Tile("Win rate", Component.literal(winRate(global)), wlColor(global.wins(), global.losses())));
        return tiles;
    }

    private List<Tile> ladderTiles(HqTiersStats stats) {
        var tiles = new ArrayList<Tile>();
        var ladder = stats.ladders().get(selectedLadder.toUpperCase(java.util.Locale.ROOT));
        if (ladder == null) return tiles;
        String label = ladder.tierLabel();
        boolean unranked = label.isEmpty() || label.equalsIgnoreCase("Unranked");
        tiles.add(new Tile("Tier", Component.literal(unranked ? "Unranked" : label + "  " + ladder.progressText(true)),
                unranked ? TEXT_DIM : 0xFF000000 | ladder.tierColorInt()));
        if (ladder.hasPosition()) tiles.add(new Tile("Rank", Component.literal("#" + ladder.position()), 0xFFFFD700));
        if (historyToday != null && historyToday.played()) tiles.add(new Tile("Today", historyToday.text(), TEXT_WHITE));
        tiles.add(new Tile("Record", record(ladder), TEXT_WHITE));
        tiles.add(new Tile("Win rate", Component.literal(winRate(ladder)), wlColor(ladder.wins(), ladder.losses())));
        return tiles;
    }

    private static Component record(HqTiersStats.LadderStats ladder) {
        return Component.literal(ladder.wins() + "W ").withColor(0x4ADE80)
                .append(Component.literal(ladder.losses() + "L").withColor(0xF87171));
    }

    private void renderTable(GuiGraphicsExtractor ctx, HqTiersStats stats,
                             int pl, int pr, int tt, int tb, int mx, int my) {
        int pw = pr - pl;
        boolean compact = compact();

        List<HqTiersStats.LadderStats> ladders = visibleLadders;
        var best = stats.bestLadder().orElse(null);

        int hy = tt + 4;
        ctx.fill(pl + 2, hy, pr - 2, hy + COLUMN_HEADER_HEIGHT - 2, BG_HEADER);
        ctx.fill(pl + 2, hy + COLUMN_HEADER_HEIGHT - 2, pr - 2, hy + COLUMN_HEADER_HEIGHT - 1, ACCENT_DIM);

        ctx.text(font, "GAMEMODE", pl + col(pw, 0, compact), hy + 4, TEXT_HEADER, true);
        ctx.text(font, "TIER", pl + col(pw, 1, compact), hy + 4, TEXT_HEADER, true);
        ctx.text(font, "TR", pl + col(pw, 2, compact), hy + 4, TEXT_HEADER, true);
        ctx.text(font, "RANK", pl + col(pw, 3, compact), hy + 4, TEXT_HEADER, true);
        if (!compact) {
            ctx.text(font, "W / L", pl + col(pw, 4, false), hy + 4, TEXT_HEADER, true);
            ctx.text(font, "WIN %", pl + col(pw, 5, false), hy + 4, TEXT_HEADER, true);
        }

        if (ladders.isEmpty()) {
            ctx.centeredText(font, "No ranked data.", width / 2, tt + 50, TEXT_DIM);
            return;
        }

        long now = LoadingVisuals.now();
        float step = lastFrame == 0 ? 1f : Math.min(1f, (now - lastFrame) / 110f);
        lastFrame = now;
        if (hoverMix.length != ladders.size()) hoverMix = new float[ladders.size()];
        float pulse = 0.88f + 0.12f * (float) Math.sin(now / 500.0);
        for (int i = 0; i < ladders.size(); i++) {
            HqTiersStats.LadderStats l = ladders.get(i);
            int y = rowBoundary(i);
            int bottom = rowBoundary(i + 1);
            int textY = (y + bottom - font.lineHeight) / 2;
            boolean isBest = l.equals(best);
            boolean hovered = mx >= pl + 2 && mx <= pr - 2
                    && my >= y && my < bottom;
            hoverMix[i] = hovered ? Math.min(1f, hoverMix[i] + step) : Math.max(0f, hoverMix[i] - step);
            float r = LoadingVisuals.ease(now - tableShownAt - i * 15L, 160);
            if (r <= 0f) continue;
            int shift = Math.round((1f - r) * 4);

            if (i % 2 == 0) ctx.fill(pl + 2, y, pr - 2, bottom, LoadingVisuals.fade(BG_ROW_ALT, r));
            if (hoverMix[i] > 0f) ctx.fill(pl + 2, y, pr - 2, bottom, LoadingVisuals.fade(BG_ROW_HOVER, hoverMix[i] * r));

            if (hoverMix[i] > 0f) {
                ScreenStyle.draw(ctx).chevronRight(pr - 9, (y + bottom) / 2 - 3, LoadingVisuals.fade(ACCENT_GOLD, hoverMix[i] * r));
            }

            if (isBest) {
                ctx.fill(pl + 2, y, pr - 2, bottom, LoadingVisuals.fade(0x25FFD86B, pulse * r));
                ctx.fill(pl + 2, y, pl + 4, bottom, LoadingVisuals.fade(ACCENT_GOLD, r));
            }

            String rawTierLabel = l.tierLabel();
            boolean unranked = rawTierLabel.isEmpty() || rawTierLabel.equalsIgnoreCase("Unranked");

            int nameX = pl + col(pw, 0, compact) + shift;
            int tierX = pl + col(pw, 1, compact) + shift;
            int trX = pl + col(pw, 2, compact) + shift;
            String name = HqTiersFormatter.displayName(l.ladder());
            ctx.text(font, HqTiersFormatter.icon(l.ladder()), nameX, textY, LoadingVisuals.fade(TEXT_WHITE, r), true);
            ctx.text(font, font.plainSubstrByWidth(name, tierX - nameX - 17), nameX + 14, textY,
                    LoadingVisuals.fade(hoverMix[i] > 0.5f ? TEXT_TITLE : TEXT_WHITE, r), true);
            var tag = new Rect(nameX + 18 + font.width(name), textY - 2, font.width("LTM") + 6, font.lineHeight + 2);
            if (l.ladder().equals("LIMITED") && tag.right() < tierX - 3) {
                var draw = ScreenStyle.draw(ctx);
                draw.fill(tag, LoadingVisuals.fade(0xFF14301C, r));
                draw.outline(tag, LoadingVisuals.fade(0xFF2F7D46, r));
                ctx.text(font, "LTM", tag.x() + 3, textY, LoadingVisuals.fade(0xFF4ADE80, r), false);
            }
            int color = unranked ? TEXT_DIM : 0xFF000000 | l.tierColorInt();
            String tier = font.plainSubstrByWidth(unranked ? "Unranked" : rawTierLabel, trX - tierX - 6);
            if (isBest) {
                int right = tierX + font.width(tier) + 2;
                ctx.fill(tierX - 3, textY - 2, right + 1, textY + font.lineHeight + 1, LoadingVisuals.fade(0x44FFD86B, pulse * r));
                ctx.fill(tierX - 2, textY - 1, right, textY + font.lineHeight, LoadingVisuals.fade(0xFF57421C, r));
            }
            ctx.text(font, tier, tierX, textY, LoadingVisuals.fade(isBest ? TEXT_TITLE : color, r), true);
            TrChange change = unranked ? null : today.get(l.ladder());
            String rating = unranked ? "—" : l.progressText(!compact && change == null);
            ctx.text(font, rating, trX, textY, LoadingVisuals.fade(color, r), true);
            if (change != null) {
                int changeX = trX + font.width(rating) + 4;
                if (changeX + font.width(change.signed()) < pl + col(pw, 3, compact) + shift) {
                    ctx.text(font, change.signed(), changeX, textY, LoadingVisuals.fade(0xFF000000 | change.color(), r), true);
                }
            }

            String rankStr = l.hasPosition() ? "#" + l.position() : "—";
            int rankCol = l.hasPosition() ? 0xFFFFD700 : TEXT_DIM;
            ctx.text(font, rankStr, pl + col(pw, 3, compact) + shift, textY, LoadingVisuals.fade(rankCol, r), true);

            if (!compact) {
                ctx.text(font, l.wins() + " / " + l.losses(),
                        pl + col(pw, 4, false) + shift, textY, LoadingVisuals.fade(wlColor(l.wins(), l.losses()), r), true);
                ctx.text(font, winRate(l),
                        pl + col(pw, 5, false) + shift, textY, LoadingVisuals.fade(wlColor(l.wins(), l.losses()), r), true);
            }
        }

        if (paged) return;
        String hint = compact ? "Click a gamemode" : "Click a gamemode to see its rating history";
        ctx.text(font, font.plainSubstrByWidth(hint, pw - 2 * (compact ? 56 : 78) - 22), pl + 8, tb + 9, TEXT_DIM, true);
    }

    private static int col(int pw, int col, boolean compact) {
        if (compact) {
            return switch (col) {
                case 1 -> pw * 40 / 100;
                case 2 -> pw * 62 / 100;
                case 3 -> pw * 82 / 100;
                default -> 8;
            };
        }
        return switch (col) {
            case 1 -> pw * 26 / 100;
            case 2 -> pw * 40 / 100;
            case 3 -> pw * 52 / 100;
            case 4 -> pw * 66 / 100;
            case 5 -> pw * 84 / 100;
            default -> 10;
        };
    }

    private void renderGraph(GuiGraphicsExtractor ctx, HqTiersStats stats,
                             int pl, int pr, int tt, int tb, int mx, int my) {
        boolean compact = compact();
        HqTiersStats.LadderStats ladder = stats.ladders().get(
                selectedLadder.toUpperCase(java.util.Locale.ROOT)
        );

        int gl = pl + (compact ? 34 : 44);
        int gr = pr - (compact ? 10 : 14);
        int gt = tt + 22;
        int gbt = tb - 18;
        int gw = gr - gl;
        int gh = gbt - gt;

        ctx.fill(gl, gt, gr, gbt, BG_GRAPH);
        ctx.fill(gl - 1, gt, gl, gbt + 1, 0x884C7BA7);
        ctx.fill(gl, gbt, gr, gbt + 1, 0x884C7BA7);

        if (historyLoading) {
            for (int i = 0; i < 4; i++) {
                LoadingVisuals.shimmer(ctx, gl + 4 + (gw - 8) * i / 4, tt + 8, gl + (gw - 8) * (i + 1) / 4 - 6, tt + 15,
                        0x22FFE7A3, i * 90L);
            }
            int wave = (int) (LoadingVisuals.now() / 12 % Math.max(1, gw));
            for (int x = 0; x < gw; x += 3) {
                double phase = (x + wave) / 22.0;
                int y = gt + gh / 2 + (int) (Math.sin(phase) * gh / 8);
                ctx.fill(gl + x, y, gl + x + 2, y + 2, 0x22FFE7A3);
            }
            LoadingVisuals.panel(ctx, font, "Loading history", width / 2, gt + gh / 2);
            return;
        }
        if (historyPoints == null || historyPoints.isEmpty()) {
            ctx.centeredText(font, historyFailed ? "Could not load history." : historyRange == HistoryRange.ALL_TIME ? "No history data." : "No matches in this period.", width / 2, gt + gh / 2 - (historyFailed ? 16 : 4), TEXT_DIM);
            return;
        }

        if (plottedSource != historyPoints || plotWidth != gw) {
            plotWidth = gw;
            if (plottedSource != historyPoints) plotShownAt = LoadingVisuals.now();
            plottedSource = historyPoints;
            plot = MatchPlot.of(historyPoints, gw);
            minRating = historyPoints.stream().mapToInt(RatingHistoryClient.Point::elo).min().orElse(0);
            maxRating = historyPoints.stream().mapToInt(RatingHistoryClient.Point::elo).max().orElse(1);
            summary = RangeSummary.of(historyPoints);
        }
        renderRangeSummary(ctx, summary, gl, gr, tt + 8, compact,
                LoadingVisuals.ease(LoadingVisuals.now() - plotShownAt - 100, 200));
        int n = plot.indices().length;
        int minElo = minRating;
        int maxElo = maxRating;
        int pad = Math.max(15, (maxElo - minElo) / 8);
        minElo -= pad;
        maxElo += pad;
        int eloRange = Math.max(1, maxElo - minElo);

        int gridLines = compact ? 3 : 4;
        for (int i = 0; i <= gridLines; i++) {
            int gridElo = minElo + eloRange * i / gridLines;
            int gy = gbt - (gridElo - minElo) * gh / eloRange;
            ctx.fill(gl, gy, gr, gy + 1, i == 0 ? 0x448EA7D2 : AXIS_LINE);
            String label = Integer.toString(gridElo);
            int labelY = Math.min(gy - 9, gbt - 9);
            ctx.text(font, label,
                    gl - font.width(label) - 3, labelY, TEXT_DIM, true);
        }

        if (graphXPositions == null || graphXPositions.length != n) {
            graphXPositions = new int[n];
            graphYPositions = new int[n];
        }
        for (int i = 0; i < n; i++) {
            graphXPositions[i] = gl + plot.x(i, gw);
            graphYPositions[i] = gbt - (historyPoints.get(plot.indices()[i]).elo() - minElo) * gh / eloRange;
        }

        int tierRaw = ladder != null ? ladder.tierColorInt() : 0x3B82F6;
        int fillColor = (0x22 << 24) | (tierRaw & 0xFFFFFF);
        int peakY = gbt - (maxRating - minElo) * gh / eloRange;
        int lowY = gbt - (minRating - minElo) * gh / eloRange;
        dashedLine(ctx, gl, gr, peakY, 0x66FFD86B);
        if (lowY != peakY) dashedLine(ctx, gl, gr, lowY, 0x66F87171);
        String peakLabel = "Peak " + maxRating;
        String lowLabel = "Low " + minRating;
        float labels = LoadingVisuals.ease(LoadingVisuals.now() - plotShownAt - 200, 200);
        if (labels > 0f) {
            ctx.text(font, peakLabel, gr - font.width(peakLabel) - 2, Math.max(gt + 1, peakY - 9), LoadingVisuals.fade(0xAAFFD86B, labels), true);
            if (lowY != peakY) ctx.text(font, lowLabel, gr - font.width(lowLabel) - 2, Math.min(gbt - 9, lowY + 2), LoadingVisuals.fade(0xAAF87171, labels), true);
        }

        float reveal = LoadingVisuals.ease(LoadingVisuals.now() - plotShownAt, 400);
        int revealRight = n == 1 ? gr + 3 : gl + Math.round((gw + 3) * reveal);
        ctx.enableScissor(gl - 3, gt, revealRight, gbt + 1);

        for (int i = 1; i < n; i++) {
            int x1 = graphXPositions[i - 1], y1 = graphYPositions[i - 1];
            int x2 = graphXPositions[i], y2 = graphYPositions[i];
            fillTrapezoid(ctx, x1, y1, x2, y2, gbt, fillColor);
        }

        for (int i = 1; i < n; i++) {
            int x1 = graphXPositions[i - 1], y1 = graphYPositions[i - 1];
            int x2 = graphXPositions[i], y2 = graphYPositions[i];
            drawThickLine(ctx, x1, y1, x2, y2, 0xFF000000 | historyPoints.get(plot.indices()[i]).color());
        }

        if (n == 1 || gw / (n - 1) >= 7) {
            for (int i = 0; i < n; i++) {
                int x = graphXPositions[i], y = graphYPositions[i];
                int dotCol = 0xFF000000 | historyPoints.get(plot.indices()[i]).color();
                ctx.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
                ctx.fill(x - 1, y - 1, x + 2, y + 2, dotCol);
            }
        }
        int peakIndex = -1, lowIndex = -1;
        for (int i = 0; i < n; i++) {
            int elo = historyPoints.get(plot.indices()[i]).elo();
            if (peakIndex < 0 && elo == maxRating) peakIndex = i;
            if (elo == minRating) lowIndex = i;
        }
        if (peakIndex >= 0) marker(ctx, graphXPositions[peakIndex], graphYPositions[peakIndex], 0xFFFFD86B);
        if (lowIndex >= 0 && minRating != maxRating) marker(ctx, graphXPositions[lowIndex], graphYPositions[lowIndex], 0xFFF87171);
        ctx.disableScissor();

        String label = "Match 1";
        int x = n == 1 ? gl + (gw - font.width(label)) / 2 : gl;
        ctx.text(font, label, x, gbt + 4, TEXT_DIM, true);
        if (n > 1) {
            label = "Match " + plot.matchCount();
            x = gr - font.width(label);
            ctx.text(font, label, x, gbt + 4, TEXT_DIM, true);
        }
        if (mx >= gl && mx <= gr && my >= gt && my <= gbt) {
            int closest = 0;
            for (int i = 1; i < n; i++) {
                int dx = Math.abs(mx - graphXPositions[i]);
                int bestDx = Math.abs(mx - graphXPositions[closest]);
                if (dx < bestDx || (dx == bestDx && Math.abs(my - graphYPositions[i]) < Math.abs(my - graphYPositions[closest]))) {
                    closest = i;
                }
            }
            if (tooltipIndex < 0) tooltipSince = LoadingVisuals.now();
            tooltipIndex = closest;
            renderTooltip(ctx, closest, gl, gr, gt, gbt, LoadingVisuals.ease(LoadingVisuals.now() - tooltipSince, 90));
        } else {
            tooltipIndex = -1;
        }
    }

    private static void marker(GuiGraphicsExtractor ctx, int x, int y, int color) {
        ctx.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
        ctx.fill(x - 2, y - 2, x + 3, y + 3, color);
        ctx.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
    }

    private static void dashedLine(GuiGraphicsExtractor ctx, int left, int right, int y, int color) {
        for (int x = left; x < right; x += 6) ctx.fill(x, y, Math.min(right, x + 3), y + 1, color);
    }

    private void renderRangeSummary(GuiGraphicsExtractor ctx, RangeSummary summary, int left, int right, int y, boolean compact, float alpha) {
        if (summary == null || alpha <= 0f) return;

        List<String[]> chips = new java.util.ArrayList<>();
        chips.add(new String[]{"Peak ", Integer.toString(summary.peak()), Integer.toString(0xFFFFD86B)});
        chips.add(new String[]{"Low ", Integer.toString(summary.low()), Integer.toString(0xFFF87171)});
        if (!compact) chips.add(new String[]{"Avg ", Integer.toString(summary.average()), Integer.toString(TEXT_WHITE)});
        int netColor = summary.net() == 0 ? TEXT_WHITE : summary.net() > 0 ? 0xFF4ADE80 : 0xFFF87171;
        chips.add(new String[]{"Net ", signed(summary.net()), Integer.toString(netColor)});
        if (!compact && summary.wins() + summary.losses() > 0) {
            chips.add(new String[]{"W/L ", summary.wins() + "-" + summary.losses(), Integer.toString(wlColor(summary.wins(), summary.losses()))});
        }
        if (!compact && summary.streak() != 0) {
            String streak = (summary.streak() > 0 ? "W" : "L") + Math.abs(summary.streak());
            chips.add(new String[]{"Streak ", streak, Integer.toString(summary.streak() > 0 ? 0xFF4ADE80 : 0xFFF87171)});
        }
        int width = right - left;
        for (int i = 0; i < chips.size(); i++) {
            String[] chip = chips.get(i);
            int total = font.width(chip[0]) + font.width(chip[1]);
            int center = left + width * (2 * i + 1) / (2 * chips.size());
            int x = center - total / 2;
            ctx.text(font, chip[0], x, y, LoadingVisuals.fade(TEXT_DIM, alpha), true);
            ctx.text(font, chip[1], x + font.width(chip[0]), y, LoadingVisuals.fade(Integer.parseInt(chip[2]), alpha), true);
        }
    }

    private record RangeSummary(int peak, int low, int average, int net, int wins, int losses, int streak) {
        static RangeSummary of(List<RatingHistoryClient.Point> points) {
            if (points.isEmpty()) return null;
            int peak = Integer.MIN_VALUE, low = Integer.MAX_VALUE, wins = 0, losses = 0;
            long total = 0;
            for (var point : points) {
                peak = Math.max(peak, point.elo());
                low = Math.min(low, point.elo());
                total += point.elo();
                if (point.delta() != null && point.delta() > 0) wins++;
                else if (point.delta() != null && point.delta() < 0) losses++;
            }
            int streak = 0;
            for (int i = points.size() - 1; i >= 0; i--) {
                Integer delta = points.get(i).delta();
                if (delta == null || delta == 0) break;
                int sign = delta > 0 ? 1 : -1;
                if (streak != 0 && Integer.signum(streak) != sign) break;
                streak += sign;
            }
            int net = points.getLast().elo() - points.getFirst().elo();
            if (points.getFirst().delta() != null) net += points.getFirst().delta();
            return new RangeSummary(peak, low, (int) Math.round((double) total / points.size()), net, wins, losses, streak);
        }
    }

    private void renderTooltip(GuiGraphicsExtractor ctx, int idx, int gl, int gr, int gt, int gbt, float alpha) {
        int match = plot.indices()[idx];
        var point = historyPoints.get(match);
        String date = HOVER_DATE.format(Instant.ofEpochMilli(point.timestamp()).atZone(ZoneId.systemDefault()));
        String ratingDelta = point.delta() == null ? "" : signed(point.delta());
        String progressDelta = point.trDelta() == null ? "" : signed(point.trDelta());
        int ratingWidth = font.width("Rating") + font.width(Integer.toString(point.elo())) + font.width(ratingDelta) + 50;
        int progressWidth = font.width("TR") + font.width(point.progressText()) + font.width(progressDelta) + 50;
        int tw = Math.min(width - 12, Math.max(184, Math.max(font.width(date) + 16, Math.max(ratingWidth, progressWidth))));
        int th = point.tier() == null ? 50 : 78;
        int tx = graphXPositions[idx] + 10;
        if (tx + tw > width - 6) tx = graphXPositions[idx] - tw - 10;
        tx = Math.clamp(tx, 6, Math.max(6, width - tw - 6));
        boolean fitsGraph = gbt - gt >= th + 4;
        int minY = fitsGraph ? gt + 2 : headerTop() + 2;
        int maxY = fitsGraph ? gbt - th - 2 : Math.max(minY, height - th - 6);
        int ty = Math.clamp(graphYPositions[idx] - th - 8, minY, maxY) + Math.round((1f - alpha) * 2);
        ctx.fill(graphXPositions[idx], gt, graphXPositions[idx] + 1, gbt, LoadingVisuals.fade(ACCENT_DIM, alpha));
        ctx.fill(tx - 1, ty - 1, tx + tw + 1, ty + th + 1, LoadingVisuals.fade(0xFF6B5520, alpha));
        ctx.fill(tx, ty, tx + tw, ty + th, LoadingVisuals.fade(0xFF15120D, alpha));
        ctx.fill(tx, ty, tx + tw, ty + 2, LoadingVisuals.fade(ACCENT_GOLD, alpha));
        ctx.text(font, "Match " + (match + 1), tx + 8, ty + 7, LoadingVisuals.fade(TEXT_TITLE, alpha), true);
        ctx.text(font, date, tx + 8, ty + 20, LoadingVisuals.fade(0xFFB9AA8B, alpha), true);
        ctx.fill(tx + 8, ty + 32, tx + tw - 8, ty + 33, LoadingVisuals.fade(BORDER, alpha));
        tooltipRow(ctx, tx, ty + 37, tw, "Rating", Integer.toString(point.elo()), ratingDelta, point.delta(), TEXT_WHITE, alpha);
        if (point.tier() != null) {
            tooltipRow(ctx, tx, ty + 50, tw, "Recorded tier", point.tier(), "", null, 0xFF000000 | point.color(), alpha);
            tooltipRow(ctx, tx, ty + 63, tw, "TR", point.progressText(), progressDelta, point.trDelta(), TEXT_WHITE, alpha);
        }
        ctx.fill(graphXPositions[idx] - 3, graphYPositions[idx] - 3,
                graphXPositions[idx] + 4, graphYPositions[idx] + 4, LoadingVisuals.fade(0xFFFFFFFF, alpha));
        ctx.fill(graphXPositions[idx] - 2, graphYPositions[idx] - 2,
                graphXPositions[idx] + 3, graphYPositions[idx] + 3, LoadingVisuals.fade(ACCENT_GOLD, alpha));
    }

    private void tooltipRow(GuiGraphicsExtractor ctx, int x, int y, int w, String label, String value, String delta, Integer change, int color, float alpha) {
        ctx.text(font, label, x + 8, y, LoadingVisuals.fade(0xFFB9AA8B, alpha), true);
        int right = x + w - 8;
        int deltaWidth = font.width(delta);
        int valueWidth = Math.max(1, right - deltaWidth - 8 - (x + 83));
        ctx.text(font, font.plainSubstrByWidth(value, valueWidth), x + 83, y, LoadingVisuals.fade(color, alpha), true);
        int deltaColor = change == null || change == 0 ? TEXT_WHITE : change > 0 ? 0xFF4ADE80 : 0xFFF87171;
        ctx.text(font, delta, right - deltaWidth, y, LoadingVisuals.fade(deltaColor, alpha), true);
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : Integer.toString(value);
    }

    private static void drawThickLine(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int color) {
        int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
        if (steps == 0) {
            ctx.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            int x = x1 + (x2 - x1) * i / steps;
            int y = y1 + (y2 - y1) * i / steps;
            ctx.fill(x - 1, y - 1, x + 2, y + 2, color);
        }
    }

    private static void fillTrapezoid(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int baseline, int color) {
        if (x2 <= x1) return;
        for (int x = x1; x < x2; x++) {
            int lineY = y1 + (y2 - y1) * (x - x1) / Math.max(1, x2 - x1);
            if (lineY < baseline)
                ctx.fill(x, lineY, x + 1, baseline, color);
        }
    }

    private static List<HqTiersStats.LadderStats> sortedLadders(HqTiersStats stats) {
        Map<String, HqTiersStats.LadderStats> ladders = new HashMap<>(stats.ladders());
        for (String known : HqTiersFormatter.KNOWN_LADDERS) {
            ladders.putIfAbsent(known, HqTiersStats.LadderStats.minimal(known, 0, 0, 0, 0, null, 0));
        }

        return ladders.values().stream()
                .filter(ladder -> HqTiersFormatter.isGamemode(ladder.ladder()))
                .sorted(HqTiersStats.LadderStats.STANDINGS_ORDER)
                .toList();
    }

    private static String winRate(HqTiersStats.LadderStats ladder) {
        long matches = (long) ladder.wins() + ladder.losses();
        return matches == 0 ? "—" : String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * ladder.wins() / matches);
    }

    private static int wlColor(int w, int l) {
        int t = w + l;
        if (t == 0) return TEXT_DIM;
        double r = (double) w / t;
        if (r >= 0.55) return 0xFF4ADE80;
        if (r >= 0.45) return 0xFFB0B8CC;
        return 0xFFF87171;
    }

    @Override
    public void onClose() {
        if (selectedLadder != null) {
            selectedLadder = null;
            historyRequest++;
            historyRequested = false;
            historyLoading = false;
            historyPoints = null;
            graphXPositions = null;
            graphYPositions = null;
            tableShownAt = LoadingVisuals.now();
            init();
        } else {
            minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}