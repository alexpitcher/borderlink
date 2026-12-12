package io.github.alexpitcher.borderlink.core.policy;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Outcome of a policy evaluation. {@code args} are literal strings (e.g. a country name) substituted into the
 * translated message; they never contain secrets.
 */
public record Decision(boolean approved, DenialReason reason, List<String> args, UUID passportId, String nationalityId) {

    public Decision {
        args = List.copyOf(args);
        if (approved) {
            Objects.requireNonNull(passportId, "passportId");
            Objects.requireNonNull(nationalityId, "nationalityId");
            if (reason != null) throw new IllegalArgumentException("approved decision cannot carry a reason");
        } else {
            Objects.requireNonNull(reason, "reason");
        }
    }

    public static Decision approve(UUID passportId, String nationalityId) {
        return new Decision(true, null, List.of(), passportId, nationalityId);
    }

    public static Decision deny(DenialReason reason, String... args) {
        return new Decision(false, reason, List.of(args), null, null);
    }
}
