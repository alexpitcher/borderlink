package io.github.alexpitcher.borderlink.core.announce;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnnouncementPackActivationTest {

    @Test
    void seedsBothBorderLinkAndCwpPacksOnceAndPreservesSubsequentUserOptOut(@TempDir Path tmp) throws IOException {
        Path rpDir = Files.createDirectories(tmp.resolve("resourcepacks"));
        Files.writeString(rpDir.resolve("borderlink-announcements-0.1.0.zip"), "stub", StandardCharsets.UTF_8);
        Files.writeString(rpDir.resolve(AnnouncementPackActivation.CWP_PACK_FILENAME), "stub", StandardCharsets.UTF_8);

        Path options = tmp.resolve("options.txt");
        Files.writeString(options, "soundCategory_master:1.0\nresourcePacks:[\"vanilla\",\"mod_resources\"]\n", StandardCharsets.UTF_8);
        Path state = tmp.resolve("config").resolve("borderlink-announcements-packs.json");

        List<String> targets = AnnouncementPackActivation.discoverTargetEntries(rpDir, false);
        assertEquals(List.of(
                "file/borderlink-announcements-0.1.0.zip",
                "file/CWP Extension - Announcements.zip"), targets);

        assertTrue(AnnouncementPackActivation.applyOnce(options, state, targets));
        String updated = Files.readString(options, StandardCharsets.UTF_8);
        assertTrue(updated.contains("\"file/borderlink-announcements-0.1.0.zip\""));
        assertTrue(updated.contains("\"file/CWP Extension - Announcements.zip\""));

        // Player disables CWP pack manually; subsequent launch must NOT re-force it.
        Files.writeString(options, "soundCategory_master:1.0\nresourcePacks:[\"vanilla\",\"mod_resources\",\"file/borderlink-announcements-0.1.0.zip\"]\n", StandardCharsets.UTF_8);
        assertFalse(AnnouncementPackActivation.applyOnce(options, state, targets));
        String afterOptOut = Files.readString(options, StandardCharsets.UTF_8);
        assertFalse(afterOptOut.contains("CWP Extension - Announcements.zip"));

        // Upgrading to borderlink-announcements-0.2.0.zip seeds only the new versioned zip.
        Files.writeString(rpDir.resolve("borderlink-announcements-0.2.0.zip"), "stub", StandardCharsets.UTF_8);
        List<String> upgradedTargets = AnnouncementPackActivation.discoverTargetEntries(rpDir, false);
        assertTrue(AnnouncementPackActivation.applyOnce(options, state, upgradedTargets));
        String afterUpgrade = Files.readString(options, StandardCharsets.UTF_8);
        assertTrue(afterUpgrade.contains("\"file/borderlink-announcements-0.2.0.zip\""));
        assertFalse(afterUpgrade.contains("CWP Extension - Announcements.zip"));
    }

    @Test
    void committedPackHasAllTwentyEightEventsSixJcmPresetsAndNoDoubleWelcomeOnArrivals() throws IOException {
        Path repoRoot = Path.of("").toAbsolutePath();
        Path packRoot = repoRoot.resolve("resourcepacks").resolve("borderlink-announcements");
        JsonObject sounds = JsonParser.parseString(Files.readString(
                packRoot.resolve("assets/borderlink_announce/sounds.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(28, sounds.size(), "7 national chimes + 21 spoken EN/FR/DE announcements");

        for (String lang : List.of("en", "fr", "de")) {
            for (String cue : List.of(
                    "departure_passport_control", "arrival_passport_control", "platform_safety",
                    "welcome", "international_service", "service_delayed", "platform_changed")) {
                String ev = "voice." + lang + "." + cue;
                assertTrue(sounds.has(ev), "missing sound event " + ev);
                Path ogg = packRoot.resolve("assets/borderlink_announce/sounds/voice/" + lang + "/" + cue + ".ogg");
                assertTrue(Files.isRegularFile(ogg) && Files.size(ogg) > 4096, "missing or empty ogg " + ogg);
            }
        }

        JsonObject jcm = JsonParser.parseString(Files.readString(
                packRoot.resolve("assets/jsblock/joban_custom_resources.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals(6, jcm.getAsJsonArray("pids_images").size(), "expected 6 JCM station PA presets");

        String paJs = Files.readString(packRoot.resolve("assets/borderlink_announce/scripts/pa.js"), StandardCharsets.UTF_8);
        assertTrue(paJs.contains("arrival_passport_control"));
        assertFalse(paJs.contains("\"welcome\""), "station PA script must never auto-play welcome on border platforms");
    }
}
