package io.github.alexpitcher.borderlink.config;

import io.github.alexpitcher.borderlink.core.booth.BoothTimings;
import io.github.alexpitcher.borderlink.core.gate.GateTimings;
import io.github.alexpitcher.borderlink.core.registry.Retention;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Per-world server configuration ({@code <world>/serverconfig/borderlink-server.toml}); Forge also syncs it to
 * clients, which is how terminal language order stays consistent for every player on a server.
 */
public final class BorderLinkConfig {

    public static final ForgeConfigSpec SPEC;
    public static final BorderLinkConfig SERVER;

    static {
        var pair = new ForgeConfigSpec.Builder().configure(BorderLinkConfig::new);
        SERVER = pair.getLeft();
        SPEC = pair.getRight();
    }

    private final ForgeConfigSpec.IntValue admitTimeout, admitDwell, processing, doorTicks, exitDwell, exitTimeout, clearDwell, egressDwell, displayHold;
    private final ForgeConfigSpec.IntValue boothHandover, boothInspect, boothStamp, boothGiveBack;
    private final ForgeConfigSpec.IntValue maxRecords, maxAgeDays, adminLevel;
    private final ForgeConfigSpec.ConfigValue<List<? extends String>> languages;
    private final ForgeConfigSpec.BooleanValue audioEnabled, welcomeEnabled;
    private final ForgeConfigSpec.DoubleValue audioVolume, alarmVolume;
    private final ForgeConfigSpec.BooleanValue alarmEnabled;
    private final ForgeConfigSpec.IntValue alarmSeconds, alarmCooldownSeconds;

    private BorderLinkConfig(ForgeConfigSpec.Builder b) {
        GateTimings d = GateTimings.defaults();
        b.comment("Gate timings, in server ticks (20 ticks = 1 second).").push("gate");
        admitTimeout = b.comment("How long an admitted passenger has to step inside before the entry closes again.").defineInRange("admit_timeout_ticks", d.admitTimeoutTicks(), 20, 6000);
        admitDwell = b.comment("How long the passenger must stand alone inside before the entry closes.").defineInRange("admit_dwell_ticks", d.admitDwellTicks(), 1, 200);
        processing = b.comment("Duration of the identity/eligibility 'checking' phase.").defineInRange("processing_ticks", d.processingTicks(), 1, 1200);
        doorTicks = b.comment("Door open/close animation length. Collision follows the same timing.").defineInRange("door_ticks", d.doorTicks(), 2, 100);
        exitDwell = b.comment("How long the passenger must be seen beyond the exit door to count as crossed.").defineInRange("exit_dwell_ticks", d.exitDwellTicks(), 1, 200);
        exitTimeout = b.comment("How long an approved passenger has to walk out before the exit closes again.").defineInRange("exit_timeout_ticks", d.exitTimeoutTicks(), 20, 6000);
        clearDwell = b.comment("The chamber must be empty this long before a door closes behind a leaver.").defineInRange("clear_dwell_ticks", d.clearDwellTicks(), 1, 200);
        egressDwell = b.comment("An unexpected occupant is rescued (entry opens) after this long.").defineInRange("egress_dwell_ticks", d.egressDwellTicks(), 1, 200);
        displayHold = b.comment("How long a refusal at the reader stays on the display.").defineInRange("display_hold_ticks", d.displayHoldTicks(), 0, 1200);
        b.pop();

        BoothTimings bd = BoothTimings.defaults();
        b.comment("Staffed passport booths (a booth desk beside a chamber-layout reader), in server ticks. The officer's inspection is handover + inspection; the stamp and",
                "return of the passport follow the decision and hold the lane before the barrier lifts, so a whole inspection lasts the sum of the four.").push("booth");
        boothHandover = b.comment("The passenger passes the passport across the counter and the officer takes it.").defineInRange("handover_ticks", bd.handoverTicks(), 4, 400);
        boothInspect = b.comment("How long the officer inspects the document before deciding (the 'inspection duration').").defineInRange("inspection_ticks", bd.inspectTicks(), 1, 1200);
        boothStamp = b.comment("The officer stamps the verdict.").defineInRange("stamp_ticks", bd.stampTicks(), 4, 200);
        boothGiveBack = b.comment("The officer hands the passport back before the barrier lifts (or the passenger is sent back).").defineInRange("give_back_ticks", bd.giveBackTicks(), 4, 200);
        b.pop();

        b.comment("Crossing-history retention. 0 means unlimited for that dimension. Only pseudonymous ids are stored.").push("records");
        maxRecords = b.defineInRange("max_crossing_records", 5000, 0, 1_000_000);
        maxAgeDays = b.comment("In-game days (24000 ticks).").defineInRange("max_crossing_age_days", 0, 0, 36_500);
        b.pop();

        b.comment("Who may use the Country Administration block (countries, territory, gate directions).").push("admin");
        adminLevel = b.comment("Minimum operator permission level (1-4). In single-player the world owner is always an administrator.")
                .defineInRange("permission_level", 2, 1, 4);
        b.pop();

        b.comment("Equipment sounds and the optional national arrival welcome").push("audio");
        audioEnabled = b.comment("Scanner, approval, refusal and door-motor sounds. Gameplay never depends on them.").define("enabled", true);
        audioVolume = b.comment("Volume multiplier for BorderLink equipment sounds (players can also use the Blocks volume slider).").defineInRange("volume", 1.0, 0.0, 1.0);
        welcomeEnabled = b.comment("Show a short national welcome (and chime) to the player who has just been cleared to ENTER a country. Never on departures, refusals or replays.")
                .define("welcome", true);
        b.pop();

        b.comment("Security alarm at a lane that refuses someone else's passport or a revoked (blacklisted) one (#65). Ordinary refusals never raise it.").push("security");
        alarmEnabled = b.comment("Beep and flash the lane's door LEDs red, and offer administrators a Security chat notification. The refusal itself and its ledger record do not depend on this.")
                .define("alarm", true);
        alarmSeconds = b.comment("How long one alarm sounds and flashes.").defineInRange("alarm_seconds", 6, 1, 30);
        alarmCooldownSeconds = b.comment("Minimum time between two alarms on the same lane, counted from the start of the first. A second incident inside it is still recorded, the lane just does not ring again.")
                .defineInRange("alarm_cooldown_seconds", 10, 0, 120);
        alarmVolume = b.comment("Alarm volume multiplier, applied on top of the audio volume above; the audio switch above silences it too (the lights still flash).")
                .defineInRange("alarm_volume", 1.0, 0.0, 1.0);
        b.pop();

        b.comment("Terminal display").push("terminal");
        languages = b.comment("Language codes shown on gate/kiosk displays, first line first. Files: assets/borderlink/lang/<code>.json.")
                .defineListAllowEmpty("languages", List.of("fr_fr", "en_us"), o -> o instanceof String s && s.matches("[a-z]{2}_[a-z]{2}"));
        b.pop();
    }

