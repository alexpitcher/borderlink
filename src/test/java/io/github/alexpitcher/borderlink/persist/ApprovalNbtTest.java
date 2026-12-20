package io.github.alexpitcher.borderlink.persist;

import static org.junit.jupiter.api.Assertions.*;

import io.github.alexpitcher.borderlink.core.service.ServiceApprovals;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

class ApprovalNbtTest {

    @Test
    void roundTripKeepsEveryField() {
        ServiceApprovals a = new ServiceApprovals();
        a.request("eurostar", List.of("fr", "uk"), "Rail Co", 100);
        a.decide("eurostar", "fr", ServiceApprovals.State.APPROVED, "Alice", 200, "ok");
        ServiceApprovals b = new ServiceApprovals();
        assertEquals(List.of(), ApprovalNbt.read(ApprovalNbt.write(a), b));
        assertEquals(a.all(), b.all());
    }

    @Test
    void aDamagedRecordIsSkippedAndReportedNotFatal() {
        ServiceApprovals a = new ServiceApprovals();
        a.request("s", List.of("fr"), "x", 1);
        CompoundTag root = ApprovalNbt.write(a);
        CompoundTag bad = new CompoundTag();
        bad.putString("service", "s2");
        bad.putString("country", "uk");
        bad.putString("state", "NONSENSE");
        ((ListTag) root.get("records")).add(bad);
        ServiceApprovals b = new ServiceApprovals();
        List<String> problems = ApprovalNbt.read(root, b);
        assertEquals(1, problems.size());
        assertEquals(1, b.size());
    }

    @Test
    void aWorldWithoutTheKeyLoadsNone() {
        ServiceApprovals b = new ServiceApprovals();
        assertEquals(List.of(), ApprovalNbt.read(null, b));
        assertEquals(0, b.size());
    }
}
