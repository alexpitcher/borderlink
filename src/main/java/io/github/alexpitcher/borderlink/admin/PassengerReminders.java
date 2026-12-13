package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.PassportRecord;
import io.github.alexpitcher.borderlink.core.registry.Documents;
import io.github.alexpitcher.borderlink.core.registry.PassengerPrefs;
import io.github.alexpitcher.borderlink.core.registry.PassportRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Expiry reminders for a holder's own passports. Pure: decides what is due; the caller delivers it privately to that one player.
 * Each (passport, stage) is claimed exactly once ever ({@link PassengerPrefs#claim}), so logging in again, restarting the server or
 * an hourly check never repeats it, and a holder who switched reminders off is never told. Only the latest passport of each
 * nationality is considered: a superseded or revoked one is not worth a reminder.
 */
public final class PassengerReminders {

    public record Due(PassportRecord passport, PassengerPrefs.Stage stage, long daysLeft) {}

    private PassengerReminders() {}

    /** What is newly due now for {@code holder}; each returned item has been claimed, so asking again returns nothing. */
    public static List<Due> claimDue(PassportRegistry registry, UUID holder, long nowTick) {
        var prefs = registry.prefs();
        var r = prefs.remindersOf(holder);
        List<Due> out = new ArrayList<>();
        if (!r.enabled()) return out;
        for (Documents.Held h : Documents.nationalities(registry, holder, nowTick)) {
            PassportRecord p = h.passport();
            long days = Documents.daysLeft(p, nowTick);
            if (h.status() == Documents.Status.EXPIRED) {
                if (prefs.claim(p.id(), PassengerPrefs.Stage.EXPIRED)) out.add(new Due(p, PassengerPrefs.Stage.EXPIRED, days));
            } else if (days <= r.leadDays()) {
                if (prefs.claim(p.id(), PassengerPrefs.Stage.EXPIRING)) out.add(new Due(p, PassengerPrefs.Stage.EXPIRING, days));
            }
        }
        return out;
    }
}
