package io.github.alexpitcher.borderlink.api;

import java.util.List;

/**
 * A current border advisory for a crossing (#229): something a station board or announcement may tell passengers. Read-only and public: it never
 * names a person or a document.
 *
 * @param id                   stable while the advisory lasts: {@code <controlPointId>:<kind>}
 * @param kind                 what it is; see {@link Kind}
 * @param controlPointId       the {@link ApiControlPoint#id()} it concerns
 * @param authorityCountryId   the country whose border authority runs that crossing
 * @param originCountryId      the country travellers come from
 * @param destinationCountryId the country they are going to
 * @param messageKey           translation key of a short sentence (BorderLink's lang files carry it; a consumer may use its own text for the kind)
 * @param messageArgs          the {@code %s} arguments of that sentence: the origin country's display name, then the destination's
 * @param startedMillisUtc     when it began, in epoch milliseconds
 */
public record ApiAdvisory(String id, Kind kind, String controlPointId, String authorityCountryId, String originCountryId, String destinationCountryId,
                          String messageKey, List<String> messageArgs, long startedMillisUtc) {

    public enum Kind {
        /** The crossing is closed by its operator. */
        CROSSING_CLOSED,
        /** The crossing is out of service for maintenance. */
        CROSSING_MAINTENANCE
    }

    public ApiAdvisory { messageArgs = List.copyOf(messageArgs); }
}
