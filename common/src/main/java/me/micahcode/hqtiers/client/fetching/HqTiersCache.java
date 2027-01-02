package me.micahcode.hqtiers.client.fetching;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongSupplier;

import me.micahcode.hqtiers.Hqtiers;
import me.micahcode.hqtiers.client.model.HqTiersStats;

public class HqTiersCache {
    private static final long CACHE_TTL = 300_000;
    private static final long EMPTY_TTL = 30_000;
    private static final long LOG_INTERVAL = 60_000;
    private static final long[] RETRY_DELAYS = {500, 1_500, 15_000, 30_000, 60_000};
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_ENTRIES = 1500;
    private final HqTiersApiClient apiClient;
    private final HqTiersRequestQueue requests;
    private final LongSupplier clock;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>(256, 0.75f, true);
    private long revision;
    private long nextManualRefresh;
    private long nextFailureLog;

    public HqTiersCache() {
        this(new HqTiersApiClient(), new HqTiersRequestQueue(), System::currentTimeMillis);
    }

    HqTiersCache(HqTiersApiClient apiClient, HqTiersRequestQueue requests, LongSupplier clock) {
        this.apiClient = apiClient;
        this.requests = requests;
        this.clock = clock;
    }

    /** NPCs and players on offline servers have made up UUIDs PvPHQ can't know. */
    public static boolean isRealPlayer(UUID uuid) {
        return uuid.version() == 4;
    }

    public synchronized Optional<HqTiersStats> get(UUID uuid) {
        if (!isRealPlayer(uuid)) return Optional.empty();
        Entry entry = entries.get(uuid);
        if (entry == null || entry.inFlight == null && clock.getAsLong() >= entry.refreshAt) fetch(uuid);
        return Optional.ofNullable(entries.get(uuid).stats);
    }

    public synchronized CompletableFuture<HqTiersStats> fetch(UUID uuid) {
        if (!isRealPlayer(uuid)) return CompletableFuture.completedFuture(null);
        Entry entry = entries.get(uuid);
        if (entry == null) {
            entry = new Entry();
            entries.put(uuid, entry);
            trim();
        }
        if (entry.inFlight != null) return entry.inFlight;
        if (clock.getAsLong() < entry.refreshAt) return CompletableFuture.completedFuture(entry.stats);
        CompletableFuture<HqTiersStats> result = new CompletableFuture<>();
        entry.inFlight = result;
        request(uuid, entry, result, 1, 0);
        return result;
    }

    public synchronized CompletableFuture<HqTiersStats> fetchVisible(UUID uuid) {
        var result = fetch(uuid);
        Entry entry = entries.get(uuid);
        if (entry != null) requests.prioritize(entry.queued);
        return result;
    }

    /** For a player somebody asked for, a failed lookup runs again right away. */
    public synchronized CompletableFuture<HqTiersStats> fetchNow(UUID uuid) {
        if (status(uuid) == Status.FAILED) invalidate(uuid);
        return fetchVisible(uuid);
    }

    public synchronized Status status(UUID uuid) {
        Entry entry = entries.get(uuid);
        if (!isRealPlayer(uuid)) return Status.MISSING;
        if (entry == null) return Status.LOADING;
        if (entry.stats != null) return Status.READY;
        if (entry.inFlight != null) return Status.LOADING;
        return entry.failures > 0 ? Status.FAILED : Status.MISSING;
    }

    private void request(UUID uuid, Entry entry, CompletableFuture<HqTiersStats> result, int attempt, long delay) {
        var queued = requests.submit(() -> attempt == 1 ? apiClient.fetchRanked(uuid)
                        : apiClient.fetchRanked(uuid, Duration.ofSeconds(8)), delay);
        entry.queued = queued;
        queued.whenComplete((stats, failure) -> complete(uuid, entry, result, attempt, stats, failure));
    }

