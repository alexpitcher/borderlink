package io.github.alexpitcher.borderlink.core.gate;

import io.github.alexpitcher.borderlink.core.policy.Decision;
import io.github.alexpitcher.borderlink.core.policy.Stage;

import java.util.UUID;

/** Supplies policy decisions using live registry/definitions/clock. Always evaluated by the server. */
@FunctionalInterface
public interface DecisionProvider {
    Decision decide(UUID playerId, UUID passportId, Stage stage);
}
