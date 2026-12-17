package io.github.alexpitcher.borderlink.admin;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import io.github.alexpitcher.borderlink.core.timetable.Cancellation;
import io.github.alexpitcher.borderlink.core.timetable.CancellationBook;
import io.github.alexpitcher.borderlink.core.timetable.ServiceKey;
import io.github.alexpitcher.borderlink.persist.CancellationNbt;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CancellationSyncTest {

    private static final long MIN = 60_000, NOW = 5_000_000_000L, HOLD = 15 * MIN;
    private final CancellationBook book = new CancellationBook();

    private ServiceKey cancel(long plat, long sched) {
        ServiceKey k = new ServiceKey(plat, 9, sched);
        book.cancel(k, "Lyon", UUID.randomUUID(), "Ada", NOW, "", new Cancellation.Info("R1", "RE1", 0x1E88E5, "2", false));
        return k;
    }

    @Test void theWholeSetIsSentWithEnoughToDrawTheRowAndItsEndTime() {
        cancel(Long.MAX_VALUE - 5, NOW + 10 * MIN);
        var c = CancellationSync.body(book.all(), HOLD).getList("c", 10);
        assertEquals(1, c.size());
        var t = c.getCompound(0);
        assertEquals(Long.MAX_VALUE - 5, t.getLong("pl"), "a 64-bit id survives intact");
        assertEquals(NOW + 10 * MIN + HOLD, t.getLong("until"));
        assertEquals("Lyon", t.getString("d")); assertEquals("R1", t.getString("n")); assertEquals("2", t.getString("p"));
    }

    @Test void orphanedRecordsAreNotShownAndAnEmptyBookSendsAnEmptySet() {
        assertEquals(0, CancellationSync.body(book.all(), HOLD).getList("c", 10).size());
        ServiceKey k = cancel(1, NOW + 10 * MIN);
        book.restore(java.util.List.of(new Cancellation(k, "Lyon", UUID.randomUUID(), "Ada", NOW, NOW + 1, "", Cancellation.Info.NONE)));
        assertEquals(0, CancellationSync.body(book.all(), HOLD).getList("c", 10).size(), "judged missing from the timetable: not shown");
    }

    @Test void identicalStateGivesAnIdenticalMessageSoNothingIsResent() {
        cancel(1, NOW + 10 * MIN);
        assertEquals(CancellationSync.body(book.all(), HOLD).hashCode(), CancellationSync.body(book.all(), HOLD).hashCode());
        cancel(2, NOW + 12 * MIN);
        assertNotEquals(CancellationSync.body(java.util.List.of(book.all().get(0)), HOLD).hashCode(), CancellationSync.body(book.all(), HOLD).hashCode());
    }

    @Test void everyAcceptedCancellationReachesTheDisplays_includingTheLastOneTheBookWillTake() {
        assertEquals(CancellationBook.MAX_RECORDS, CancellationSync.MAX, "the transport can carry whatever the book accepts");
        ServiceKey last = null;
        for (int i = 0; i < CancellationBook.MAX_RECORDS; i++) last = cancel(1000 + i, NOW + 10 * MIN + i * 10_000L);
        assertEquals(CancellationBook.Result.FULL, book.cancel(new ServiceKey(5, 9, NOW + 99 * MIN), "X", UUID.randomUUID(), "Ada", NOW, "", Cancellation.Info.NONE), "the book is at capacity");
        var sent = CancellationSync.body(book.all(), HOLD).getList("c", 10);
        assertEquals(CancellationBook.MAX_RECORDS, sent.size(), "none silently dropped");
        boolean found = false;
        for (int i = 0; i < sent.size(); i++) found |= sent.getCompound(i).getLong("pl") == last.platformId() && sent.getCompound(i).getLong("s") == last.scheduledMs();
        assertTrue(found, "the last acceptable cancellation is in the set the displays receive");
    }

    @Test void theFullSetFitsInOnePacketWithRoomToSpare() {
        for (int i = 0; i < CancellationBook.MAX_RECORDS; i++) cancel(Long.MAX_VALUE - i, NOW + 10 * MIN + i * 10_000L);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        new io.github.alexpitcher.borderlink.net.CancelSyncMessage(CancellationSync.body(book.all(), HOLD)).write(buf);
        assertTrue(buf.readableBytes() < 1_000_000, "bytes: " + buf.readableBytes() + " (the NBT read limit is 2 MiB)");
    }

    @Test void displayInfoSurvivesSaveAndLoad() {
        ServiceKey k = cancel(77, NOW + 10 * MIN);
        CancellationBook b2 = new CancellationBook();
        assertTrue(CancellationNbt.read(CancellationNbt.write(book), b2).isEmpty());
        var info = b2.get(k).info();
        assertEquals("R1", info.routeName()); assertEquals("RE1", info.routeNumber()); assertEquals(0x1E88E5, info.colour()); assertEquals("2", info.platformName());
    }
}