    private static GateTimings testTimings;

    /** Timings in effect. Values are validated by the spec; the record constructor re-validates. */
    public static GateTimings timings() {
        if (testTimings != null) return testTimings;
        try {
            BorderLinkConfig c = SERVER;
            return new GateTimings(c.admitTimeout.get(), c.admitDwell.get(), c.processing.get(), c.doorTicks.get(),
                    c.exitDwell.get(), c.exitTimeout.get(), c.clearDwell.get(), c.egressDwell.get(), c.displayHold.get());
        } catch (IllegalStateException notLoadedYet) {
            return GateTimings.defaults(); // config not loaded (very early tick / headless harness)
        }
    }

    /** The staffed-booth timings in effect. */
    public static BoothTimings boothTimings() {
        if (testBooth != null) return testBooth;
        try {
            BorderLinkConfig c = SERVER;
            return new BoothTimings(c.boothHandover.get(), c.boothInspect.get(), c.boothStamp.get(), c.boothGiveBack.get());
        } catch (IllegalStateException notLoadedYet) {
            return BoothTimings.defaults();
        }
    }

    /** The lane timings of a staffed booth: the configured gate timings with the booth's processing and release delay. */
    public static GateTimings staffedTimings() { return boothTimings().applyTo(timings()); }

    public static Retention retention() {
        try {
            long ageTicks = (long) SERVER.maxAgeDays.get() * io.github.alexpitcher.borderlink.core.TimeUnits.TICKS_PER_DAY;
            return new Retention(SERVER.maxRecords.get(), ageTicks);
        } catch (IllegalStateException notLoadedYet) {
            return new Retention(5000, 0);
        }
    }

    public static boolean audioEnabled() { try { return SERVER.audioEnabled.get(); } catch (IllegalStateException e) { return true; } }

    public static float audioVolume() { try { return SERVER.audioVolume.get().floatValue(); } catch (IllegalStateException e) { return 1.0F; } }

    public static boolean securityAlarmEnabled() { try { return SERVER.alarmEnabled.get(); } catch (IllegalStateException e) { return true; } }

    public static long securityAlarmTicks() { try { return SERVER.alarmSeconds.get() * 20L; } catch (IllegalStateException e) { return 120; } }

    public static long securityAlarmCooldownTicks() { try { return SERVER.alarmCooldownSeconds.get() * 20L; } catch (IllegalStateException e) { return 200; } }

    public static float securityAlarmVolume() { try { return SERVER.alarmVolume.get().floatValue(); } catch (IllegalStateException e) { return 1.0F; } }

    public static boolean welcomeEnabled() { try { return SERVER.welcomeEnabled.get(); } catch (IllegalStateException e) { return true; } }

    public static int adminPermissionLevel() {
        try {
            return SERVER.adminLevel.get();
        } catch (IllegalStateException notLoadedYet) {
            return 2;
        }
    }

    public static List<String> terminalLanguages() {
        List<String> l = new java.util.ArrayList<>();
        try {
            for (Object o : SERVER.languages.get()) l.add((String) o);
        } catch (IllegalStateException notLoadedYet) {
            l.addAll(List.of("fr_fr", "en_us"));
        }
        return l.isEmpty() ? List.of("en_us") : l;
    }

    private static BoothTimings testBooth;

    /** Test hook: short booth timings. Pass null to restore config values. */
    public static void overrideBoothTimingsForTests(BoothTimings t) { testBooth = t; }

    /** Test hook (GameTests run with short timings). Pass null to restore config values. */
    public static void overrideTimingsForTests(GateTimings t) { testTimings = t; }
}
