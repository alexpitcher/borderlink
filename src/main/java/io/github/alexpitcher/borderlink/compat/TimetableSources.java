package io.github.alexpitcher.borderlink.compat;

import io.github.alexpitcher.borderlink.Init;
import java.util.Optional;
import net.minecraftforge.fml.ModList;

/** Finds the timetable source, if any. Never names an MTR class: the MTR implementation is only loaded after these checks pass (see {@link TransitSources}). */
public final class TimetableSources {

    private static Optional<TimetableSource> cached;

    private TimetableSources() {}

    public static synchronized Optional<TimetableSource> get() {
        if (cached != null) return cached;
        cached = probe();
        return cached;
    }

    private static Optional<TimetableSource> probe() {
        var mod = ModList.get().getModContainerById(TransitSources.MTR_ID);
        if (mod.isEmpty()) return Optional.empty();
        String version = mod.get().getModInfo().getVersion().toString();
        if (TransitSources.parseMajor(version) != TransitSources.MTR_MAJOR) return Optional.empty();
        try {
            return Optional.of(io.github.alexpitcher.borderlink.compat.mtr.MtrTimetable.create());
        } catch (Throwable t) {
            Init.LOGGER.warn("Minecraft Transit Railway {} is installed but its timetable could not be read; the timetable section is off", version, t);
            return Optional.empty();
        }
    }
}
