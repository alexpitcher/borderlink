package io.github.alexpitcher.borderlink.core.gate;

import java.util.Optional;

/**
 * A daily opening window for one gate, on the game clock (Minecraft's day: tick 0 is 06:00, tick 6000 noon, tick 18000 midnight). The gate is
 * open from {@code openMinute} up to (not including) {@code closeMinute}; a window that runs past midnight (open 20:00, close 06:00) is fine.
 * Outside it the gate is closed the same safe way an administrator's closure is (doors shut when empty, never trapping anyone inside).
 * A schedule never overrides an administrator's explicit closure or maintenance; it only closes an otherwise open gate.
 */
public record GateSchedule(int openMinute, int closeMinute) {

    public static final int DAY_MINUTES = 24 * 60;
    public static final long DAY_TICKS = 24000L;

    public GateSchedule {
        if (openMinute < 0 || openMinute >= DAY_MINUTES || closeMinute < 0 || closeMinute >= DAY_MINUTES || openMinute == closeMinute) {
            throw new IllegalArgumentException("a schedule needs two different times of day: " + openMinute + " " + closeMinute);
        }
    }

    /** The game-clock minute of the day (0..1439) for a world day time in ticks. */
    public static int clockMinute(long dayTimeTicks) {
        long t = Math.floorMod(dayTimeTicks, DAY_TICKS);
        return (int) ((t * DAY_MINUTES / DAY_TICKS + 6 * 60) % DAY_MINUTES);
    }

    public boolean isOpenAtMinute(int minute) {
        return openMinute < closeMinute ? minute >= openMinute && minute < closeMinute : minute >= openMinute || minute < closeMinute;
    }

    public boolean isOpen(long dayTimeTicks) { return isOpenAtMinute(clockMinute(dayTimeTicks)); }

    /** "HH:MM" to a minute of the day, empty when it is not a time of day. */
    public static Optional<Integer> parseClock(String s) {
        if (s == null) return Optional.empty();
        String[] p = s.strip().split(":");
        if (p.length != 2) return Optional.empty();
        try {
            int h = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) return Optional.empty();
            return Optional.of(h * 60 + m);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    public static String clock(int minute) { return String.format("%02d:%02d", minute / 60, minute % 60); }

    public static Optional<GateSchedule> of(String open, String close) {
        Optional<Integer> o = parseClock(open), c = parseClock(close);
        if (o.isEmpty() || c.isEmpty() || o.get().equals(c.get())) return Optional.empty();
        return Optional.of(new GateSchedule(o.get(), c.get()));
    }

    /** "06:00-22:00". */
    public String text() { return clock(openMinute) + "-" + clock(closeMinute); }
}
