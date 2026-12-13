package io.github.alexpitcher.borderlink.core.immigration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * What an agreement says, separately from who has accepted it. Dates are real UTC milliseconds.
 *
 * @param effectiveFrom first moment the agreement applies (accepted agreements wait until then); 0 = as soon as everybody accepted
 * @param expiresAt     the moment it stops applying; 0 = never
 */
public record Terms(String name, Set<String> parties, List<Provision> provisions, long effectiveFrom, long expiresAt) {

    public static final int MAX_PARTIES = 12;
    public static final int MAX_PROVISIONS = 80;

    public Terms {
        if (name == null || name.isBlank() || name.length() > 40) throw new IllegalArgumentException("name must be 1-40 characters");
        parties = Collections.unmodifiableSet(new TreeSet<>(parties));
        provisions = List.copyOf(provisions);
        if (parties.size() < 2 || parties.size() > MAX_PARTIES) throw new IllegalArgumentException("an agreement needs 2.." + MAX_PARTIES + " countries");
        if (provisions.isEmpty() || provisions.size() > MAX_PROVISIONS) throw new IllegalArgumentException("an agreement needs 1.." + MAX_PROVISIONS + " provisions");
        for (Provision p : provisions) {
            if (!parties.contains(p.granter()) || !parties.contains(p.beneficiary())) {
                throw new IllegalArgumentException("a provision names a country that is not a party: " + p.granter() + " -> " + p.beneficiary());
            }
        }
        if (effectiveFrom < 0 || expiresAt < 0) throw new IllegalArgumentException("dates must be >= 0");
        if (expiresAt != 0 && expiresAt <= effectiveFrom) throw new IllegalArgumentException("the agreement must expire after it takes effect");
    }

    /** The same provision type in both directions between every pair of parties. */
    public static List<Provision> reciprocal(ProvisionType type, Set<String> parties, int stayDays, int transitHours, Set<AuthKind> kinds) {
        List<Provision> out = new ArrayList<>();
        for (String a : new TreeSet<>(parties)) for (String b : new TreeSet<>(parties)) {
            if (!a.equals(b)) out.add(new Provision(type, a, b, stayDays, transitHours, kinds));
        }
        return out;
    }

    public Terms withParties(Set<String> p, List<Provision> pv) { return new Terms(name, p, pv, effectiveFrom, expiresAt); }

    /** The countries that grant something to someone (their rules change if this applies). */
    public Set<String> granters() {
        Set<String> s = new TreeSet<>();
        for (Provision p : provisions) s.add(p.granter());
        return s;
    }

    /**
     * A stable fingerprint of exactly what these terms say (SHA-256, hex). Computed from the content only, never from object
     * identity or hash codes, so the client and the server get the same value for the same terms. Acceptance carries it so that
     * an administrator can only accept the terms they were shown.
     */
    public String digest() {
        StringBuilder sb = new StringBuilder();
        sb.append(name.length()).append(':').append(name).append('|').append(effectiveFrom).append('|').append(expiresAt).append("|P");
        for (String x : parties) sb.append(',').append(x.length()).append(':').append(x);
        for (Provision p : provisions) {
            sb.append("|V").append(p.type().name()).append(',').append(p.granter().length()).append(':').append(p.granter())
              .append(',').append(p.beneficiary().length()).append(':').append(p.beneficiary())
              .append(',').append(p.stayDays()).append(',').append(p.transitHours());
            for (AuthKind k : p.kinds()) sb.append(',').append(k.name());
        }
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // SHA-256 is required of every Java platform
        }
    }

    public boolean sameAs(Terms o) { return Objects.equals(this, o); }
}
