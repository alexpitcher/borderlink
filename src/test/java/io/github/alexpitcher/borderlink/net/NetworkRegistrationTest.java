package io.github.alexpitcher.borderlink.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Guards the message registry: ids are unique, none is ever reused or renumbered (a client of another version would decode the wrong
 * type), and the channel protocol version changes whenever the set of messages does. Reads the source so it needs no Minecraft runtime.
 */
class NetworkRegistrationTest {

    private static final Path SRC = Path.of("src/main/java/io/github/alexpitcher/borderlink/net/BorderLinkNet.java");

    /** The registered ids, in file order, with their message classes. Update BOTH lists and PROTOCOL when a message is added. */
    private static final List<String> EXPECTED = List.of("0 DashboardMessage", "1 RequestMessage", "2 BmsRequestMessage", "3 BmsMessage",
            "4 ImmRequestMessage", "5 ImmMessage", "6 TileRequestMessage", "7 TileMessage", "8 PassRequestMessage", "9 PassMessage", "10 WelcomeMessage", "11 BuilderRequestMessage", "12 SecurityRequestMessage", "13 SecurityMessage",
            "14 ConsoleAction", "15 ConsoleView", "16 ConsoleSetup", "17 TimetableRequestMessage", "18 TimetableMessage", "19 CancelSyncMessage", "20 BoardMessages.Open", "21 BoardMessages.Save", "22 BoardMessages.Speak");
    private static final String EXPECTED_PROTOCOL = "16";

    @Test
    void idsAreUniqueAndStable() throws Exception {
        String src = Files.readString(SRC);
        Matcher m = Pattern.compile("registerMessage\\((\\d+),\\s*([\\w.]+)\\.class").matcher(src);
        List<String> found = new ArrayList<>();
        while (m.find()) found.add(m.group(1) + " " + m.group(2));
        assertEquals(EXPECTED, found, "message ids changed: bump PROTOCOL and update this test deliberately");
        assertEquals(found.size(), found.stream().map(s -> s.split(" ")[0]).distinct().count(), "duplicate message id");
    }

    @Test
    void protocolVersionMatchesTheMessageSet() throws Exception {
        Matcher m = Pattern.compile("PROTOCOL = \"(\\d+)\"").matcher(Files.readString(SRC));
        assertTrue(m.find());
        assertEquals(EXPECTED_PROTOCOL, m.group(1), "the channel protocol must be bumped when messages are added");
    }
}
