package me.micahcode.hqtiers.client.leaderboard;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Comparator;
import java.util.List;
import java.util.ArrayList;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import net.minecraft.client.gui.components.Tooltip;
import java.util.Locale;
import java.util.UUID;

import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import me.micahcode.hqtiers.client.model.HqTiersLadder;
import me.micahcode.hqtiers.client.model.HqTiersStats;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import me.micahcode.hqtiers.client.fetching.MojangProfileResolver;
import me.micahcode.hqtiers.client.fetching.HqTiersCache;
import me.micahcode.soloconfiglib.api.gui.Rect;

public final class HqTiersLeaderboardScreen extends Screen {
    private static final List<HqTiersLadder> LADDERS = List.of(
            HqTiersLadder.GLOBAL, HqTiersLadder.SWORD, HqTiersLadder.AXE, HqTiersLadder.MACE, HqTiersLadder.SPEAR_MACE,
            HqTiersLadder.UHC, HqTiersLadder.VANILLA, HqTiersLadder.CART, HqTiersLadder.DIAMOND_POT,
            HqTiersLadder.NETHERITE_POT, HqTiersLadder.SMP, HqTiersLadder.DIAMOND_SMP,
            HqTiersLadder.LIMITED
    );

    private static final int TAB_HEIGHT = 15;
    private static final int TAB_GAP = 3;
    private static final int TAB_ROW_GAP = 3;
    private static final int MIN_TAB_WIDTH = 46;
    private static final int MIN_PANEL_WIDTH = 360;
    private static final int MAX_PANEL_WIDTH = 480;
    private final List<HqTiersLeaderboardClient.Entry> compareSelection = new ArrayList<>();
    private boolean selectingPlayers;
    private static final int CLOSE_WIDTH = 54;

    private static final int GOLD = 0xFFFFD700;
    private static final int SILVER = 0xFFE3E6EA;
    private static final int BRONZE = 0xFFCD7F32;

    private final HqTiersLeaderboardClient leaderboardClient;
    private String ladder = "GLOBAL";
    private int scrollOffset;
    private boolean draggingScroll;
    private EditBox searchField;
    private String searchQuery = "";
    private String searchStatus = "";
    private HqTiersLeaderboardClient.Entry resolvedSearchEntry;
    private String hoveredUuid = "";
    private long hoverSince;
    private long searchDue;
    private String pendingResolveName = "";
    private static final int CARD_WIDTH = 136;
    private static final long CARD_DELAY = 220;
    private static final long CARD_FADE = 160;
    private static final long CARD_FADE_OUT = 110;
    private static final long CARD_LINGER = 40;
    private HqTiersLeaderboardClient.Entry card;
    private long cardShownAt;
    private long cardLeftAt;
    private int cardX;
    private int cardY;
    private int cardRowY;
    private int revealedRows;
    private int revealFrom;
    private long revealAt;

    public HqTiersLeaderboardScreen(HqTiersLeaderboardClient leaderboardClient) {
        super(Component.literal("HQTiers Leaderboard"));
        this.leaderboardClient = leaderboardClient;
    }