    private void complete(UUID uuid, Entry entry, CompletableFuture<HqTiersStats> result,
                          int attempt, HqTiersStats stats, Throwable failure) {
        HqTiersStats available;
        synchronized (this) {
            if (failure == null) {
                var before = entry.stats;
                boolean ranked = hasTier(stats);
                entry.emptyResults = ranked ? 0 : entry.emptyResults + 1;
                if (ranked || !hasTier(entry.stats) || entry.emptyResults >= 2) entry.stats = stats;
                entry.failures = 0;
                entry.refreshAt = clock.getAsLong() + (ranked ? CACHE_TTL : emptyTtl(entry.emptyResults));
                if (before == null ? entry.stats != null
                        : entry.stats == null || !before.ladders().equals(entry.stats.ladders())) revision++;
            } else {
                entry.failures++;
                boolean retryable = failure instanceof java.io.IOException
                        && (!(failure instanceof HqTiersHttpException http) || http.isRetryable());
                int step = retryable && attempt < MAX_ATTEMPTS ? attempt - 1 : MAX_ATTEMPTS - 2 + entry.failures / MAX_ATTEMPTS;
                long delay = RETRY_DELAYS[Math.min(step, RETRY_DELAYS.length - 1)];
                delay += ThreadLocalRandom.current().nextLong(delay / 4 + 1);
                if (failure instanceof HqTiersHttpException http) delay = Math.max(delay, http.retryAfterMillis());
                if (retryable && attempt < MAX_ATTEMPTS) {
                    request(uuid, entry, result, attempt + 1, delay);
                    return;
                }
                boolean queueFull = failure instanceof RejectedExecutionException;
                entry.refreshAt = clock.getAsLong() + (queueFull ? 5_000 : retryable ? delay : 60_000);
                if (!queueFull) logFailure(uuid, failure);
            }
            available = entry.stats;
            entry.inFlight = null;
            entry.queued = null;
        }
        result.complete(available);
    }

    // most players never played ranked, no need to ask for them every 30 seconds
    private static long emptyTtl(int emptyResults) {
        return Math.min(CACHE_TTL, EMPTY_TTL << Math.min(emptyResults - 1, 4));
    }

    // a full server would otherwise fill the log while PvPHQ is down
    private void logFailure(UUID uuid, Throwable failure) {
        long now = clock.getAsLong();
        if (now < nextFailureLog) return;
        nextFailureLog = now + LOG_INTERVAL;
        Hqtiers.logger.warn("Failed to fetch PvPHQ ranked stats for {}: {}", uuid, failure.toString());
    }

    private void trim() {
        var iterator = entries.values().iterator();
        while (entries.size() > MAX_ENTRIES && iterator.hasNext()) {
            if (iterator.next().inFlight == null) iterator.remove();
        }
    }

    public synchronized void invalidate(UUID uuid) {
        Entry entry = entries.get(uuid);
        if (entry != null) entry.refreshAt = 0;
    }

    public synchronized long revision() {
        return revision;
    }

    public synchronized boolean refreshPlayers(Collection<UUID> players) {
        long now = clock.getAsLong();
        if (now < nextManualRefresh) return false;
        nextManualRefresh = now + 10_000;
        for (UUID uuid : players) {
            invalidate(uuid);
            fetch(uuid);
        }
        return true;
    }

    private static boolean hasTier(HqTiersStats stats) {
        return stats != null && stats.ladders().values().stream().anyMatch(ladder ->
                ladder.tierName() != null && !ladder.tierName().isBlank()
                        && !ladder.tierName().equalsIgnoreCase("Unranked")
                        && ladder.placementGames() >= ladder.placementTarget());
    }

    public enum Status {
        LOADING, READY, MISSING, FAILED
    }

    private static final class Entry {
        private HqTiersStats stats;
        private long refreshAt;
        private int failures;
        private int emptyResults;
        private CompletableFuture<HqTiersStats> inFlight;
        private CompletableFuture<?> queued;
    }
}
