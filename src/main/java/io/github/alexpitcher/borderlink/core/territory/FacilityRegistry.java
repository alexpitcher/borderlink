package io.github.alexpitcher.borderlink.core.territory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Named border-control facilities and which lanes belong to them. A facility is the thing a builder or administrator talks about
 * ("Gare du Nord arrivals"): a group of lanes run by one country in one dimension, each with a number that is unique inside it.
 *
 * <p>This registry stores only the grouping. Everything a lane is (where it stands, who governs it, what it checks) stays in the
 * equipment registry and the territory map, so a facility never becomes a second territory system: it has no area of its own and
 * no policy. Membership is by equipment identity, so a copied gate (which gets a fresh identity) never inherits another gate's
 * membership or number.
 *
 * <p>Pure and Minecraft-free; persisted by the data layer.
 */
public final class FacilityRegistry {

    public static final int MAX_NUMBER = 999;
    public static final int MAX_NAME = 32;

    /**
     * @param country the governing (authority) country of its lanes
     * @param auto    created automatically and never renamed: it disappears when its last lane does (a renamed or restored facility is kept)
     */
    public record Facility(UUID id, String name, String country, String dimension, boolean auto) {}

    /** @param number the lane number, unique inside the facility (1..{@link #MAX_NUMBER}) */
    public record Membership(UUID facility, int number) {}

    private final Map<UUID, Facility> facilities = new LinkedHashMap<>();
    private final Map<UUID, Membership> members = new LinkedHashMap<>();
    private long version;
    private Runnable listener = () -> {};

    public void setChangeListener(Runnable r) { listener = r == null ? () -> {} : r; }

    public long version() { return version; }

    private void changed() { version++; listener.run(); }

    // ------------------------------------------------------------------ reading

    public Collection<Facility> all() { return List.copyOf(facilities.values()); }

    public Optional<Facility> get(UUID id) { return Optional.ofNullable(id == null ? null : facilities.get(id)); }

    public Optional<Membership> membershipOf(UUID equipment) { return Optional.ofNullable(equipment == null ? null : members.get(equipment)); }

    public Optional<Facility> facilityOf(UUID equipment) { return membershipOf(equipment).flatMap(m -> get(m.facility())); }

    /** The equipment ids in a facility, by lane number. */
    public List<UUID> membersOf(UUID facility) {
        List<Map.Entry<UUID, Membership>> list = new ArrayList<>();
        for (var e : members.entrySet()) if (e.getValue().facility().equals(facility)) list.add(e);
        list.sort(Comparator.comparingInt((Map.Entry<UUID, Membership> e) -> e.getValue().number()).thenComparing(e -> e.getKey().toString()));
        return list.stream().map(Map.Entry::getKey).toList();
    }

    public Map<UUID, Membership> allMemberships() { return Map.copyOf(members); }

    public Optional<Facility> byName(String country, String name) {
        for (Facility f : facilities.values()) if (f.country().equals(country) && f.name().equalsIgnoreCase(name == null ? "" : name.strip())) return Optional.of(f);
        return Optional.empty();
    }

    // ------------------------------------------------------------------ changing

    /** Load from storage without notifying. */
    public void restore(Facility f) { facilities.put(f.id(), f); }

    public void restoreMember(UUID equipment, Membership m) { if (facilities.containsKey(m.facility())) members.put(equipment, m); }

    /** The lowest unused automatic name for a country: "Checkpoint 1", "Checkpoint 2", ... */
    public String nextAutoName(String country) {
        for (int n = 1; ; n++) {
            String name = "Checkpoint " + n;
            if (byName(country, name).isEmpty()) return name;
        }
    }

    public Facility create(String country, String dimension, String name, boolean auto, Supplier<UUID> ids) {
        UUID id = ids.get();
        while (facilities.containsKey(id)) id = ids.get();
        Facility f = new Facility(id, name, country, dimension, auto);
        facilities.put(id, f);
        changed();
        return f;
    }

    /** A valid, unused name (1..{@link #MAX_NAME} printable characters, unique among the country's facilities) or empty if refused. */
    public Optional<String> cleanName(String country, UUID except, String raw) {
        if (raw == null) return Optional.empty();
        String s = raw.strip().replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > MAX_NAME || s.chars().anyMatch(Character::isISOControl)) return Optional.empty();
        Optional<Facility> clash = byName(country, s);
        if (clash.isPresent() && !clash.get().id().equals(except)) return Optional.empty();
        return Optional.of(s);
    }

    /** Rename (which also makes it permanent). @return false when the name is invalid or taken, or the facility is unknown. */
    public boolean rename(UUID id, String raw) {
        Facility f = facilities.get(id);
        if (f == null) return false;
        Optional<String> name = cleanName(f.country(), id, raw);
        if (name.isEmpty()) return false;
        if (name.get().equals(f.name()) && !f.auto()) return true;
        facilities.put(id, new Facility(id, name.get(), f.country(), f.dimension(), false));
        changed();
        return true;
    }

    /** Delete an empty facility. @return false when it still has lanes or is unknown. */
    public boolean delete(UUID id) {
        if (!facilities.containsKey(id) || !membersOf(id).isEmpty()) return false;
        facilities.remove(id);
        changed();
        return true;
    }

    /**
     * Put a lane in a facility with the lowest free number, or keep it where it already is. A lane is in at most one facility.
     * @return the membership, or empty when the facility is unknown or full
     */
    public Optional<Membership> join(UUID equipment, UUID facility) {
        if (!facilities.containsKey(facility)) return Optional.empty();
        Membership current = members.get(equipment);
        if (current != null && current.facility().equals(facility)) return Optional.of(current);
        int number = lowestFree(facility);
        if (number > MAX_NUMBER) return Optional.empty();
        if (current != null) leave(equipment);
        Membership m = new Membership(facility, number);
        members.put(equipment, m);
        changed();
        return Optional.of(m);
    }

    /** Change a lane's number inside its facility. @return false when the number is out of range, taken, or the lane is not a member. */
    public boolean renumber(UUID equipment, int number) {
        Membership m = members.get(equipment);
        if (m == null || number < 1 || number > MAX_NUMBER) return false;
        if (m.number() == number) return true;
        for (var e : members.entrySet()) if (e.getValue().facility().equals(m.facility()) && e.getValue().number() == number) return false;
        members.put(equipment, new Membership(m.facility(), number));
        changed();
        return true;
    }

    /** The lane is gone or no longer a crossing. An automatic facility that loses its last lane goes with it. */
    public boolean leave(UUID equipment) {
        Membership m = members.remove(equipment);
        if (m == null) return false;
        Facility f = facilities.get(m.facility());
        if (f != null && f.auto() && membersOf(f.id()).isEmpty()) facilities.remove(f.id());
        changed();
        return true;
    }

    private int lowestFree(UUID facility) {
        boolean[] used = new boolean[MAX_NUMBER + 2];
        for (Membership m : members.values()) if (m.facility().equals(facility) && m.number() <= MAX_NUMBER) used[m.number()] = true;
        int n = 1;
        while (n <= MAX_NUMBER && used[n]) n++;
        return n;
    }
}
