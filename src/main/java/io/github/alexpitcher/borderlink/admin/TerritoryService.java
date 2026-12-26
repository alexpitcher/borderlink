package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.preset.CountryPreset;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.territory.BuiltinEquipmentTypes;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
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

    /**
     * The administrator making a request. Both fields are decided by the server from the live player and the stored grants,
     * never read from a packet.
     *
     * @param authorized a server operator: may do everything, including creating and deleting countries
     * @param countries  the countries this player administers (ignored for operators)
     */
    public record Actor(UUID id, String name, boolean authorized, java.util.Set<String> countries) {
        public Actor { countries = java.util.Set.copyOf(countries); }

        public Actor(UUID id, String name, boolean authorized) { this(id, name, authorized, java.util.Set.of()); }

        public boolean canAdminister(String countryId) { return authorized || countries.contains(countryId); }

        /** May open the dashboard at all. */
        public boolean any() { return authorized || !countries.isEmpty(); }
    }

    public enum Failure {
        UNAUTHORIZED, UNKNOWN_PRESET, COUNTRY_EXISTS, UNKNOWN_COUNTRY, COUNTRY_IN_USE, UNKNOWN_EQUIPMENT, BAD_CHOICE,
        BAD_COUNTRY, NAME_TAKEN, CODE_TAKEN, TOO_MANY_ADMINS, ALREADY_ADMIN, NOT_ADMIN, UNKNOWN_PLAYER,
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
        if (!actor.any()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        var map = data.territory().map();
        for (Edit edit : edits) {
            String country = edit instanceof Edit.Add a ? a.countryId()
                    : edit instanceof Edit.Reshape r ? map.region(r.regionId()).map(Region::countryId).orElse("")
                    : edit instanceof Edit.Remove r ? map.region(r.regionId()).map(Region::countryId).orElse("")
                    : "";
            if (!country.isEmpty() && !actor.canAdminister(country)) return Result.fail(Failure.UNAUTHORIZED, country);
        }
        var outcome = map.applyBatch(edits, expectedRevision, id -> data.definitions().country(id).isPresent());
        if (!outcome.ok()) return Result.territory(outcome.rejection(), outcome.detail());
        data.setDirty();
        for (Region r : outcome.added()) audit(data, actor, nowMillisUtc, "claimed " + describe(data, r), r.countryId());
        for (Region r : outcome.changed()) audit(data, actor, nowMillisUtc, "reshaped " + describe(data, r), r.countryId());
        for (Region r : outcome.removed()) audit(data, actor, nowMillisUtc, "gave up " + describe(data, r), r.countryId());
        return Result.success();
    }

    // ------------------------------------------------------------------ countries

    public static Result addCountry(BorderLinkData data, PresetCatalog presets, Actor actor, String presetId, long nowMillisUtc) {
        return addCountry(data, presets, actor, presetId, null, nowMillisUtc);
    }

    /**
     * Add a preset country to the network of {@code dimension}. When the preset's country already exists but belongs to another
     * dimension's network, this dimension gets its own independent copy under a derived id (#147); {@code null} means no dimension
     * (every existing country counts, as before).
     */
    public static Result addCountry(BorderLinkData data, PresetCatalog presets, Actor actor, String presetId, String dimension, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        CountryPreset preset = presets.get(presetId).orElse(null);
        if (preset == null) return Result.fail(Failure.UNKNOWN_PRESET, presetId);
        Country c = preset.country();
        if (data.definitions().country(c.id()).isPresent()) {
            if (dimension == null || NetworkScope.inDimension(data, dimension, c.id())) return Result.fail(Failure.COUNTRY_EXISTS, c.id());
            String copyId = dimensionId(data, c.id(), dimension);
            if (data.definitions().country(copyId).isPresent() && NetworkScope.inDimension(data, dimension, copyId)) return Result.fail(Failure.COUNTRY_EXISTS, copyId);
            c = new Country(copyId, c.displayName(), c.demonym(), c.code(), c.passportValidityDays(), c.selfServiceIssuance(), c.entry(), c.colour(), c.languages(), c.flag(), c.passportDesign());
        }
        Result clash = uniqueness(data, c, c.id(), dimension);
        if (!clash.ok()) return clash;
        data.setDefinitions(data.definitions().withCountry(c));
        if (dimension != null && !dimension.isEmpty()) data.setCountryOrigin(c.id(), dimension);
        data.territory().equipment().touch();
        audit(data, actor, nowMillisUtc, "added country " + c.displayName() + " (" + c.id() + ") from preset", c.id());
        return Result.success();
    }

    /** Whether this dimension's network already has the preset country (the original, or the copy made for it). */
    static boolean presetPresent(BorderLinkData data, String presetCountryId, String dimension) {
        if (data.definitions().country(presetCountryId).isEmpty()) return false;
        if (NetworkScope.inDimension(data, dimension, presetCountryId)) return true;
        String copy = dimensionId(data, presetCountryId, dimension);
        return data.definitions().country(copy).isPresent() && NetworkScope.inDimension(data, dimension, copy);
    }

    /** {@code borderlink:france} added again for {@code minecraft:the_nether} becomes {@code borderlink:france_the_nether} (numbered if that is taken by a country elsewhere). */
    private static String dimensionId(BorderLinkData data, String baseId, String dimension) {
        String path = dimension.contains(":") ? dimension.substring(dimension.indexOf(':') + 1) : dimension;
        String slug = path.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        String id = baseId + "_" + (slug.isEmpty() ? "dim" : slug);
        for (int n = 2; data.definitions().country(id).isPresent() && !NetworkScope.inDimension(data, dimension, id); n++) id = baseId + "_" + slug + "_" + n;
        return id;
    }

    /**
     * Create a country from scratch ({@code existingId} empty; operators only) or change an existing one (operators and that
     * country's own administrators). The id of a new country is chosen here, from its name; an existing id never changes.
     * Equipment already standing in the country notices the change and re-resolves its assignment, language and look.
     */
    public static Result saveCountry(BorderLinkData data, Actor actor, String existingId, Country draft, long nowMillisUtc) {
        return saveCountry(data, actor, existingId, draft, null, nowMillisUtc);
    }

    /** As above for the network of {@code dimension}: names and codes only have to be unique among the countries that share it ({@code null}: among all). */
    public static Result saveCountry(BorderLinkData data, Actor actor, String existingId, Country draft, String dimension, long nowMillisUtc) {
        boolean creating = existingId == null || existingId.isEmpty();
        if (creating ? !actor.authorized() : !actor.canAdminister(existingId)) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        Country before = creating ? null : data.definitions().country(existingId).orElse(null);
        if (!creating && before == null) return Result.fail(Failure.UNKNOWN_COUNTRY, existingId);
        String id = creating ? freshId(data, draft.displayName()) : existingId;
        Country c;
        try {
            c = new Country(id, draft.displayName().trim(), draft.demonym().trim(), draft.code(), draft.passportValidityDays(),
                    draft.selfServiceIssuance(), draft.entry(), draft.colour(), draft.languages(), draft.flag(), draft.passportDesign());
        } catch (IllegalArgumentException e) {
            return Result.fail(Failure.BAD_COUNTRY, e.getMessage());
        }
        Result clash = uniqueness(data, c, id, dimension);
        if (!clash.ok()) return clash;
        if (c.equals(before)) return Result.success();
        data.setDefinitions(data.definitions().withCountry(c));
        if (creating && dimension != null && !dimension.isEmpty()) data.setCountryOrigin(c.id(), dimension);
        data.territory().equipment().touch();
        audit(data, actor, nowMillisUtc, (creating ? "created country " : "changed country ") + c.displayName() + " (" + c.id() + ")", c.id());
        return Result.success();
    }

    /** Operators only: accept (or stop accepting) passports of one dimension's countries at the checkpoints of the others (#147). */
    public static Result setPassportsAcrossDimensions(BorderLinkData data, Actor actor, boolean enabled, long nowMillisUtc) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        if (data.passportsAcrossDimensions() == enabled) return Result.success();
        data.setPassportsAcrossDimensions(enabled);
        data.territory().equipment().touch();
        audit(data, actor, nowMillisUtc, enabled ? "now accepts passports across dimensions" : "no longer accepts passports across dimensions");
        return Result.success();
    }

    /** Names and codes identify countries to people (passport serials start with the code): no two may match. */
    private static Result uniqueness(BorderLinkData data, Country c, String ownId, String dimension) {
        for (Country o : data.definitions().countries().values()) {
            if (o.id().equals(ownId)) continue;
            if (dimension != null && !NetworkScope.inDimension(data, dimension, o.id())) continue;
            if (o.displayName().equalsIgnoreCase(c.displayName())) return Result.fail(Failure.NAME_TAKEN, o.displayName());
            if (o.code().equals(c.code())) return Result.fail(Failure.CODE_TAKEN, o.code());
        }
        return Result.success();
    }

    private static String freshId(BorderLinkData data, String name) {
        StringBuilder slug = new StringBuilder();
        for (char ch : name.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) slug.append(ch);
            else if (slug.length() > 0 && slug.charAt(slug.length() - 1) != '_') slug.append('_');
        }
        String base = slug.length() == 0 ? "country" : slug.toString().replaceAll("_+$", "");
        if (base.length() > 40) base = base.substring(0, 40);
        String id = "borderlink_custom:" + base;
        for (int n = 2; data.definitions().country(id).isPresent(); n++) id = "borderlink_custom:" + base + "_" + n;
        return id;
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
        data.territory().admins().removeCountry(countryId);
        data.immigration().removeCountry(countryId, nowMillisUtc);
        data.approvals().removeCountry(countryId);
        data.clearCountryOrigin(countryId);
        data.territory().equipment().touch();
        data.setDirty();
        audit(data, actor, nowMillisUtc, "removed country " + c.displayName() + " (" + countryId + ") and " + regions + " region(s)", countryId);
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

    // ------------------------------------------------------------------ country administrators

    /** Name a player as an administrator of a country (operators, and the country's own administrators, may). */
    public static Result addAdmin(BorderLinkData data, Actor actor, String countryId, UUID player, String playerName, long nowMillisUtc) {
        Country c = data.definitions().country(countryId).orElse(null);
        if (c == null) return Result.fail(Failure.UNKNOWN_COUNTRY, countryId);
        if (!actor.canAdminister(countryId)) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        if (playerName == null || playerName.isBlank()) return Result.fail(Failure.UNKNOWN_PLAYER, String.valueOf(player));
        var admins = data.territory().admins();
        if (admins.isAdmin(countryId, player)) return Result.fail(Failure.ALREADY_ADMIN, playerName);
        if (!admins.add(countryId, player, playerName)) return Result.fail(Failure.TOO_MANY_ADMINS, countryId);
        audit(data, actor, nowMillisUtc, "named " + playerName + " an administrator of " + c.displayName(), c.id());
        return Result.success();
    }

    public static Result removeAdmin(BorderLinkData data, Actor actor, String countryId, UUID player, long nowMillisUtc) {
        Country c = data.definitions().country(countryId).orElse(null);
        if (c == null) return Result.fail(Failure.UNKNOWN_COUNTRY, countryId);
        if (!actor.canAdminister(countryId)) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        String name = data.territory().admins().of(countryId).stream().filter(a -> a.id().equals(player)).map(a -> a.name()).findFirst().orElse(null);
        if (name == null) return Result.fail(Failure.NOT_ADMIN, String.valueOf(player));
        data.territory().admins().remove(countryId, player);
        audit(data, actor, nowMillisUtc, "removed " + name + " as an administrator of " + c.displayName(), c.id());
        return Result.success();
    }

    // ------------------------------------------------------------------ equipment

    /**
     * Set up a gate. The gate already knows which country it stands in (the map says so) and inherits its jurisdiction; the
     * administrator only says which way travellers go and which foreign country is at the other end, plus the optional
     * foreign authority and lane rule. Requires administering the country the gate stands in.
     */
    public static Result configureGate(BorderLinkData data, Actor actor, UUID equipmentId, Direction direction, String foreign,
                                       String authority, LaneMode lane, long nowMillisUtc) {
        Equipment e = data.territory().equipment().get(equipmentId).orElse(null);
        if (e == null || !e.type().equals(BuiltinEquipmentTypes.GATE)) return Result.fail(Failure.UNKNOWN_EQUIPMENT, String.valueOf(equipmentId));
        var map = data.territory().map();
        String location = BuiltinEquipmentTypes.locationOf(map, e).orElse("");
        if (location.isEmpty()) return Result.fail(Failure.BAD_CHOICE, "outside");
        if (!actor.canAdminister(location)) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        // A departure to any country (#258): no destination country, and this country must run the gate itself.
        boolean any = direction == Direction.DEPARTURE && GateSetting.ANY_COUNTRY.equals(foreign);
        Country foreignCountry = any ? null : data.definitions().country(foreign).orElse(null);
        String auth = authority == null || authority.equals(location) ? "" : authority;
        if (direction == null || lane == null || (!any && foreignCountry == null) || foreign.equals(location)
                || (any && !auth.isEmpty()) || (!any && !auth.isEmpty() && !auth.equals(foreign))) {
            return Result.fail(Failure.BAD_CHOICE, direction + " " + foreign);
        }
        Country loc = data.definitions().country(location).orElse(null);
        if (loc == null) return Result.fail(Failure.UNKNOWN_COUNTRY, location);
        String foreignName = any ? "any country" : foreignCountry.displayName();
        data.territory().equipment().update(e.withSetting(new GateSetting(direction, foreign, auth, lane)));
        audit(data, actor, nowMillisUtc, "set gate " + shortId(e.id()) + " at " + e.x() + "," + e.y() + "," + e.z() + " in " + loc.displayName() + ": "
                + (direction == Direction.ARRIVAL ? "arrivals from " : "departures to ") + foreignName
                + (auth.isEmpty() ? "" : ", run by " + foreignName) + (lane == LaneMode.ALL ? "" : ", lane " + lane.name().toLowerCase(java.util.Locale.ROOT)), location, auth);
        return Result.success();
    }

    /** Forget an admin's choices for a gate (it reverts to what the map says). */
    public static Result clearGateChoice(BorderLinkData data, Actor actor, UUID equipmentId, long nowMillisUtc) {
        Equipment e = data.territory().equipment().get(equipmentId).orElse(null);
        if (e == null) return Result.fail(Failure.UNKNOWN_EQUIPMENT, String.valueOf(equipmentId));
        String location = BuiltinEquipmentTypes.locationOf(data.territory().map(), e).orElse("");
        if (!(location.isEmpty() ? actor.authorized() : actor.canAdminister(location))) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        if (e.setting().equals(GateSetting.NONE)) return Result.success();
        data.territory().equipment().update(e.withSetting(GateSetting.NONE));
        audit(data, actor, nowMillisUtc, "cleared the settings of gate " + shortId(e.id()), location);
        return Result.success();
    }

    // ------------------------------------------------------------------ helpers

    private static void audit(BorderLinkData data, Actor actor, long now, String summary, String... countries) {
        data.territory().audit().add(now, actor.id(), actor.name(), summary, java.util.Arrays.stream(countries).filter(c -> c != null && !c.isEmpty()).toList());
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
