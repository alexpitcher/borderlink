package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.admin.TerritoryService.Actor;
import io.github.alexpitcher.borderlink.core.service.ServiceApprovals;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;

import java.util.Collection;
import java.util.List;

/**
 * Who may do what with international service approvals (ADR 0016, #234). Another mod may <b>request</b>; only an administrator of a country, or a global
 * administrator, may answer for that country. Server-authoritative: the actor comes from the live player, never from a packet.
 */
public final class ServiceApprovalService {

    public enum Failure { UNAUTHORIZED, UNKNOWN_COUNTRY, BAD_SERVICE, NOT_FOUND, BAD_TRANSITION, FULL }

    public record Result(Failure failure, String detail) {
        public boolean ok() { return failure == null; }
        static Result success() { return new Result(null, ""); }
        static Result fail(Failure f, String d) { return new Result(f, d); }
    }

    private ServiceApprovalService() {}

    /** Ask each country to approve a service. Unknown countries and duplicate requests are ignored; returns how many records were created or reopened. */
    public static int request(BorderLinkData data, String serviceId, Collection<String> countryIds, String requestedBy, long nowMillisUtc) {
        List<String> known = countryIds.stream().filter(c -> data.definitions().country(c).isPresent()).distinct().toList();
        return data.approvals().request(serviceId, known, requestedBy == null ? "" : requestedBy, nowMillisUtc);
    }

    public static Result decide(BorderLinkData data, Actor actor, String serviceId, String countryId, ServiceApprovals.State to, String reason, long nowMillisUtc) {
        if (!actor.canAdminister(countryId)) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        if (data.definitions().country(countryId).isEmpty()) return Result.fail(Failure.UNKNOWN_COUNTRY, countryId);
        if (!ServiceApprovals.validServiceId(serviceId)) return Result.fail(Failure.BAD_SERVICE, String.valueOf(serviceId));
        return switch (data.approvals().decide(serviceId, countryId, to, actor.name(), nowMillisUtc, reason)) {
            case OK, UNCHANGED -> Result.success();
            case NOT_FOUND -> Result.fail(Failure.NOT_FOUND, serviceId + "/" + countryId);
            case BAD_TRANSITION -> Result.fail(Failure.BAD_TRANSITION, to.name());
            case FULL -> Result.fail(Failure.FULL, serviceId);
            case BAD_ID -> Result.fail(Failure.BAD_SERVICE, serviceId);
        };
    }

    /** Forget a service's approvals. Global administrators only: it removes every country's answer. */
    public static Result clear(BorderLinkData data, Actor actor, String serviceId) {
        if (!actor.authorized()) return Result.fail(Failure.UNAUTHORIZED, actor.name());
        return data.approvals().clear(serviceId) > 0 ? Result.success() : Result.fail(Failure.NOT_FOUND, serviceId);
    }
}
