package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Objects;

/** Whom a row applies to: one nationality (an issuing country) or a named group of them. */
public record Subject(Kind kind, String id) {
    public enum Kind { COUNTRY, GROUP }

    public Subject {
        Objects.requireNonNull(kind, "kind");
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id must not be blank");
    }

    public static Subject country(String id) { return new Subject(Kind.COUNTRY, id); }

    public static Subject group(String id) { return new Subject(Kind.GROUP, id); }
}
