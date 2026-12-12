package io.github.alexpitcher.borderlink.compat;

import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;

/**
 * Something that can describe a railway network on the client for the dashboard map. The only implementation today reads
 * Minecraft Transit Railway; this interface is all the map knows, so BorderLink never needs MTR on its class path to run.
 */
public interface TransitSource {

    /** A stable name for the map's layer list ("Minecraft Transit Railway 4.0.5"). */
    String label();

    /**
     * The network as of now, or the previous one if nothing changed. Called from the client thread, never faster than a few
     * times a second; implementations do their own change detection and must not throw.
     */
    TransitMap read(String dimension);
}
