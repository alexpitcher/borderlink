/**
 * BorderLink's public, versioned, read-only API for other mods (#230, #232).
 *
 * <p>Compile against this package and {@link io.github.alexpitcher.borderlink.api.event} only; everything else in the mod is internal and may change in
 * any release. The entry point is {@link io.github.alexpitcher.borderlink.api.BorderLinkApi}. Its signatures use only JDK types, Minecraft's
 * {@code MinecraftServer}/{@code ServerPlayer} and the records in this package (a unit test enforces that), so a consumer never needs a BorderLink
 * internal class on its compile classpath. See {@code docs/guides/integration-api.md} for the contract and the version policy.
 */
package io.github.alexpitcher.borderlink.api;
