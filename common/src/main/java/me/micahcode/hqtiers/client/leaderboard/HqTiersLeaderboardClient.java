package me.micahcode.hqtiers.client.leaderboard;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import me.micahcode.hqtiers.Hqtiers;
import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import me.micahcode.hqtiers.client.model.HqTiersRankSystem;
import me.micahcode.hqtiers.client.model.HqTiersRanks;
import me.micahcode.hqtiers.client.nametag.HqTiersFormatter;
import net.minecraft.client.Minecraft;

public final class HqTiersLeaderboardClient {
    private static final URI BASE_URI = URI.create("https://pvphq.com/api/");
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final Gson GSON = new Gson();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final Map<String, PageState> states = new ConcurrentHashMap<>();

    public PageState state(String ladder) {
        return states.computeIfAbsent(ladder, ignored -> new PageState());
    }

    UUID knownUuid(String name) {
        for (PageState state : states.values()) {
            for (Entry entry : state.entries()) {
                if (entry.name().equalsIgnoreCase(name)) return UUID.fromString(entry.uuid());
            }
        }
        return null;
    }

    public void load(String ladder) {
        PageState state = state(ladder);
        if (System.currentTimeMillis() < state.nextRefresh || state.loading()) {
            return;
        }

        loadInitial(ladder);
    }

    public void refresh(String ladder) {
        loadInitial(ladder);
    }

    public void loadMore(String ladder) {
        PageState state = state(ladder);
        if (state.loading() || state.entries().isEmpty() || !state.hasMore()) {
            return;
        }

        loadPage(ladder, state.page() + 1, false);
    }

    private void loadInitial(String ladder) {
        if (!state(ladder).loading()) loadPage(ladder, 0, true);
    }

    private void loadPage(String ladder, int page, boolean replace) {
        PageState state = state(ladder);
        state.loading = true;
        if (replace) state.nextRefresh = System.currentTimeMillis() + 60_000;
        state.error = null;
        CompletableFuture.supplyAsync(() -> fetchPage(ladder, page)).whenComplete((result, throwable) -> Minecraft.getInstance().execute(() -> {
            state.loading = false;
            if (throwable != null) {
                state.error = "Could not load leaderboard. Retry with Refresh.";
                if (replace) state.nextRefresh = System.currentTimeMillis() + 5_000;
                Hqtiers.logger.warn("Failed to load HQTiers leaderboard for {} page {}", ladder, page, throwable);
                return;
            }
            if (replace) state.entries.clear();
            java.util.Set<String> seen = new java.util.HashSet<>();
            state.entries.forEach(entry -> seen.add(entry.uuid()));
            for (Entry entry : result.entries()) {
                if (seen.add(entry.uuid())) state.entries.add(entry);
            }
            state.page = page;
            state.hasMore = result.hasMore();
            state.total = result.total();
        }));
    }

