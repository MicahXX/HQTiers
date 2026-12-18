package me.micahcode.hqtiers.client.leaderboard;

import net.minecraft.network.chat.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;

/** TR won or lost over some duels. Placements don't count, they have no TR yet. */
public record TrChange(int tr, int wins, int losses) {
    private static final int GAIN = 0x4ADE80;
    private static final int LOSS = 0xF87171;
    private static final int EVEN = 0xB5A98E;

    /** Adds up every duel, since TR starts over with each new tier. */
    static TrChange since(Collection<RatingHistoryClient.Point> points, long start) {
        int tr = 0, wins = 0, losses = 0;
        for (var point : points) {
            if (point.trDelta() == null || HistoryRange.epochMillis(point.timestamp()) < start) continue;
            tr += point.trDelta();
            int result = point.delta() == null ? point.trDelta() : point.delta();
            if (result > 0) wins++;
            else if (result < 0) losses++;
        }
        return new TrChange(tr, wins, losses);
    }

    public static TrChange sum(Collection<TrChange> changes) {
        return new TrChange(changes.stream().mapToInt(TrChange::tr).sum(), changes.stream().mapToInt(TrChange::wins).sum(),
                changes.stream().mapToInt(TrChange::losses).sum());
    }

    static long startOfDay() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    public boolean played() {
        return wins + losses > 0;
    }

    public String signed() {
        return (tr >= 0 ? "+" : "") + tr;
    }

    public int color() {
        return tr > 0 ? GAIN : tr < 0 ? LOSS : EVEN;
    }

    public Component text() {
        return Component.literal(signed() + " TR").withColor(color());
    }

    public Component record() {
        return Component.literal(wins + "W ").withColor(GAIN).append(Component.literal(losses + "L").withColor(LOSS));
    }
}
