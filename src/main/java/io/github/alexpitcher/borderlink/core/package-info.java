/**
 * BorderLink domain core.
 *
 * <p>Nothing under {@code io.github.alexpitcher.borderlink.core} may import
 * {@code net.minecraft.*}, {@code net.minecraftforge.*} or {@code com.mojang.*}. This is enforced by
 * {@code CoreIsolationTest}. The point is that policy, passport and gate-state logic can be tested
 * exhaustively and deterministically on a plain JVM, and later reused by optional integrations
 * without dragging the game into them. See docs/adr/0002-layered-architecture.md.
 */
package io.github.alexpitcher.borderlink.core;
