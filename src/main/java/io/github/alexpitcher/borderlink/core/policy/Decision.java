package io.github.alexpitcher.borderlink.core.policy;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Outcome of a policy evaluation. {@code args} are literal strings (e.g. a country name) substituted into the
 * translated message; they never contain secrets.
 *
 * <p>An approval normally names the passport that was accepted. Where the authority does not require documents (open borders) an
 * approval can be <em>anonymous</em>: no passport, no nationality.
 */
public record Decision(boolean approved, DenialReason reason, List<String> args, UUID passportId, String nationalityId, DecisionInfo info) {

    public Decision {
        args = List.copyOf(args);
        info = info == null ? DecisionInfo.NONE : info;
        if (approved) {
            if ((passportId == null) != (nationalityId == null)) throw new IllegalArgumentException("passportId and nationalityId go together");
            if (reason != null) throw new IllegalArgumentException("approved decision cannot carry a reason");
        } else {
            Objects.requireNonNull(reason, "reason");
        }
    }

    public Decision(boolean approved, DenialReason reason, List<String> args, UUID passportId, String nationalityId) {
        this(approved, reason, args, passportId, nationalityId, DecisionInfo.NONE);
    }

    public boolean anonymous() { return approved && passportId == null; }

    public static Decision approve(UUID passportId, String nationalityId) {
        Objects.requireNonNull(passportId, "passportId");
        Objects.requireNonNull(nationalityId, "nationalityId");
        return new Decision(true, null, List.of(), passportId, nationalityId, DecisionInfo.NONE);
    }

    public static Decision approve(UUID passportId, String nationalityId, DecisionInfo info) {
        Objects.requireNonNull(passportId, "passportId");
        Objects.requireNonNull(nationalityId, "nationalityId");
        return new Decision(true, null, List.of(), passportId, nationalityId, info);
    }

    /** Admitted without a document (the authority does not require one). */
    public static Decision approveAnonymous(DecisionInfo info) {
        return new Decision(true, null, List.of(), null, null, info);
    }

    public static Decision deny(DenialReason reason, String... args) {
        return new Decision(false, reason, List.of(args), null, null, DecisionInfo.NONE);
    }

    public static Decision deny(DenialReason reason, DecisionInfo info, String... args) {
        return new Decision(false, reason, List.of(args), null, null, info);
    }
}
