package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * A named set of countries inside one country's policy ("EU", "Commonwealth" ...). It is just a list of nationalities that
 * country writes rules about: not a country, not a passport issuer, and it grants nothing to anyone on another country's
 * behalf. Real-world unions are therefore only ever what a player configured.
 */
public record Group(String id, String name, Set<String> members) {

    public static final int MAX_MEMBERS = 64;
    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,24}");

    public Group {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("group id must be 1-24 of a-z, 0-9, _: '" + id + "'");
        if (name == null || name.isBlank() || name.length() > 32) throw new IllegalArgumentException("group name must be 1-32 characters");
        if (members.size() > MAX_MEMBERS) throw new IllegalArgumentException("a group holds at most " + MAX_MEMBERS + " countries");
        members = Collections.unmodifiableSet(new TreeSet<>(members));
    }

    public boolean contains(String countryId) { return members.contains(countryId); }

    public Group withMembers(Set<String> next) { return new Group(id, name, next); }

    public Group withName(String next) { return new Group(id, next, members); }
}
