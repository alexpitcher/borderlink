package io.github.alexpitcher.borderlink.persist;

import io.github.alexpitcher.borderlink.core.service.ServiceApprovals;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** NBT form of the international service approvals. Reads defensively: a damaged record is skipped and reported, never fatal. Worlds without the key load none. */
public final class ApprovalNbt {

    public static final String KEY = "service_approvals";

    private ApprovalNbt() {}

    public static CompoundTag write(ServiceApprovals book) {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (ServiceApprovals.Approval a : book.all()) {
            CompoundTag t = new CompoundTag();
            t.putString("service", a.serviceId());
            t.putString("country", a.countryId());
            t.putString("state", a.state().name());
            t.putString("requested_by", a.requestedBy());
            t.putLong("requested_at", a.requestedAt());
            t.putString("decided_by", a.decidedBy());
            t.putLong("decided_at", a.decidedAt());
            if (!a.reason().isEmpty()) t.putString("reason", a.reason());
            list.add(t);
        }
        root.put("records", list);
        return root;
    }

    public static List<String> read(CompoundTag root, ServiceApprovals book) {
        List<String> problems = new ArrayList<>();
        List<ServiceApprovals.Approval> out = new ArrayList<>();
        if (root != null) {
            ListTag list = root.getList("records", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                try {
                    CompoundTag t = list.getCompound(i);
                    String service = t.getString("service");
                    if (!ServiceApprovals.validServiceId(service) || t.getString("country").isEmpty()) throw new IllegalArgumentException("missing identity");
                    out.add(new ServiceApprovals.Approval(service, t.getString("country"), ServiceApprovals.State.valueOf(t.getString("state")),
                            t.getString("requested_by"), t.getLong("requested_at"), t.getString("decided_by"), t.getLong("decided_at"), t.getString("reason")));
                } catch (RuntimeException e) {
                    problems.add("service approval #" + i + ": " + e);
                }
            }
        }
        book.restore(out);
        return problems;
    }
}
