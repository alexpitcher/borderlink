package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Who may be issued this country's passport by self-service, beyond the country's own on/off switch, and which other
 * nationalities a holder may keep. (The second part is checked when a document is issued; the first is the same on renewal.)
 *
 * @param residentsOnly   self-service issuance requires an active residence permit issued by this country
 * @param otherNationality what a holder of this country's passport may also hold
 * @param listedOthers    the nationalities allowed when {@code otherNationality == LISTED}
 */
public record Citizenship(boolean residentsOnly, Other otherNationality, Set<String> listedOthers) {

    public enum Other { ANY, NONE, LISTED }

    public Citizenship {
        java.util.Objects.requireNonNull(otherNationality, "otherNationality");
        listedOthers = Collections.unmodifiableSet(new TreeSet<>(listedOthers));
    }

    public static Citizenship open() { return new Citizenship(false, Other.ANY, Set.of()); }

    public boolean mayAlsoHold(String otherCountryId) {
        return switch (otherNationality) {
            case ANY -> true;
            case NONE -> false;
            case LISTED -> listedOthers.contains(otherCountryId);
        };
    }
}
