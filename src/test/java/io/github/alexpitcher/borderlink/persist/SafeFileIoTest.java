package io.github.alexpitcher.borderlink.persist;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SafeFileIoTest {

    private static byte[] b(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    private static boolean ok(byte[] x) { return new String(x, StandardCharsets.UTF_8).startsWith("OK"); }

    @Test
    void writesAndReadsBack(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        SafeFileIo.writeAtomic(f, b("OK1"), SafeFileIoTest::ok);
        var r = SafeFileIo.readValid(f, SafeFileIoTest::ok).orElseThrow();
        assertEquals("OK1", new String(r.data(), StandardCharsets.UTF_8));
        assertFalse(r.fromBackup());
        assertFalse(Files.exists(dir.resolve("data.dat.tmp")), "no temp file left behind");
    }

    @Test
    void keepsPreviousVersionAsBackup(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        SafeFileIo.writeAtomic(f, b("OK1"), SafeFileIoTest::ok);
        SafeFileIo.writeAtomic(f, b("OK2"), SafeFileIoTest::ok);
        assertEquals("OK1", Files.readString(SafeFileIo.backupOf(f)));
        assertEquals("OK2", Files.readString(f));
    }

    @Test
    void damagedMainFallsBackToBackup(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        SafeFileIo.writeAtomic(f, b("OK1"), SafeFileIoTest::ok);
        SafeFileIo.writeAtomic(f, b("OK2"), SafeFileIoTest::ok);
        Files.write(f, b("garbage")); // simulate truncation/corruption of the main file
        var r = SafeFileIo.readValid(f, SafeFileIoTest::ok).orElseThrow();
        assertTrue(r.fromBackup());
        assertEquals("OK1", new String(r.data(), StandardCharsets.UTF_8));
    }

    @Test
    void aDamagedMainFileNeverOverwritesAGoodBackup(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        SafeFileIo.writeAtomic(f, b("OK1"), SafeFileIoTest::ok);
        SafeFileIo.writeAtomic(f, b("OK2"), SafeFileIoTest::ok);
        Files.write(f, b("garbage"));
        SafeFileIo.writeAtomic(f, b("OK3"), SafeFileIoTest::ok); // next save after the damage
        assertEquals("OK1", Files.readString(SafeFileIo.backupOf(f)), "good backup must survive");
        assertEquals("OK3", Files.readString(f));
    }

    @Test
    void bothDamagedYieldsEmptyAndQuarantineKeepsTheFile(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        Files.write(f, b("garbage"));
        Files.write(SafeFileIo.backupOf(f), b("also garbage"));
        assertTrue(SafeFileIo.readValid(f, SafeFileIoTest::ok).isEmpty());
        Path q = SafeFileIo.quarantine(f, 42L);
        assertTrue(Files.exists(q));
        assertFalse(Files.exists(f));
        assertEquals("garbage", Files.readString(q));
    }

    @Test
    void leftoverTempFromACrashDoesNotAffectTheNextWrite(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("data.dat");
        SafeFileIo.writeAtomic(f, b("OK1"), SafeFileIoTest::ok);
        Files.write(dir.resolve("data.dat.tmp"), b("half writ")); // crash during a previous write
        assertEquals("OK1", new String(SafeFileIo.readValid(f, SafeFileIoTest::ok).orElseThrow().data(), StandardCharsets.UTF_8));
        SafeFileIo.writeAtomic(f, b("OK2"), SafeFileIoTest::ok);
        assertEquals("OK2", Files.readString(f));
    }
}
