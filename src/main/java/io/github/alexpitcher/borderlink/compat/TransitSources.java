package io.github.alexpitcher.borderlink.compat;

import io.github.alexpitcher.borderlink.Init;
import java.util.Optional;
import net.minecraftforge.fml.ModList;

/**
 * Finds the railway data source for this installation, if any. This class never names an MTR class: the MTR reader is
 * constructed through a separate class that is only loaded after the checks here pass, so a game without MTR (or with a
 * version this was not built against) runs the standalone map without a trace of the integration.
 */
public final class TransitSources {

    /** The MTR major version this integration was written and tested against (4.0.5 on 1.20.1). */
    public static final String MTR_ID = "mtr";
    public static final int MTR_MAJOR = 4;

    public enum State { ABSENT, READY, UNSUPPORTED_VERSION, FAILED }

    public record Result(State state, String detail, Optional<TransitSource> source) {
        public boolean ready() { return state == State.READY; }
    }

    private static Result cached;

    private TransitSources() {}

    public static synchronized Result detect() {
        if (cached != null) return cached;
        cached = probe();
        return cached;
    }

    private static Result probe() {
        var mod = ModList.get().getModContainerById(MTR_ID);
        if (mod.isEmpty()) return new Result(State.ABSENT, "", Optional.empty());
        String version = mod.get().getModInfo().getVersion().toString();
        int major = parseMajor(version);
        if (major != MTR_MAJOR) {
            Init.LOGGER.warn("Minecraft Transit Railway {} is installed but BorderLink's map integration targets {}.x; railway layers are off", version, MTR_MAJOR);
            return new Result(State.UNSUPPORTED_VERSION, version, Optional.empty());
        }
        try {
            TransitSource s = io.github.alexpitcher.borderlink.compat.mtr.MtrReader.create(version);
            return new Result(State.READY, version, Optional.of(s));
        } catch (Throwable t) {       // a LinkageError from a changed MTR is as real as a thrown exception
            Init.LOGGER.warn("Minecraft Transit Railway {} is installed but its map data could not be used; railway layers are off", version, t);
            return new Result(State.FAILED, version, Optional.empty());
        }
    }

    public static int parseMajor(String version) {
        int end = 0;
        while (end < version.length() && Character.isDigit(version.charAt(end))) end++;
        if (end == 0) return -1;
        try { return Integer.parseInt(version.substring(0, end)); } catch (NumberFormatException e) { return -1; }
    }
}