    private LeaderboardPage fetchPage(String ladder, int page) {
        String gametype = switch (HqTiersClientConfig.normalizeLadder(ladder)) {
            case "GLOBAL" -> "overall";
            case "DIAMOND_POT" -> "pot";
            case "CART" -> "cart";
            case "LIMITED" -> HqTiersClientConfig.limitedMode().toLowerCase(Locale.ROOT);
            default -> ladder.toLowerCase(Locale.ROOT);
        };
        try {
            URI uri = BASE_URI.resolve("v1/leaderboard/ranked/" + gametype + "?page=" + page + "&size=25");
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(TIMEOUT)
                    .header("Accept", "application/json").header("User-Agent", Hqtiers.USER_AGENT).GET().build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("PvPHQ API returned HTTP " + response.statusCode());
            }
            return parsePage(response.body());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(exception);
        } catch (IOException exception) {
            throw new RuntimeException(exception);
        }
    }

    static LeaderboardPage parsePage(String json) {
        JsonElement parsed = GSON.fromJson(json, JsonElement.class);
        if (parsed == null || !parsed.isJsonObject()) throw new IllegalArgumentException("Missing leaderboard object");
        JsonObject root = parsed.getAsJsonObject();
        if (!root.has("entries") || !root.get("entries").isJsonArray()) {
            throw new IllegalArgumentException("Missing leaderboard entries");
        }
        List<Entry> entries = new ArrayList<>();
        for (JsonElement element : root.getAsJsonArray("entries")) {
            if (!element.isJsonObject()) continue;
            JsonObject object = element.getAsJsonObject();
            JsonArray tiers = object.has("tiers") && object.get("tiers").isJsonArray()
                    ? object.getAsJsonArray("tiers") : new JsonArray();
            String uuid = string(object, "uuid", "");
            if (!isUuid(uuid)) continue;
            List<Tier> tags = new ArrayList<>();
            for (JsonElement tier : tiers) {
                if (!tier.isJsonObject()) continue;
                JsonObject tierObject = tier.getAsJsonObject();
                String gametype = string(tierObject, "gametype", null);
                if (gametype == null) continue;
                String ladder = HqTiersClientConfig.fromApiLadder(gametype.toUpperCase(Locale.ROOT));
                if (!HqTiersFormatter.isGamemode(ladder)) continue;
                tags.add(new Tier(ladder, string(tierObject, "tier", null), string(tierObject, "tierColor", null)));
            }
            entries.add(new Entry(intValue(object, "rank", 0), uuid, string(object, "name", "Unknown"),
                    HqTiersRankSystem.progressText(intValue(object, "tr", 0), false), string(object, "tier", null), string(object, "tierColor", null),
                    intValue(object, "points", 0), tiers.size(), List.copyOf(tags)));
        }
        JsonObject page = root.get("page") instanceof JsonObject object ? object : null;
        boolean hasMore = page != null && page.get("hasNext") instanceof JsonPrimitive next && next.getAsBoolean();
        return new LeaderboardPage(List.copyOf(entries), hasMore && !entries.isEmpty(),
                page == null ? entries.size() : intValue(page, "total", entries.size()));
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    record LeaderboardPage(List<Entry> entries, boolean hasMore, int total) {}

    private static String string(JsonObject object, String key, String fallback) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? fallback : value.getAsString();
    }

    private static int intValue(JsonObject object, String key, int fallback) {
        JsonElement value = object.get(key);
        return value == null || value.isJsonNull() ? fallback : value.getAsInt();
    }

    public record Tier(String ladder, String tierName, String tierColorHex) {
        public HqTiersRanks rank() {
            return HqTiersRankSystem.normalizeRank(tierName);
        }

        public int colorInt() {
            return HqTiersRankSystem.displayColor(rank(), tierColorHex);
        }
    }

    public record Entry(int position, String uuid, String name, String progressText, String tierName, String tierColorHex, int points, int gamemodes,
                        List<Tier> tiers) {
        public String tierLabel() {
            if (tierName != null && !tierName.isBlank() && !tierName.equalsIgnoreCase("Unranked")) {
                return tierName;
            }
            return "";
        }

        public int tierColorInt() {
            return HqTiersRankSystem.displayColor(HqTiersRankSystem.normalizeRank(tierName), tierColorHex);
        }
    }

    public static final class PageState {
        private final List<Entry> entries = new ArrayList<>();
        private long nextRefresh;
        private int page;
        private boolean loading;
        private boolean hasMore = true;
        private String error;
        private int total;

        public List<Entry> entries() {
            return entries;
        }

        public int page() {
            return page;
        }

        public boolean loading() {
            return loading;
        }

        public boolean hasMore() {
            return hasMore;
        }

        public String error() {
            return error;
        }

        public int total() {
            return total;
        }
    }

    private final RatingHistoryClient history = new RatingHistoryClient(httpClient, BASE_URI);

    RatingHistoryClient history() {
        return history;
    }
}
