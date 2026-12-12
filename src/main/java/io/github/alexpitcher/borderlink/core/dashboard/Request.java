package io.github.alexpitcher.borderlink.core.dashboard;

import io.github.alexpitcher.borderlink.core.territory.Edit;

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

    /** The gate at {@code equipmentId} lets people through from country {@code from} to country {@code to}. */
    record ResolveGate(UUID equipmentId, String from, String to) implements Request {}

    /** Forget the admin's direction choice for a gate (it goes back to what the map says). */
    record ClearGateChoice(UUID equipmentId) implements Request {}
}