    @Override
    protected void init() {
        clearWidgets();
        int panelLeft = panelLeft();
        int panelRight = panelRight();
        int columns = tabColumns();
        float tabStep = (panelWidth() + TAB_GAP) / (float) columns;

        for (int i = 0; i < LADDERS.size(); i++) {
            HqTiersLadder tabLadder = LADDERS.get(i);
            String tabLadderName = tabLadder.name();
            int inRow = Math.min(columns, LADDERS.size() - i / columns * columns);
            float column = i % columns + (columns - inRow) / 2f;
            int x = panelLeft + Math.round(column * tabStep);
            int tabWidth = panelLeft + Math.round((column + 1) * tabStep) - TAB_GAP - x;
            int y = tabsTop() + i / columns * (tabHeight() + tabRowGap());
            Runnable open = () -> {
                ladder = tabLadderName;
                scrollOffset = 0;
                revealedRows = 0;
                card = null;
                resolvedSearchEntry = null;
                pendingResolveName = "";
                init();
                resolveSearchIfNeeded(searchQuery);
            };
            boolean selected = tabLadderName.equals(ladder);
            addRenderableWidget(tabLadder == HqTiersLadder.LIMITED && HqTiersClientConfig.greenLimitedTab
                    ? LeaderboardButton.limitedMode(tabLabel(tabLadder), x, y, tabWidth, tabHeight(), selected, open)
                    : LeaderboardButton.create(tabLabel(tabLadder), x, y, tabWidth, tabHeight(), selected, open));
        }

        int searchY = searchRowY();
        int buttonWidth = 54;
        int gap = 8;
        int searchWidth = Math.max(90, panelWidth() - 2 * (buttonWidth + gap));

        searchField = new LeaderboardField(font, panelLeft, searchY, searchWidth, searchHeight(), "Search player");
        searchField.setMaxLength(36);
        searchField.setHint(Component.literal("Search player..."));
        searchField.setValue(searchQuery);
        searchField.setResponder(value -> {
            searchQuery = value.trim();
            searchStatus = "";
            resolvedSearchEntry = null;
            pendingResolveName = "";
            scrollOffset = 0;
            searchDue = System.nanoTime() + 250_000_000L;
        });
        addRenderableWidget(searchField);
        addRenderableWidget(LeaderboardButton.create("Search", panelLeft + searchWidth + gap, searchY, buttonWidth, searchHeight(), false, this::searchPlayer));
        addRenderableWidget(LeaderboardButton.create("Refresh", panelRight - buttonWidth, searchY, buttonWidth, searchHeight(), false, () -> {
            scrollOffset = 0;
            leaderboardClient.refresh(ladder);
        }));

        addRenderableWidget(LeaderboardButton.create(selectingPlayers ? "Compare " + compareSelection.size() + "/2" : "Compare",
                panelRight - CLOSE_WIDTH - 94, height - 23, 90, 18, false, () -> {
            if (selectingPlayers) openComparison();
            else {
                selectingPlayers = true;
                compareSelection.clear();
                init();
            }
        })).setTooltip(Tooltip.create(Component.literal("Select two rows to compare. Click again to enter names manually. Escape cancels selection.")));
        addRenderableWidget(LeaderboardButton.create(selectingPlayers ? "Cancel" : "Close", panelRight - CLOSE_WIDTH,
                height - 23, CLOSE_WIDTH, 18, false, this::onClose));

        leaderboardClient.load(ladder);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        if (scrollOffset == 0 && searchText().isBlank()) leaderboardClient.load(ladder);

        ScreenStyle.background(context, width, height);
        super.extractRenderState(context, mouseX, mouseY, delta);

        HqTiersLeaderboardClient.PageState state = leaderboardClient.state(ladder);
        List<HqTiersLeaderboardClient.Entry> entries = state.entries();
        List<HqTiersLeaderboardClient.Entry> visibleEntries = visibleEntries(entries);
        int panelLeft = panelLeft();
        int panelRight = panelRight();
        int top = tableTop();
        int bottom = height - 28;
        int rowHeight = rowHeight();
        int searchY = searchRowY();

        int tierColX = tierColX(panelLeft, panelRight);
        int eloColX = eloColX(panelRight);
        int nameColX = panelLeft + (HqTiersClientConfig.leaderboardHeads ? 60 : 46);
        boolean global = ladder.equals("GLOBAL");

        context.fillGradient(panelLeft - 2, top - 20, panelRight + 2, bottom + 2, 0x662A1E0C, 0x00000000);
        context.fill(panelLeft, top - 18, panelRight, bottom, 0xCC1A1408);
        context.fillGradient(panelLeft, top - 18, panelRight, top - 2, 0xEE33260F, 0xCC2A1E0C);
        context.fill(panelLeft, top - 3, panelRight, top - 2, 0xFFD4AF37);

        context.text(font, "#", panelLeft + 10, top - 14, 0xFFFFE7A3, true);
        context.text(font, "Player", nameColX, top - 14, 0xFFFFE7A3, true);
        context.text(font, global ? "Modes" : "Tier", tierColX, top - 14, 0xFFFFE7A3, true);
        context.text(font, global ? "Points" : "TR", eloColX, top - 14, 0xFFFFE7A3, true);

        boolean inlineStatus = !compactLayout();
        if (inlineStatus) context.text(font, "Click a player to view full stats", panelLeft, legendY() + 1, 0xFF6B5D3A, true);
        if (inlineStatus && resolvedSearchEntry != null) {
            context.text(font, "Found: " + resolvedSearchEntry.name(), panelLeft, searchY + 23, 0xFF55FF55, true);
        } else if (inlineStatus && searchStatus != null && !searchStatus.isBlank()) {
            context.text(font, searchStatus, panelLeft, searchY + 23, 0xFF7C8BA1, true);
        }

        if (visibleEntries.isEmpty()) {
            String message;
            int color;
            if (state.error() != null) {
                message = state.error();
                color = 0xFFAAAAAA;
            } else if (state.loading()) {
                message = "Loading...";
                color = 0xFFAAAAAA;
            } else {
                message = "No leaderboard data.";
                color = 0xFFAAAAAA;
            }

            if (!entries.isEmpty() && !searchText().isBlank()) {
                message = !searchStatus.isBlank() ? searchStatus
                        : searchText().length() < 3 ? "Type at least 3 letters to search all players." : "Looking for player...";
                color = 0xFFAAAAAA;
            }

            card = null;
            if (state.loading() && state.error() == null && entries.isEmpty()) {
                renderSkeleton(context, panelLeft, panelRight, top, bottom, nameColX, tierColX, eloColX);
                LoadingVisuals.panel(context, font, "Loading leaderboard", (panelLeft + panelRight) / 2, (top + bottom) / 2);
                return;
            }
            if (state.loading() || message.endsWith("...")) {
                LoadingVisuals.message(context, font, message.replace("...", ""), (panelLeft + panelRight) / 2, top + 28, color);
            } else {
                context.centeredText(font, message, (panelLeft + panelRight) / 2, top + 28, color);
            }
            return;
        }
        if (entries.size() < revealedRows) revealedRows = 0;
        if (entries.size() > revealedRows) {
            revealFrom = revealedRows;
            revealedRows = entries.size();
            revealAt = LoadingVisuals.now();
        }

        int maxScroll = Math.max(0, visibleEntries.size() * rowHeight - (bottom - top));
        // one page doesn't fill a big window, and then there's nothing to scroll
        if (maxScroll == 0 && visibleEntries == entries && state.error() == null) leaderboardClient.loadMore(ladder);
        scrollOffset = Math.min(scrollOffset, maxScroll);

        int nameMaxChars = Math.max(6, (tierColX - nameColX - 6) / 6);

        context.enableScissor(panelLeft, top, panelRight, bottom);
        int firstRow = scrollOffset / rowHeight;
        int endRow = Math.min(visibleEntries.size(), (scrollOffset + bottom - top) / rowHeight + 1);
        String hoveredPlayer = "";
        HqTiersLeaderboardClient.Entry hoveredEntry = null;
        int hoveredRowY = 0;
        long now = LoadingVisuals.now();
        for (int i = firstRow; i < endRow; i++) {
            HqTiersLeaderboardClient.Entry entry = visibleEntries.get(i);
            float reveal = visibleEntries == entries && i >= revealFrom
                    ? LoadingVisuals.ease(now - revealAt - Math.max(0, i - Math.max(revealFrom, firstRow)) * 22L, 200) : 1f;
            if (reveal <= 0f) continue;
            int y = top + i * rowHeight - scrollOffset + Math.round((1f - reveal) * 6);

            boolean hovered = mouseX >= panelLeft && mouseX <= panelRight && mouseY >= y && mouseY < y + rowHeight;
            hovered = hovered && mouseY >= top && mouseY < bottom;
            if (hovered) {
                hoveredPlayer = entry.uuid();
                hoveredEntry = entry;
                hoveredRowY = y;
            }
            int rank = entry.position();
            boolean isPodium = rank >= 1 && rank <= 3;

            if (isPodium) {
                int accent = podiumColor(rank);
                context.fillGradient(panelLeft + 2, y - 1, panelRight - 2, y + rowHeight - 1,
                        LoadingVisuals.fade(withAlpha(accent, hovered ? 0x50 : 0x30), reveal), 0x00000000);
                context.fill(panelLeft + 2, y - 1, panelLeft + 4, y + rowHeight - 1, LoadingVisuals.fade(withAlpha(accent, 0xFF), reveal));
                context.text(font, String.valueOf(rank), panelLeft + 10, y + 3, LoadingVisuals.fade(accent, reveal), true);
            } else {
                if (hovered) {
                    context.fill(panelLeft + 2, y - 1, panelRight - 2, y + rowHeight - 1, 0x55D4AF37);
                    context.fill(panelLeft + 2, y - 1, panelLeft + 3, y + rowHeight - 1, 0xFFD4AF37);
                } else if (i % 2 == 0) {
                    context.fill(panelLeft + 2, y - 1, panelRight - 2, y + rowHeight - 1, LoadingVisuals.fade(0x22000000, reveal));
                }
                context.text(font, rank > 0 ? Integer.toString(rank) : "-", panelLeft + 10, y + 3, LoadingVisuals.fade(rankColor(rank), reveal), true);
            }

            if (compareSelection.stream().anyMatch(selected -> selected.uuid().equals(entry.uuid()))) {
                context.fill(panelLeft + 4, y, panelRight - 8, y + rowHeight - 1, 0x334ADE80);
                context.fill(panelLeft + 2, y, panelLeft + 4, y + rowHeight - 1, 0xFF4ADE80);
            }
            if (HqTiersClientConfig.leaderboardHeads) {
                LeaderboardHeads.draw(context, entry.uuid(), nameColX - 14, y + (rowHeight - 10) / 2, 10,
                        LoadingVisuals.fade(0xFFFFFFFF, reveal));
            }
            int nameColor = isPodium ? podiumColor(rank) : 0xFFFFFFFF;
            context.text(font, trim(entry.name(), nameMaxChars), nameColX, y + 3, LoadingVisuals.fade(nameColor, reveal), true);

            String rawTierLabel = entry.tierLabel();
            boolean unranked = rawTierLabel.isEmpty();
            String tierText = global ? Integer.toString(entry.gamemodes()) : trim(unranked ? "Unranked" : rawTierLabel, 12);
            int tierColor = global ? 0xFFFFD86B : unranked ? 0xFF5C5138 : (0xFF000000 | entry.tierColorInt());
            context.text(font, tierText, tierColX, y + 3, LoadingVisuals.fade(tierColor, reveal), true);

            String score = global ? (entry.points() < 0 ? "—" : Integer.toString(entry.points())) : entry.progressText();
            context.text(font, score, eloColX, y + 3, LoadingVisuals.fade(tierColor, reveal), true);
        }
        context.disableScissor();
        var track = scrollTrack();
        ScreenStyle.draw(context).scrollbar(track, track.height(), visibleEntries.size() * rowHeight, scrollOffset,
                draggingScroll || track.contains(mouseX, mouseY) ? 1 : 0);
        warmHoveredPlayer(hoveredPlayer);

        String footer = entries.size() + " / " + state.total() + " players | page " + (state.page() + 1);
        int footerColor = 0xFF7C8BA1;
        if (state.error() != null) {
            footer = state.error();
            footerColor = 0xFFFF9999;
        } else if (state.loading()) {
            footer = "Loading more" + LoadingVisuals.dots();
            footerColor = 0xFFB99842;
        }
        if (compactLayout() && resolvedSearchEntry != null) {
            footer = "Found: " + resolvedSearchEntry.name();
            footerColor = 0xFF55FF55;
        } else if (compactLayout() && searchStatus != null && !searchStatus.isBlank()) {
            footer = searchStatus;
        }
        if (selectingPlayers) footer = "Select two players · " + compareSelection.size() + "/2";
        int footerX = panelLeft;
        if (state.loading() && state.error() == null && !selectingPlayers) {
            LoadingVisuals.spinner(context, panelLeft + 5, height - 14, footerColor);
            footerX += 14;
            LoadingVisuals.marquee(context, panelLeft, bottom + 1, panelRight, 0xFFFFD86B);
        }
        String status = font.plainSubstrByWidth(footer, panelRight - footerX - CLOSE_WIDTH - 102);
        context.text(font, status, footerX, height - 18, footerColor, true);
        renderCard(context, selectingPlayers ? null : hoveredEntry, hoveredRowY, mouseX, mouseY);
    }

