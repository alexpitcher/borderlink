package io.github.alexpitcher.borderlink.api.event;

import io.github.alexpitcher.borderlink.core.border.BorderEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the Forge bus (server side only) once for every border event the ledger has <b>newly accepted</b> and durably recorded.
 *
 * <p>This is the integration point for anything that wants to follow border events live (for example the operations centre, #78): it fires after the
 * ledger has accepted the event and flushed it, exactly once per event (a retry, replay or recovered attempt the ledger rejects posts nothing), and it is
 * independent of chat notification subscriptions, of any physical output switch, cooldown or chunk loading, and of whether a gate entity is loaded.
 *
 * <p>The event is the same immutable {@link BorderEvent} the ledger stores, so a listener has the stable event id, attempt/transaction id, authority
 * country, checkpoint, equipment id, timestamp and reason. It carries <b>passenger and document details</b>: a listener must apply the live
 * {@code Authorization.actor}/{@code Scope} check of whoever it shows the event to, and must never put those details in a public packet. To classify an
 * event as a security incident use {@link io.github.alexpitcher.borderlink.core.security.SecurityAlarm#incidentKind(BorderEvent)}: there is no second set of rules.
 * Listeners run on the server thread inside the recorder, so they must be quick and must not throw (an exception is logged and swallowed).
 */
public final class BorderEventRecordedEvent extends Event {

    private final MinecraftServer server;
    private final BorderEvent event;

    public BorderEventRecordedEvent(MinecraftServer server, BorderEvent event) {
        this.server = server;
        this.event = event;
    }

    public MinecraftServer server() { return server; }

    public BorderEvent event() { return event; }
}
