package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.Rejection;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every change an admin can make to countries, territory and equipment assignment goes through here, and only here. The
 * caller (the network handler) establishes <em>who</em> is acting and whether they are authorised; this class re-checks
 * the flag so a forgotten check cannot change anything, validates the request against the authoritative state, applies it
 * atomically, and writes the audit trail. Nothing here touches the world or scans chunks.
 */
public final class TerritoryService {

    /** The administrator making a request. {@code authorized} is decided by the server, never read from a packet. */
    public record Actor(UUID id, String name, boolean authorized) {}

    public enum Failure {
        UNAUTHORIZED, UNKNOWN_PRESET, COUNTRY_EXISTS, UNKNOWN_COUNTRY, COUNTRY_IN_USE, UNKNOWN_EQUIPMENT, BAD_CHOICE,
        /** The territory edit itself was refused; see {@link Result#rejection()}. */
        TERRITORY
    }

    /** @param detail technical detail for logs and tooltips (never needed to understand the failure) */
    public record Result(boolean ok, Failure failure, Rejection rejection, String detail) {
        static Result success() { return new Result(true, null, null, ""); }
        static Result fail(Failure f, String detail) { return new Result(false, f, null, detail); }
        static Result territory(Rejection r, String detail) { return new Result(false, Failure.TERRITORY, r, detail); }
    }

    private TerritoryService() {}

    // ------------------------------------------------------------------ territory

    public static Result applyEdits(BorderLinkData data, Actor actor, long expectedRevision, List<Edit> edits, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        var map = data.territory().map();
        var outcome = map.applyBatch(edits, expectedRevision, id -> data.definitions().country(id).isPresent());
        if (!outcome.ok()) return Result.territory(outcome.rejection(), outcome.detail());
        data.setDirty();
        for (Region r : outcome.added()) audit(data, actor, nowMillisUtc, "claimed " + describe(data, r));
        for (Region r : outcome.changed()) audit(data, actor, nowMillisUtc, "reshaped " + describe(data, r));
        for (Region r : outcome.removed()) audit(data, actor, nowMillisUtc, "gave up " + describe(data, r));
        return Result.success();
    }

    // ------------------------------------------------------------------ countries

    public static Result addCountry(BorderLinkData data, PresetCatalog presets, Actor actor, String presetId, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        CountryPreset preset = presets.get(presetId).orElse(null);
        if (preset == null) return Result.fail(Failure.UNKNOWN_PRESET, presetId);
        Country c = preset.country();
        if (data.definitions().country(c.id()).isPresent()) return Result.fail(Failure.COUNTRY_EXISTS, c.id());
        data.setDefinitions(data.definitions().withCountry(c));
        audit(data, actor, nowMillisUtc, "added country " + c.displayName() + " (" + c.id() + ") from preset");
        return Result.success();
    }

    /**
     * Remove a country. Refused while it is still in use: while any passport was issued by it, or any hand-written
     * checkpoint (datapack/import) joins it. Its territory and the checkpoints the system generated for its gates go with it.
     */
    public static Result removeCountry(BorderLinkData data, Actor actor, String countryId, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        Country c = data.definitions().country(countryId).orElse(null);
        if (c == null) return Result.fail(Failure.UNKNOWN_COUNTRY, countryId);
        var block = removalBlock(data, countryId);
        if (block.isPresent()) return Result.fail(Failure.COUNTRY_IN_USE, block.get());
        List<String> auto = new ArrayList<>();
        for (Checkpoint cp : data.definitions().checkpoints().values()) {
            if (cp.fromCountryId().equals(countryId) || cp.toCountryId().equals(countryId)) auto.add(cp.id());   // only generated ones remain (see removalBlock)
        }
        var defs = data.definitions().withoutCountry(countryId);
        for (String id : auto) defs = defs.withoutCheckpoint(id);
        data.setDefinitions(defs);
        int regions = data.territory().map().removeCountry(countryId).size();
        data.setDirty();
        audit(data, actor, nowMillisUtc, "removed country " + c.displayName() + " (" + countryId + ") and " + regions + " region(s)");
        return Result.success();
    }

    /**
     * Why a country cannot be removed right now: a short key ({@code passports} or {@code checkpoint}), or empty when it can.
     * A country is in use while any passport it issued exists, or any hand-written (datapack/import/command) checkpoint joins it.
     */
    public static java.util.Optional<String> removalBlock(BorderLinkData data, String countryId) {
        if (data.passports().all().stream().anyMatch(p -> p.countryId().equals(countryId))) return java.util.Optional.of("passports");
        for (Checkpoint cp : data.definitions().checkpoints().values()) {
            if ((cp.fromCountryId().equals(countryId) || cp.toCountryId().equals(countryId)) && !AutoCheckpoints.isAuto(cp.id())) return java.util.Optional.of("checkpoint");
        }
        return java.util.Optional.empty();
    }

    // ------------------------------------------------------------------ equipment

    /**
     * Say which country is on the other side of a gate whose placement left it ambiguous (the one case the system prompts
     * for). {@code from -> to} is the direction of travel through the gate.
     */
    public static Result resolveGate(BorderLinkData data, Actor actor, UUID equipmentId, String from, String to, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        Equipment e = data.territory().equipment().get(equipmentId).orElse(null);
        if (e == null || !e.type().equals(BuiltinEquipmentTypes.GATE)) return Result.fail(Failure.UNKNOWN_EQUIPMENT, String.valueOf(equipmentId));
        Country f = data.definitions().country(from).orElse(null);
        Country t = data.definitions().country(to).orElse(null);
        if (f == null || t == null || from.equals(to)) return Result.fail(Failure.BAD_CHOICE, from + " -> " + to);
        data.territory().equipment().update(e.withOverride(from, to));
        audit(data, actor, nowMillisUtc, "set gate " + shortId(e.id()) + " at " + e.x() + "," + e.y() + "," + e.z() + " to " + f.displayName() + " → " + t.displayName());
        return Result.success();
    }

    /** Forget an admin's choice for a gate (it reverts to what the map says). */
    public static Result clearGateChoice(BorderLinkData data, Actor actor, UUID equipmentId, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        Equipment e = data.territory().equipment().get(equipmentId).orElse(null);
        if (e == null) return Result.fail(Failure.UNKNOWN_EQUIPMENT, String.valueOf(equipmentId));
        if (!e.hasOverride()) return Result.success();
        data.territory().equipment().update(e.withOverride("", ""));
        audit(data, actor, nowMillisUtc, "cleared the manual direction of gate " + shortId(e.id()));
        return Result.success();
    }

    // ------------------------------------------------------------------ helpers

    private static void audit(BorderLinkData data, Actor actor, long now, String summary) {
        data.territory().audit().add(now, actor.id(), actor.name(), summary);
    }

    private static String describe(BorderLinkData data, Region r) {
        String name = data.definitions().country(r.countryId()).map(Country::displayName).orElse(r.countryId());
        return r.id() + " (" + name + ") " + r.rect().width() + "x" + r.rect().depth() + " at " + r.rect().minX() + "," + r.rect().minZ()
                + " in " + r.dimension();
    }

    static String shortId(UUID id) { return id.toString().substring(0, 8); }

    /** Convenience for callers that only have the registry. */
    public static TerritoryRegistry map(BorderLinkData data) { return data.territory().map(); }
}
