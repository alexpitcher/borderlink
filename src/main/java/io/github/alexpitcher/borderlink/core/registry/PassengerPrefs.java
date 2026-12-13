package io.github.alexpitcher.borderlink.core.registry;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A passenger's own settings and the reminders already sent to them. Private to the holder: nothing here is visible to anyone
 * else, and it is only ever read or written for the player making the request.
 *
 * <p>Expiry reminders are optional and never repeat: each (passport, stage) pair is sent at most once, and the sent marker
 * is kept (so a restart, a relog or a changed setting cannot send it again).
 */
public final class PassengerPrefs {

    public static final int DEFAULT_LEAD_DAYS = 30, MIN_LEAD_DAYS = 1, MAX_LEAD_DAYS = 120;

    /** @param enabled whether reminders are wanted; @param leadDays how many in-game days before expiry the first reminder is due */
    public record Reminders(boolean enabled, int leadDays) {
        public Reminders {
            leadDays = Math.max(MIN_LEAD_DAYS, Math.min(MAX_LEAD_DAYS, leadDays));
        }
    }

    /** Which reminder: before expiry (within the lead time) or after it. */
    public enum Stage { EXPIRING, EXPIRED }

    private final Map<UUID, Reminders> reminders = new HashMap<>();
    private final Set<String> sent = new HashSet<>();
    private Runnable onChange = () -> {};

    void setChangeListener(Runnable r) { onChange = r == null ? () -> {} : r; }

    public Reminders remindersOf(UUID holder) { return reminders.getOrDefault(holder, new Reminders(true, DEFAULT_LEAD_DAYS)); }

    public void setReminders(UUID holder, Reminders r) {
        if (r.equals(remindersOf(holder))) return;
        reminders.put(holder, r);
        onChange.run();
    }

    /** Claim the reminder: true exactly once per (passport, stage), ever. */
    public boolean claim(UUID passport, Stage stage) {
        if (!sent.add(passport + ":" + stage.name())) return false;
        onChange.run();
        return true;
    }

    public boolean wasSent(UUID passport, Stage stage) { return sent.contains(passport + ":" + stage.name()); }

    /** Forget what is held for a passport that no longer exists (and its holder's settings when asked). */
    public void forgetPassport(UUID passport) {
        if (sent.removeIf(k -> k.startsWith(passport + ":"))) onChange.run();
    }

    public Map<UUID, Reminders> allReminders() { return Collections.unmodifiableMap(reminders); }

    public Set<String> allSent() { return Collections.unmodifiableSet(sent); }

    /** For loading only. */
    public void restore(UUID holder, Reminders r) { reminders.put(holder, r); }

    public void restoreSent(String key) { sent.add(key); }
}
