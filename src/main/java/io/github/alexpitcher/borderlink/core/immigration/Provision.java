package io.github.alexpitcher.borderlink.core.immigration;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * One directional right: {@code granter} gives the nationals of {@code beneficiary} something. A reciprocal arrangement is simply
 * two provisions, one each way (see {@link Terms#reciprocal}); nothing is ever implied in the other direction.
 */
public record Provision(ProvisionType type, String granter, String beneficiary, int stayDays, int transitHours, Set<AuthKind> kinds) {

    public static final int DEFAULT_TRANSIT_HOURS = 24;

    public Provision {
        Objects.requireNonNull(type, "type");
        if (granter == null || granter.isBlank() || beneficiary == null || beneficiary.isBlank()) throw new IllegalArgumentException("both countries are required");
        if (granter.equals(beneficiary)) throw new IllegalArgumentException("a country cannot grant itself rights");
        if (stayDays < 0 || stayDays > Rule.MAX_STAY_DAYS) throw new IllegalArgumentException("stayDays must be 0.." + Rule.MAX_STAY_DAYS);
        if (transitHours < 0 || transitHours > Rule.MAX_TRANSIT_HOURS) throw new IllegalArgumentException("transitHours must be 0.." + Rule.MAX_TRANSIT_HOURS);
        if (type == ProvisionType.TRANSIT && transitHours == 0) throw new IllegalArgumentException("a transit provision needs hours");
        kinds = Collections.unmodifiableSet(new TreeSet<>(kinds));
        if (type == ProvisionType.RECOGNISE_PERMITS && kinds.isEmpty()) throw new IllegalArgumentException("recognising permits needs at least one kind");
    }

    public static Provision of(ProvisionType type, String granter, String beneficiary) {
        return new Provision(type, granter, beneficiary, 0, type == ProvisionType.TRANSIT ? DEFAULT_TRANSIT_HOURS : 0,
                type == ProvisionType.RECOGNISE_PERMITS ? Set.of(AuthKind.ETA, AuthKind.TOURIST_VISA) : Set.of());
    }

    /** The access this provision gives, or null when it does not set an access level (transit, recognition). */
    public Rule accessRule() {
        return switch (type) {
            case FREE_MOVEMENT -> Rule.of(Access.FREE_MOVEMENT);
            case VISA_FREE -> Rule.of(Access.VISA_FREE, stayDays);
            case ETA_REQUIRED -> Rule.of(Access.ETA_REQUIRED);
            default -> null;
        };
    }
}