    private Rect scrollTrack() {
        return new Rect(panelRight() - 7, tableTop(), 6, height - 28 - tableTop());
    }

    private void scrollTo(double mouseY) {
        var track = scrollTrack();
        int max = Math.max(0, visibleEntries(leaderboardClient.state(ladder).entries()).size() * rowHeight() - track.height());
        scrollOffset = (int) Math.round(Math.clamp((mouseY - track.y() - 8) / Math.max(1, track.height() - 16), 0, 1) * max);
        if (scrollOffset == max && searchText().isBlank()) leaderboardClient.loadMore(ladder);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dragX, double dragY) {
        if (!draggingScroll) return super.mouseDragged(click, dragX, dragY);
        scrollTo(click.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        draggingScroll = false;
        return super.mouseReleased(click);
    }

    private void renderSkeleton(GuiGraphicsExtractor ctx, int left, int right, int top, int bottom, int nameX, int tierX, int eloX) {
        int rows = Math.max(1, (bottom - top) / rowHeight());
        for (int i = 0; i < rows; i++) {
            int y = top + i * rowHeight();
            if (i % 2 == 0) ctx.fill(left + 2, y - 1, right - 2, y + rowHeight() - 1, 0x22000000);
            long offset = i * 90L;
            LoadingVisuals.shimmer(ctx, left + 9, y + 3, left + 9 + 10, y + 11, 0x22FFE7A3, offset);
            if (HqTiersClientConfig.leaderboardHeads) LoadingVisuals.shimmer(ctx, nameX - 14, y + 3, nameX - 4, y + 13, 0x22FFE7A3, offset);
            LoadingVisuals.shimmer(ctx, nameX, y + 3, nameX + 50 + (i * 37 % 40), y + 11, 0x22FFE7A3, offset);
            LoadingVisuals.shimmer(ctx, tierX, y + 3, tierX + 26, y + 11, 0x22FFE7A3, offset);
            LoadingVisuals.shimmer(ctx, eloX, y + 3, eloX + 30, y + 11, 0x22FFE7A3, offset);
        }
    }

    private void renderCard(GuiGraphicsExtractor ctx, HqTiersLeaderboardClient.Entry hovered, int hoveredRowY, int mouseX, int mouseY) {
        long now = LoadingVisuals.now();
        if (hovered != null) {
            if (card == null || !card.uuid().equals(hovered.uuid())) {
                boolean visible = card != null && cardAlpha(now) > 0.5f;
                cardShownAt = visible ? now - CARD_FADE : now + CARD_DELAY;
                card = hovered;
            }
            cardLeftAt = 0;
            cardX = mouseX;
            cardY = mouseY;
            cardRowY = hoveredRowY;
        } else if (card != null && cardLeftAt == 0) {
            if (now < cardShownAt) {
                card = null;
                return;
            }
            cardLeftAt = now;
        }
        if (card == null) return;
        float alpha = cardAlpha(now);
        if (cardLeftAt != 0 && alpha <= 0f && now - cardLeftAt > CARD_DELAY) {
            card = null;
            return;
        }
        if (alpha <= 0.02f) return;
        drawCard(ctx, card, alpha);
    }

    private float cardAlpha(long now) {
        float appear = LoadingVisuals.ease(now - cardShownAt, CARD_FADE);
        if (cardLeftAt == 0) return appear;
        return appear * (1f - LoadingVisuals.ease(now - cardLeftAt - CARD_LINGER, CARD_FADE_OUT));
    }

    private static UUID uuidOf(HqTiersLeaderboardClient.Entry entry) {
        try {
            return UUID.fromString(entry.uuid());
        } catch (IllegalArgumentException error) {
            return null;
        }
    }

    private List<HqTiersLeaderboardClient.Tier> cardTiers(HqTiersLeaderboardClient.Entry entry, HqTiersStats stats) {
        if (stats == null) {
            return entry.tiers().stream()
                    .filter(tier -> tier.rank() != null)
                    .sorted(Comparator.comparing(HqTiersLeaderboardClient.Tier::rank).reversed())
                    .toList();
        }
        return stats.ladders().values().stream()
                .filter(ladder -> HqTiersFormatter.isGamemode(ladder.ladder()))
                .filter(ladder -> ladder.tier() != null && ladder.placementGames() >= ladder.placementTarget())
                .sorted(HqTiersStats.LadderStats.STANDINGS_ORDER)
                .map(ladder -> new HqTiersLeaderboardClient.Tier(ladder.ladder(), ladder.tierName(), ladder.tierColorHex()))
                .toList();
    }

    private void drawCard(GuiGraphicsExtractor ctx, HqTiersLeaderboardClient.Entry entry, float alpha) {
        UUID uuid = uuidOf(entry);
        if (uuid == null) return;
        var cache = HqTiersClientState.cache();
        HqTiersStats stats = cache.get(uuid).orElse(null);
        HqTiersCache.Status status = cache.status(uuid);
        boolean loading = stats == null && status == HqTiersCache.Status.LOADING;
        List<HqTiersLeaderboardClient.Tier> tiers = cardTiers(entry, stats);
        boolean skeleton = tiers.isEmpty() && loading;
        int cells = skeleton ? 6 : tiers.size();
        int gridRows = Math.max(1, (cells + 2) / 3);

        var global = stats == null ? null : stats.ladder("GLOBAL").orElse(null);
        int wins = global == null ? 0 : global.wins();
        int losses = global == null ? 0 : global.losses();
        String rate = wins + losses == 0 ? "" : String.format(Locale.ROOT, "  %.0f%%", 100.0 * wins / (wins + losses));
        Component record = Component.literal(wins + "W ").withColor(0x4ADE80)
                .append(Component.literal(losses + "L").withColor(0xF87171))
                .append(Component.literal(rate).withColor(0xFFF8E8));
        Component rank = global == null || !global.hasPosition() ? Component.empty()
                : Component.empty().append(HqTiersFormatter.icon("GLOBAL")).append(" #" + global.position());

        int w = Math.max(CARD_WIDTH, font.width(record) + font.width(rank) + 20);
        int h = 6 + 16 + 12 + 5 + gridRows * 11 + 1 + 6 + 9 + 6;
        int x;
        int y;
        if (width - panelRight() - 8 >= w + 4) {
            x = panelRight() + 8;
            y = cardRowY - 6;
        } else if (panelLeft() - 8 >= w + 4) {
            x = panelLeft() - 8 - w;
            y = cardRowY - 6;
        } else {
            x = cardX + 14;
            if (x + w > width - 4) x = cardX - w - 14;
            y = cardY - 12;
        }
        x = Math.clamp(x, 4, Math.max(4, width - w - 4));
        y = Math.clamp(y, 4, Math.max(4, height - h - 4));
        y += Math.round((1f - alpha) * 4);

        ctx.nextStratum();
        ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, LoadingVisuals.fade(0xFF6B5520, alpha));
        ctx.fill(x, y, x + w, y + h, LoadingVisuals.fade(0xF215120D, alpha));
        ctx.fillGradient(x, y, x + w, y + 22, LoadingVisuals.fade(0x5533260F, alpha), 0x00000000);
        ctx.fill(x, y, x + w, y + 2, LoadingVisuals.fade(0xFFD4AF37, alpha));

        int cy = y + 6;
        LeaderboardHeads.draw(ctx, entry.uuid(), x + 6, cy, 12, LoadingVisuals.fade(0xFFFFFFFF, alpha));
        String position = entry.position() > 0 ? "#" + entry.position() : "";
        int positionWidth = font.width(position);
        ctx.text(font, font.plainSubstrByWidth(entry.name(), w - 30 - positionWidth), x + 22, cy + 2,
                LoadingVisuals.fade(0xFFFFF8E8, alpha), true);
        ctx.text(font, position, x + w - 6 - positionWidth, cy + 2, LoadingVisuals.fade(0xFFFFD700, alpha), true);
        cy += 16;

        String headline;
        int headlineColor;
        if (ladder.equals("GLOBAL")) {
            var best = stats == null ? null : stats.bestLadder().orElse(null);
            headline = best != null ? "Best: " + shortLadder(best.ladder()) + " " + best.tierLabel()
                    : entry.points() >= 0 ? entry.points() + " points" : "";
            headlineColor = best != null ? 0xFF000000 | best.tierColorInt() : 0xFFFFD86B;
        } else {
            String tier = entry.tierLabel().isEmpty() ? "Unranked" : entry.tierLabel();
            headline = shortLadder(ladder) + ": " + tier + "  " + entry.progressText();
            headlineColor = entry.tierLabel().isEmpty() ? 0xFF8F7A42 : 0xFF000000 | entry.tierColorInt();
        }
        ctx.text(font, font.plainSubstrByWidth(headline, w - 12), x + 6, cy, LoadingVisuals.fade(headlineColor, alpha), true);
        cy += 12;
        ctx.fill(x + 6, cy, x + w - 6, cy + 1, LoadingVisuals.fade(0x446B5520, alpha));
        cy += 5;

        int colWidth = (w - 12) / 3;
        for (int i = 0; i < cells; i++) {
            int cx = x + 6 + (i % 3) * colWidth;
            int rowY = cy + (i / 3) * 11;
            if (skeleton) {
                LoadingVisuals.shimmer(ctx, cx, rowY + 1, cx + colWidth - 10, rowY + 8,
                        LoadingVisuals.fade(0x26FFE7A3, alpha), i * 120L);
                continue;
            }
            var tier = tiers.get(i);
            ctx.text(font, HqTiersFormatter.icon(tier.ladder()), cx, rowY, LoadingVisuals.fade(0xFFFFFFFF, alpha), true);
            String label = tier.tierName() == null ? "—" : tier.tierName();
            ctx.text(font, label, cx + 13, rowY, LoadingVisuals.fade(0xFF000000 | tier.colorInt(), alpha), true);
        }
        if (cells == 0) {
            ctx.text(font, "No ranked tiers yet", x + 6, cy, LoadingVisuals.fade(0xFF8F7A42, alpha), true);
        }
        cy += gridRows * 11 + 1;
        ctx.fill(x + 6, cy, x + w - 6, cy + 1, LoadingVisuals.fade(0x446B5520, alpha));
        cy += 6;

        if (stats != null) {
            ctx.text(font, record, x + 6, cy, LoadingVisuals.fade(0xFFFFFFFF, alpha), true);
            ctx.text(font, rank, x + w - 6 - font.width(rank), cy, LoadingVisuals.fade(0xFFFFD86B, alpha), true);
        } else if (loading) {
            LoadingVisuals.spinner(ctx, x + 10, cy + 4, LoadingVisuals.fade(0xFFFFD86B, alpha));
            ctx.text(font, "Loading stats" + LoadingVisuals.dots(), x + 20, cy, LoadingVisuals.fade(0xFFB99842, alpha), true);
        } else {
            String text = status == HqTiersCache.Status.MISSING ? "No ranked stats" : "Couldn't load stats";
            ctx.text(font, text, x + 6, cy, LoadingVisuals.fade(0xFFFFD166, alpha), true);
        }
    }

