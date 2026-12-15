package io.github.alexpitcher.borderlink.item;

import net.minecraft.nbt.CompoundTag;

/** The cosmetic fields a Border receipt item carries (#137). Kept apart from {@link ItemReceipt} so it needs no game bootstrap to test. */
public final class ReceiptSnapshot {

    private ReceiptSnapshot() {}

    /** The subset of a stamp's fields that is copied onto the item; anything else in the stamp is left behind. */
    public static CompoundTag of(CompoundTag stamp) {
        CompoundTag t = new CompoundTag();
        if (stamp.hasUUID("id")) t.putUUID("id", stamp.getUUID("id"));
        for (String k : new String[] {"clearance", "authority_name", "checkpoint", "from_name", "to_name", "serial"}) t.putString(k, stamp.getString(k));
        t.putLong("at", stamp.contains("at") ? stamp.getLong("at") : -1L);
        t.putLong("stay_until", stamp.getLong("stay_until"));
        return t;
    }
}
