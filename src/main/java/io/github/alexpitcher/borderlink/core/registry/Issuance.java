package io.github.alexpitcher.borderlink.core.registry;

import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.PassportRecord;

import java.util.Optional;
import java.util.UUID;

/** Self-service issuance rules, shared by kiosks and admin commands. */
public final class Issuance {

    public enum Outcome { ISSUED, REPLACED, ALREADY_HOLDS, DISABLED, REVOKED }

    public record Result(Outcome outcome, PassportRecord passport) {}

    private Issuance() {}

    /**
     * @param replaceLost if true and the holder already has an active passport for this country, supersede it
     *                    (the old one becomes permanently invalid) instead of refusing.
     */
    public static Result selfService(PassportRegistry registry, Country country, UUID holderId, String holderName,
                                     long nowTick, UUID newId, boolean replaceLost) {
        if (!country.selfServiceIssuance()) return new Result(Outcome.DISABLED, null);
        // A revoked passport cannot be got around by asking again: only an administrator reinstates (Issuance.admin).
        if (Documents.revocationBlocks(registry, holderId, country.id())) return new Result(Outcome.REVOKED, null);
        Optional<PassportRecord> existing = registry.activeFor(holderId, country.id());
        if (existing.isPresent() && !replaceLost) return new Result(Outcome.ALREADY_HOLDS, existing.get());
        if (existing.isPresent()) {
            return registry.replace(newId, holderId, holderName, country, nowTick)
                    .map(r -> new Result(Outcome.REPLACED, r))
                    .orElseGet(() -> new Result(Outcome.ALREADY_HOLDS, existing.get()));
        }
        return registry.issue(newId, holderId, holderName, country, nowTick)
                .map(r -> new Result(Outcome.ISSUED, r))
                .orElseGet(() -> new Result(Outcome.ALREADY_HOLDS, null));
    }

    /** Administrative issuance ignores the self-service switch (an operator is explicitly acting). */
    public static Result admin(PassportRegistry registry, Country country, UUID holderId, String holderName,
                               long nowTick, UUID newId) {
        Optional<PassportRecord> existing = registry.activeFor(holderId, country.id());
        Optional<PassportRecord> out = existing.isPresent()
                ? registry.replace(newId, holderId, holderName, country, nowTick)
                : registry.issue(newId, holderId, holderName, country, nowTick);
        return out.map(r -> new Result(existing.isPresent() ? Outcome.REPLACED : Outcome.ISSUED, r))
                .orElseGet(() -> new Result(Outcome.ALREADY_HOLDS, existing.orElse(null)));
    }
}
