package io.github.alexpitcher.borderlink.api;

/**
 * A border control point: a gate that checks travellers crossing from one country into another (#233). A control point belongs to a <b>pair of
 * countries</b> (the direction it checks) and has a position; the country whose authority runs it is named separately because a foreign authority may
 * operate a gate on another country's soil.
 *
 * @param id                   the gate's stable equipment id (a UUID, as text)
 * @param dimension            dimension id such as {@code minecraft:overworld}
 * @param x                    block position of the gate
 * @param y                    block position of the gate
 * @param z                    block position of the gate
 * @param locationCountryId    the country whose territory the gate stands in
 * @param originCountryId      the country travellers come from
 * @param destinationCountryId the country they are going to; empty for a departure to any country
 * @param authorityCountryId   the country whose border authority runs it (the origin or the destination)
 * @param active               true when the gate is set up as a crossing and its operator has not closed it or put it into maintenance. It does
 *                             not follow a gate's opening schedule and says nothing about whether the gate's chunk is loaded.
 */
public record ApiControlPoint(String id, String dimension, int x, int y, int z, String locationCountryId, String originCountryId,
                              String destinationCountryId, String authorityCountryId, boolean active) {}
