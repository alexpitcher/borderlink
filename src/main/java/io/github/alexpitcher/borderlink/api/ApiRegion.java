package io.github.alexpitcher.borderlink.api;

/**
 * One rectangle of a country's territory. Bounds are block columns and <b>inclusive</b> on every side, so a 1x1 region has
 * {@code minX == maxX} and {@code minZ == maxZ}. Regions of one country may touch or overlap; regions of different countries never overlap.
 *
 * @param id        stable region id, never reused within a world
 * @param countryId owning country
 * @param dimension dimension id such as {@code minecraft:overworld}; a region never applies in another dimension
 */
public record ApiRegion(String id, String countryId, String dimension, int minX, int minZ, int maxX, int maxZ) {}
