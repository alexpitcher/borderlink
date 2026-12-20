package io.github.alexpitcher.borderlink.api.event;

import net.minecraft.server.MinecraftServer;
import net.minecraftforge.eventbus.api.Event;

/**
 * Posted on the Forge bus (server side, server thread) once for each change to a country, a border region or a country's administrators, however it
 * was made (dashboard, command, import, deletion) (#231). Subscribe once and filter on {@link #kind()}.
 *
 * <p>It is posted after the change is applied, so {@code BorderLinkApi.of(server)} already shows the new state; for {@link Kind#COUNTRY_DELETED} the
 * country is gone. A change that moves a region from one country to another posts {@link Kind#BORDER_REMOVED} for the old country and
 * {@link Kind#BORDER_ADDED} for the new one. Deleting a country also posts {@link Kind#BORDER_REMOVED} for each of its regions and
 * {@link Kind#ADMINS_CHANGED} if it had administrators. Listeners must be quick and must not throw (an exception is logged and swallowed). The event
 * carries no player data; look the state up through the API.
 */
public final class BorderLinkChangedEvent extends Event {

    public enum Kind {
        COUNTRY_CREATED, COUNTRY_UPDATED, COUNTRY_DELETED,
        BORDER_ADDED, BORDER_CHANGED, BORDER_REMOVED,
        ADMINS_CHANGED,
        /** A gate started, stopped or changed what it checks (placed, removed, re-directed, closed or reopened) (#233). */
        CONTROL_POINT_ADDED, CONTROL_POINT_CHANGED, CONTROL_POINT_REMOVED,
        /** An advisory ({@code ApiAdvisory}) began or ended (#229); {@link #controlPointId()} holds the advisory id. */
        ADVISORY_STARTED, ADVISORY_ENDED,
        /** A country's approval of an international service changed state (ADR 0016, #234); {@link #serviceId()} names the service. */
        APPROVAL_REQUESTED, APPROVAL_APPROVED, APPROVAL_DENIED, APPROVAL_WITHDRAWN,
        /** A country's record for a service was deleted (the service was forgotten, an administrator cleared it, or the country was deleted): drop anything cached for it. */
        APPROVAL_REMOVED
    }

    private final MinecraftServer server;
    private final Kind kind;
    private final String countryId;
    private final String regionId;
    private final String controlPointId;
    private final String serviceId;

    public BorderLinkChangedEvent(MinecraftServer server, Kind kind, String countryId, String regionId) {
        this(server, kind, countryId, regionId, "");
    }

    public BorderLinkChangedEvent(MinecraftServer server, Kind kind, String countryId, String regionId, String controlPointId) {
        this(server, kind, countryId, regionId, controlPointId, "");
    }

    public BorderLinkChangedEvent(MinecraftServer server, Kind kind, String countryId, String regionId, String controlPointId, String serviceId) {
        this.serviceId = serviceId;
        this.controlPointId = controlPointId;
        this.server = server;
        this.kind = kind;
        this.countryId = countryId;
        this.regionId = regionId;
    }

    public MinecraftServer server() { return server; }

    public Kind kind() { return kind; }

    /** The affected service id for the {@code APPROVAL_*} kinds, otherwise {@code ""}. */
    public String serviceId() { return serviceId; }

    /** The affected control point's {@code ApiControlPoint.id()} for the {@code CONTROL_POINT_*} kinds, otherwise {@code ""}. */
    public String controlPointId() { return controlPointId; }

    /** The affected country; for a control point, the country whose authority runs it. */
    public String countryId() { return countryId; }

    /** The affected region for the {@code BORDER_*} kinds, otherwise {@code ""}. */
    public String regionId() { return regionId; }
}
