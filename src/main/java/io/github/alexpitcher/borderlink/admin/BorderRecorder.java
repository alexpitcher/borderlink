package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.BorderLinkServices;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.border.BmsState;
import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import io.github.alexpitcher.borderlink.core.border.BorderLedger;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.model.Checkpoint;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * Writes border events. The only place that turns "the gate says X happened" into a durable, snapshot-style
 * {@link BorderEvent} with a real UTC time, and the only place that tells administrators about it.
 */
public final class BorderRecorder {

    private BorderRecorder() {}

    /**
     * What is known about an attempt when it starts. Kept (and persisted by the gate) until the attempt ends, so that an attempt
     * interrupted by a restart is still recorded against the checkpoint and person it was really about.
     */
    public record Meta(String checkpointId, String checkpointName, String fromCountryId, String toCountryId, String authorityCountryId,
                       Clearance clearance, String playerName, String passportSerial, String passportCountryId, UUID passportId, UUID equipmentId) {}

    /** What a transaction was about, captured when it was accepted. {@code equipmentId} is the gate that accepted it. */
    public static Optional<Meta> metaFor(BorderLinkData data, UUID equipmentId, String checkpointId, UUID passportId, String playerName) {
        Checkpoint cp = data.definitions().checkpoint(checkpointId).orElse(null);
        if (cp == null) return Optional.empty();
        var p = passportId == null ? Optional.<io.github.alexpitcher.borderlink.core.model.PassportRecord>empty() : data.passports().get(passportId);
        return Optional.of(new Meta(cp.id(), cp.displayName(), cp.fromCountryId(), cp.anyDestination() ? "" : cp.toCountryId(), cp.authorityCountryId(), cp.clearance(),
                playerName, p.map(r -> r.serial()).orElse(""), p.map(r -> r.countryId()).orElse(""), passportId, equipmentId));
    }

    public static BorderEvent build(Meta m, UUID txId, UUID playerId, UUID passportId, UUID equipmentId, Outcome outcome, String reason, long nowMillis) {
        String journey = BorderLinkServices.journeys().journeyFor(playerId, m.clearance(), m.checkpointId());
        return new BorderEvent(UUID.randomUUID(), txId, journey, m.clearance(), outcome, reason, playerId, m.playerName(), passportId,
                m.passportSerial(), m.passportCountryId(), m.authorityCountryId(), m.checkpointId(), m.checkpointName(), equipmentId,
                m.fromCountryId(), m.toCountryId(), nowMillis, false);
    }

    /**
     * A completed crossing, committed to both stores before anything is saved: the authoritative ledger first, then the
     * compatibility log. The caller flushes once afterwards, so a crash leaves either both or neither on disk, and a later
     * interrupted/recovered attempt for the same transaction is ignored by the ledger's transaction-id check.
     * @return true if the crossing was new
     */
    public static boolean commitCleared(BorderLinkData data, io.github.alexpitcher.borderlink.core.model.CrossingRecord crossing,
                                        io.github.alexpitcher.borderlink.core.registry.Retention crossingRetention, BorderEvent cleared) {
        boolean fresh = data.ledger().add(cleared, retention(), cleared.epochMillisUtc());
        if (crossing != null) data.crossings().add(crossing, crossingRetention);
        // The authorization an admitted entry relied on is used up HERE, in the same in-memory step as the ledger entry and
        // covered by the caller's single flush: there is no moment at which the entry is saved but its authorization is not
        // (and a crash before the flush loses both, so the traveller simply walks through again). Only a new ledger entry
        // consumes, and consuming is idempotent per transaction, so repeats and replays cannot use a second entry.
        if (fresh && cleared.clearance() == Clearance.ENTRY && cleared.outcome() == Outcome.CLEARED && cleared.authorizationId() != null && cleared.txId() != null) {
            data.immigration().authorizations().consume(cleared.authorizationId(), cleared.txId());
        }
        return fresh;
    }

    public static BorderLedger.Retention retention() {
        var r = BorderLinkConfig.retention();
        return new BorderLedger.Retention(r.maxRecords(), r.maxAgeTicks() * 50L);
    }

    /** Record durably (idempotent) and notify. @return false if the attempt was already recorded. */
    public static boolean record(MinecraftServer server, BorderEvent e) {
        BorderLinkData data = BorderLinkData.get(server);
        if (!data.ledger().add(e, retention(), e.epochMillisUtc())) return false;
        BorderLinkData.flush(server);
        notifyAdmins(server, data, e);
        // Only a newly accepted event gets here, after the durable record: the single, deduplicated source for every consumer (local equipment, #78).
        try {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new io.github.alexpitcher.borderlink.api.event.BorderEventRecordedEvent(server, e));
        } catch (RuntimeException ex) {
            io.github.alexpitcher.borderlink.Init.LOGGER.error("[BorderLink] a listener of BorderEventRecordedEvent failed for event {}", e.id(), ex);
        }
        return true;
    }

    static BmsState.NotifyKind kindOf(Outcome o) {
        return switch (o) {
            case REFUSED -> BmsState.NotifyKind.REFUSAL;
            case INTERRUPTED -> BmsState.NotifyKind.INTERRUPTED;
            case ABANDONED -> BmsState.NotifyKind.ABANDONED;
            case CLEARED -> null;
        };
    }

    private static void notifyAdmins(MinecraftServer server, BorderLinkData data, BorderEvent e) {
        BmsState.NotifyKind kind = kindOf(e.outcome());
        if (kind == null) return;
        var security = e.outcome() == Outcome.REFUSED ? SecurityAlarm.classify(e.reason()) : java.util.Optional.<SecurityAlarm.Kind>empty();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            var subscribed = data.bms().notificationsOf(p.getUUID());
            boolean sec = security.isPresent() && subscribed.contains(BmsState.NotifyKind.SECURITY);
            if (!sec && !subscribed.contains(kind)) continue;
            var actor = Authorization.actor(p);
            if (!Scope.of(actor.authorized(), actor.countries()).allows(e)) continue;   // someone who lost their role stops hearing about it
            if (sec) {   // one message per incident: the security wording replaces the plain refusal one
                p.sendSystemMessage(Component.translatable("borderlink.bms.notify.security", e.checkpointName().isEmpty() ? e.checkpointId() : e.checkpointName(),
                        Component.translatable(security.get().translationKey()), e.playerName().isEmpty() ? "?" : e.playerName()));
                continue;
            }
            p.sendSystemMessage(Component.translatable("borderlink.bms.notify." + kind.name().toLowerCase(java.util.Locale.ROOT),
                    e.playerName().isEmpty() ? "?" : e.playerName(), e.checkpointName().isEmpty() ? e.checkpointId() : e.checkpointName(),
                    Component.translatable("borderlink.bms.reason." + (e.reason().isEmpty() ? "none" : e.reason()))));
        }
    }

    /** A gate was closed, reopened or put into maintenance by an administrator. */
    public static void notifyGateState(MinecraftServer server, BorderLinkData data, String gateName, BmsState.Ops state, String byName, String authorityCountryId) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!data.bms().notificationsOf(p.getUUID()).contains(BmsState.NotifyKind.GATE_STATE)) continue;
            if (!Authorization.actor(p).canAdminister(authorityCountryId)) continue;
            p.sendSystemMessage(Component.translatable("borderlink.bms.notify.gate_state", gateName,
                    Component.translatable("borderlink.bms.ops." + state.name().toLowerCase(java.util.Locale.ROOT)), byName));
        }
    }
}
