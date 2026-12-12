package io.github.alexpitcher.borderlink.core.dashboard;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class FingerprintTest {

    @Test
    void sameInputSameDigest() {
        assertEquals(new Fingerprint().add(1).add("x").add(2.5).digest(), new Fingerprint().add(1).add("x").add(2.5).digest());
    }

    @Test
    void orderMatters() {
        assertNotEquals(new Fingerprint().add(1).add(2).digest(), new Fingerprint().add(2).add(1).digest());
    }

    @Test
    void changesThatCancelInASumStillDiffer() {
        assertNotEquals(new Fingerprint().add(10).add(20).digest(), new Fingerprint().add(11).add(19).digest());
        assertNotEquals(new Fingerprint().add(0).add(31).digest(), new Fingerprint().add(1).add(0).digest());
    }

    @Test
    void stringBoundariesAndGroupsAreKept() {
        assertNotEquals(new Fingerprint().add("ab").add("c").digest(), new Fingerprint().add("a").add("bc").digest());
        assertNotEquals(new Fingerprint().group(1).add(5).group(1).add(6).digest(), new Fingerprint().group(2).add(5).add(6).digest());
    }

    @Test
    void noCollisionsAmongAFewHundredThousandSmallInputs() {
        var seen = new HashSet<Fingerprint.Digest>();
        for (int i = 0; i < 300; i++) for (int j = 0; j < 300; j++) assertTrue(seen.add(new Fingerprint().add(i).add(j).digest()), i + "," + j);
    }
}
