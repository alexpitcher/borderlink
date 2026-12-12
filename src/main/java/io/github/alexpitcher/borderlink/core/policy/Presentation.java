package io.github.alexpitcher.borderlink.core.policy;

import java.util.UUID;

/**
 * What a traveller presents at a checkpoint. {@code claimedPassportId} comes from the item the server found
 * on the player; it is a <em>claim</em> and is never trusted without the registry record.
 */
public record Presentation(UUID presenterId, UUID claimedPassportId, String checkpointId) {}