    private static String shortLadder(String ladder) {
        return switch (HqTiersClientConfig.normalizeLadder(ladder)) {
            case "SPEAR_MACE" -> "S.Mace";
            case "DIAMOND_SMP" -> "D.SMP";
            case "NETHERITE_POT" -> "NethPot";
            default -> HqTiersFormatter.displayName(ladder);
        };
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation() && searchField.isFocused()) {
            searchPlayer();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollOffset -= (int) (verticalAmount * 18);
        scrollOffset = Math.max(0, scrollOffset);
        HqTiersLeaderboardClient.PageState state = leaderboardClient.state(ladder);
        int visibleRows = Math.max(1, (height - tableTop() - 40) / rowHeight());
        if (searchText().isBlank() && scrollOffset > Math.max(0, state.entries().size() - visibleRows - 4) * rowHeight()) {
            leaderboardClient.loadMore(ladder);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean focused) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && scrollTrack().contains(click.x(), click.y())) {
            draggingScroll = true;
            scrollTo(click.y());
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            HqTiersLeaderboardClient.Entry entry = rowAt(click.x(), click.y());
            if (entry != null && minecraft != null) {
                if (selectingPlayers) {
                    if (!compareSelection.removeIf(selected -> selected.uuid().equals(entry.uuid()))) compareSelection.add(entry);
                    if (compareSelection.size() == 2) openComparison();
                    else init();
                    return true;
                }
                minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, entry.uuid(), entry.name(), ladder));
                return true;
            }
        }
        return super.mouseClicked(click, focused);
    }

    private void openComparison() {
        String first = compareSelection.isEmpty() ? searchText() : compareSelection.getFirst().name();
        String second = compareSelection.size() < 2 ? "" : compareSelection.get(1).name();
        selectingPlayers = false;
        compareSelection.clear();
        minecraft.gui.setScreen(new PlayerComparisonScreen(this, first, second));
    }

    @Override
    public void onClose() {
        if (selectingPlayers) {
            selectingPlayers = false;
            compareSelection.clear();
            init();
        } else super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private HqTiersLeaderboardClient.Entry rowAt(double mouseX, double mouseY) {
        int panelLeft = panelLeft();
        int panelRight = panelRight();
        int top = tableTop();
        int bottom = height - 28;
        int rowHeight = rowHeight();
        if (mouseX < panelLeft || mouseX > panelRight || mouseY < top || mouseY >= bottom) {
            return null;
        }

        int index = ((int) mouseY - top + scrollOffset) / rowHeight;
        List<HqTiersLeaderboardClient.Entry> entries = visibleEntries(leaderboardClient.state(ladder).entries());
        return index >= 0 && index < entries.size() ? entries.get(index) : null;
    }

    private int panelLeft() {
        return width / 2 - panelWidth() / 2;
    }

    private int panelRight() {
        return width / 2 + panelWidth() / 2;
    }

    private int panelWidth() {
        int target = Math.min(MAX_PANEL_WIDTH, Math.max(MIN_PANEL_WIDTH, (int) (width * 0.6)));
        return Math.min(target, width - 16);
    }

    private int tabColumns() {
        return Math.min((LADDERS.size() + 1) / 2, (panelWidth() + TAB_GAP) / (MIN_TAB_WIDTH + TAB_GAP));
    }

    private int tierColX(int panelLeft, int panelRight) {
        int panelWidth = panelRight - panelLeft;
        int fromRight = Math.max(110, Math.min(150, panelWidth / 3));
        return panelRight - fromRight;
    }

    private int eloColX(int panelRight) {
        return panelRight - 54;
    }

    private boolean compactLayout() {
        return height < 360;
    }

    private int rowHeight() {
        return compactLayout() ? 14 : 16;
    }

    private int tabsTop() {
        return compactLayout() ? 6 : 20;
    }

    private int tabHeight() {
        return compactLayout() ? 13 : TAB_HEIGHT;
    }

    private int tabRowGap() {
        return compactLayout() ? 2 : TAB_ROW_GAP;
    }

    private int searchHeight() {
        return compactLayout() ? 16 : 18;
    }

    private int legendY() {
        int columns = tabColumns();
        return tabsTop() + (LADDERS.size() + columns - 1) / columns * (tabHeight() + tabRowGap());
    }

    private int searchRowY() {
        return legendY() + (compactLayout() ? 2 : 12);
    }

    private int tableTop() {
        return compactLayout() ? searchRowY() + searchHeight() + 22 : searchRowY() + TAB_HEIGHT + 34;
    }

    private static int podiumColor(int rank) {
        return switch (rank) {
            case 1 -> GOLD;
            case 2 -> SILVER;
            case 3 -> BRONZE;
            default -> 0xFFFFFFFF;
        };
    }

    private static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    private List<HqTiersLeaderboardClient.Entry> visibleEntries(List<HqTiersLeaderboardClient.Entry> entries) {
        String query = searchText();
        if (query.isBlank()) {
            return entries;
        }

        String lowerQuery = query.toLowerCase(Locale.ROOT);
        List<HqTiersLeaderboardClient.Entry> filtered = entries.stream()
                .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(lowerQuery))
                .toList();
        if (!filtered.isEmpty() || resolvedSearchEntry == null) {
            return filtered;
        }

        return List.of(resolvedSearchEntry);
    }

    private String searchText() {
        return searchField == null ? searchQuery : searchField.getValue().trim();
    }

    private void searchPlayer() {
        String query = searchText();
        if (query.isBlank() || minecraft == null) return;

        if (resolvedSearchEntry != null && resolvedSearchEntry.name().equalsIgnoreCase(query)) {
            minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, resolvedSearchEntry.uuid(), resolvedSearchEntry.name(), ladder));
            return;
        }

        for (HqTiersLeaderboardClient.Entry entry : leaderboardClient.state(ladder).entries()) {
            if (entry.name().equalsIgnoreCase(query)) {
                minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, entry.uuid(), entry.name(), ladder));
                return;
            }
        }

        try {
            UUID uuid = parseUuid(query);
            minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, uuid.toString(), query, ladder));
            return;
        } catch (IllegalArgumentException ignored) {
        }

        searchStatus = "Searching...";
        HqTiersClientState.profileResolver().resolve(query).thenAccept(result -> {
            if (minecraft == null) return;
            minecraft.execute(() -> {
                if (minecraft.gui.screen() != this || !query.equals(searchText())) return;
                if (result.status() == MojangProfileResolver.Status.FOUND) {
                    searchStatus = "";
                    minecraft.gui.setScreen(new HqTiersPlayerStatsScreen(this, result.profile().uuid().toString(), result.profile().name(), ladder));
                } else if (result.status() == MojangProfileResolver.Status.NOT_FOUND) {
                    searchStatus = "Player not found.";
                } else {
                    searchStatus = "Search failed.";
                }
            });
        });
    }

    @Override
    public void tick() {
        super.tick();
        if (searchDue != 0 && System.nanoTime() >= searchDue) {
            searchDue = 0;
            resolveSearchIfNeeded(searchQuery);
        }
    }

    private void warmHoveredPlayer(String uuid) {
        long now = System.nanoTime();
        if (!hoveredUuid.equals(uuid)) {
            hoveredUuid = uuid;
            hoverSince = now;
        } else if (!uuid.isEmpty() && hoverSince != 0 && now - hoverSince >= 90_000_000L) {
            HqTiersClientState.cache().get(UUID.fromString(uuid));
            hoverSince = 0;
        }
    }

    private void resolveSearchIfNeeded(String query) {
        if (query.length() < 3 || query.equalsIgnoreCase(pendingResolveName)) return;

        for (HqTiersLeaderboardClient.Entry entry : leaderboardClient.state(ladder).entries()) {
            if (entry.name().equalsIgnoreCase(query)) {
                resolvedSearchEntry = entry;
                searchStatus = "";
                return;
            }
        }

        pendingResolveName = query;
        String requestedLadder = ladder;
        searchStatus = "Resolving...";
        HqTiersClientState.profileResolver().resolve(query).thenAccept(result -> {
            if (minecraft == null) return;
            minecraft.execute(() -> {
                if (!query.equals(searchText()) || !requestedLadder.equals(ladder)) return;
                if (result.status() == MojangProfileResolver.Status.FOUND) {
                    searchStatus = "Fetching stats...";
                    HqTiersClientState.cache().fetchNow(result.profile().uuid()).thenAccept(stats -> {
                        if (minecraft == null) return;
                        minecraft.execute(() -> {
                            if (!query.equals(searchText()) || !requestedLadder.equals(ladder)) return;
                            String progress = "—";
                            int position = 0;
                            String tierName = null;
                            String tierColorHex = null;
                            if (stats != null) {
                                HqTiersStats.LadderStats ladderStats = stats.ladder(requestedLadder)
                                        .orElse(null);
                                if (ladderStats != null) {
                                    progress = ladderStats.progressText(false);
                                    position = ladderStats.position();
                                    tierName = ladderStats.tierName();
                                    tierColorHex = ladderStats.tierColorHex();
                                }
                            }
                            if (stats == null || !stats.hasPlayedRanked()) {
                                resolvedSearchEntry = null;
                                searchStatus = stats != null || HqTiersClientState.cache().status(result.profile().uuid()) == HqTiersCache.Status.MISSING
                                        ? "Player has not played PvPHQ ranked." : "Could not load stats. Please try again.";
                                return;
                            }
                            resolvedSearchEntry = new HqTiersLeaderboardClient.Entry(
                                    position, result.profile().uuid().toString(), result.profile().name(), progress, tierName, tierColorHex,
                                    -1, (int) stats.ladders().values().stream()
                                            .filter(value -> HqTiersFormatter.isGamemode(value.ladder()) && value.hasPlayedRanked()).count(),
                                    List.of());
                            searchStatus = "";
                        });
                    });
                } else if (result.status() == MojangProfileResolver.Status.NOT_FOUND) {
                    searchStatus = "Player not found.";
                } else {
                    searchStatus = "Search failed.";
                }
            });
        });
    }

    private static UUID parseUuid(String value) {
        if (value.length() != 32) {
            return UUID.fromString(value);
        }

        return UUID.fromString(value.replaceFirst(
                "([0-9a-fA-F]{8})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{4})([0-9a-fA-F]{12})",
                "$1-$2-$3-$4-$5"
        ));
    }

    private static String tabLabel(HqTiersLadder ladder) {
        return switch (ladder) {
            case SPEAR_MACE -> "S.Mace";
            case DIAMOND_SMP -> "D.SMP";
            default -> ladder.displayName();
        };
    }

    private static String trim(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "...";
    }

    private static int rankColor(int rank) {
        if (rank <= 10 && rank > 0) return 0xFFFFFF88;
        return 0xFF9CA3AF;
    }
}