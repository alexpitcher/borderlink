package io.github.alexpitcher.borderlink.persist;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class CancellationNbtTest {

    @Test void roundTripKeepsEverythingIncludingOrphans() {
        CancellationBook a = new CancellationBook();
        UUID op = UUID.randomUUID();
        a.restore(java.util.List.of(new Cancellation(new ServiceKey(1, 2, 3_000_000_000L), "Lyon", op, "Ada", 5, 0, "signal failure", Cancellation.Info.NONE, 6_000),
                new Cancellation(new ServiceKey(4, 5, 6_000_000_000L), "Nice", op, "Ada", 7, 9)));
        CancellationBook b = new CancellationBook();
        assertTrue(CancellationNbt.read(CancellationNbt.write(a), b).isEmpty());
        assertEquals(a.all(), b.all());
    }

    @Test void damagedRecordsAreSkippedAndReportedNotFatal() {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        list.add(new CompoundTag());                       // no identity at all
        CompoundTag ok = new CompoundTag();
        ok.putLong("platform", 1); ok.putLong("route", 2); ok.putLong("scheduled", 3_000_000_000L); ok.putUUID("by", UUID.randomUUID());
        list.add(ok);
        root.put("records", list);
        CancellationBook book = new CancellationBook();
        var problems = CancellationNbt.read(root, book);
        assertEquals(1, problems.size());
        assertEquals(1, book.size());
    }

    @Test void missingDataLoadsEmpty() {
        CancellationBook book = new CancellationBook();
        assertTrue(CancellationNbt.read(null, book).isEmpty());
        assertEquals(0, book.size());
    }
}
