package io.github.alexpitcher.borderlink.block;

import io.github.alexpitcher.borderlink.compat.TimetableSource;
import io.github.alexpitcher.borderlink.compat.TimetableSources;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** One shared, read-only look at the timetable for all boards near each other, so that a hall full of boards asks MTR once. Server thread only. */
public final class BoardFeed {

    /** Boards in the same square share an answer; the search reaches past it so that every board in it sees {@code BoardRules.REACH} blocks. */
    private static final int CELL = 32, PER_PLATFORM = 8;
    private static final long REFRESH_MS = 2_000, LOST_MS = 10_000;

    /** @param at when it arrived, on this computer's clock */
    public record Answer(TimetableSource.Fetched data, long at) {}

    private record Key(ResourceKey<Level> dimension, int x, int z) {}

    private static final class Slot { Answer answer; long asked, used; }

    private static final Map<Key, Slot> SLOTS = new HashMap<>();
    private static Optional<TimetableSource> replacement;

    private BoardFeed() {}

    /** Tests only: a source to read instead of MTR (null: MTR again). */
    public static void replaceSource(TimetableSource source) {
        replacement = source == null ? null : Optional.of(source);
        SLOTS.clear();
    }

    public static void clear() { SLOTS.clear(); }

    private static Optional<TimetableSource> source() { return replacement != null ? replacement : TimetableSources.get(); }

    public static boolean available() { return source().isPresent(); }

    /** The newest answer for this place, or null when none has come yet; asks for a new one when it is old. */
    public static Answer look(ServerLevel level, BlockPos pos) {
        var src = source();
        if (src.isEmpty()) return null;
        long now = System.currentTimeMillis();
        Slot s = SLOTS.computeIfAbsent(new Key(level.dimension(), Math.floorDiv(pos.getX(), CELL), Math.floorDiv(pos.getZ(), CELL)), k -> {
            SLOTS.values().removeIf(old -> now - old.used > 60_000);
            return new Slot();
        });
        s.used = now;
        boolean waiting = s.asked > (s.answer == null ? 0 : s.answer.at);
        if (waiting ? now - s.asked > LOST_MS : s.answer == null || now - s.answer.at >= REFRESH_MS) {
            s.asked = now;
            int cx = Math.floorDiv(pos.getX(), CELL) * CELL + CELL / 2, cz = Math.floorDiv(pos.getZ(), CELL) * CELL + CELL / 2;
            src.get().fetchAround(level, cx, cz, io.github.alexpitcher.borderlink.core.board.BoardRules.REACH + CELL, PER_PLATFORM,
                    f -> s.answer = new Answer(f, Math.max(s.asked, System.currentTimeMillis())));
        }
        return s.answer;
    }
}
