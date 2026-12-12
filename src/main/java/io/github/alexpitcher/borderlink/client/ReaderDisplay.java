package io.github.alexpitcher.borderlink.client;

import io.github.alexpitcher.borderlink.core.gate.GatePhase;

/**
 * Maps the controller's synced status to what the reader screen shows: icon cell, accent colour, status-lamp colour
 * and the concise display string key. Pure (no Minecraft types) so it is unit-testable and shared by every renderer.
 */
public final class ReaderDisplay {

    private ReaderDisplay() {}

    /** Icon cells in {@code textures/screen/icons.png} (4 columns), in the order the authoring script draws them. */
    public static final int CONTACTLESS = 0, ARROW_UP = 1, CHECK = 2, CROSS = 3, WARNING = 4, HOURGLASS = 5, CAMERA = 6,
            PERSON = 7, ARROW_BACK = 8, BAN = 9, EXCLAIM = 10, PASSPORT = 11;

    public static final int CYAN = 0x4FC3DC, GREEN = 0x46EB78, RED = 0xFF5A52, AMBER = 0xFFBE32;

    /** @param displayKey lang key of the concise text; @param lamp ARGB status-lamp colour. */
    public record View(String displayKey, int icon, int accent, int lamp, boolean denial) {}

    public static View classify(String statusKey, String phase) {
        if (statusKey.startsWith("borderlink.denial.")) {
            return new View("borderlink.display.denial." + statusKey.substring("borderlink.denial.".length()), CROSS, RED, 0xFF000000 | RED, true);
        }
        String name = statusKey.startsWith("borderlink.status.") ? statusKey.substring("borderlink.status.".length()) : statusKey;
        String key = "borderlink.display." + name;
        if (GatePhase.OUT_OF_SERVICE.name().equals(phase) || name.equals("out_of_service")) return new View(key, BAN, AMBER, 0xFF000000 | RED, false);
        return switch (name) {
            case "ready" -> new View(key, CONTACTLESS, CYAN, 0xFF000000 | CYAN, false);
            case "please_enter" -> new View(key, ARROW_UP, GREEN, 0xFF000000 | GREEN, false);
            case "approved", "crossed" -> new View(key, CHECK, GREEN, 0xFF000000 | GREEN, false);
            case "checking" -> new View(key, CAMERA, CYAN, 0xFF000000 | AMBER, false);
            case "closing", "timed_out" -> new View(key, HOURGLASS, AMBER, 0xFF000000 | AMBER, false);
            case "one_at_a_time", "busy" -> new View(key, PERSON, AMBER, 0xFF000000 | AMBER, false);
            case "return_to_entrance", "please_exit_entrance" -> new View(key, ARROW_BACK, AMBER, 0xFF000000 | AMBER, false);
            case "interrupted" -> new View(key, WARNING, AMBER, 0xFF000000 | AMBER, false);
            case "emergency" -> new View(key, EXCLAIM, RED, 0xFF000000 | RED, false);
            default -> new View(key, PASSPORT, CYAN, 0xFF000000 | CYAN, false);
        };
    }
}
