package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;

import java.util.List;
import java.util.UUID;

/** What the dashboard can ask the server to do. Each one is checked and applied atomically, or refused and changes nothing. */
public sealed interface Request {

    /** The admin closed the dashboard: forget the session. Never answered. */
    record Close() implements Request {}

    /** Send me a fresh snapshot. */
    record Refresh() implements Request {}

    /** Apply these territory edits, made against {@code revision}. */
    record ApplyEdits(long revision, List<Edit> edits) implements Request {
        public ApplyEdits { edits = List.copyOf(edits); }
    }

    record AddCountry(String presetId) implements Request {}

    record RemoveCountry(String countryId) implements Request {}

    /**
     * Create ({@code countryId} empty) or edit a country. For a new country the server chooses the id; for an edit the draft's
     * id must equal {@code countryId} (an id never changes).
     */
    record SaveCountry(String countryId, Country draft) implements Request {}

    /** Name a player as an administrator of a country. The server resolves the name; the client only says who. */
    record AddAdmin(String countryId, UUID player) implements Request {}

    record RemoveAdmin(String countryId, UUID player) implements Request {}

    /**
     * Set up a gate: {@code direction} relative to the country it stands in, the {@code foreign} country at the other end,
     * an optional {@code authority} (empty = the country it stands in) and the lane rule.
     */
    record ConfigureGate(UUID equipmentId, Direction direction, String foreign, String authority, LaneMode lane) implements Request {}

    /**
     * Set up a staffed booth: its own settings and, when {@code gate} is not null, the gate's setup in the same step (so one Apply on the
     * booth's screen changes both, or neither).
     */
    record ConfigureBooth(UUID equipmentId, ConfigureGate gate, io.github.alexpitcher.borderlink.core.booth.BoothSettings booth) implements Request {}

    /** Operators only: whether passports issued in one dimension are accepted at checkpoints of the others (#147). */
    record SetPassportsAcrossDimensions(boolean enabled) implements Request {}

    /** Forget the admin's choices for a gate (it goes back to what the map says). */
    record ClearGateChoice(UUID equipmentId) implements Request {}
}
