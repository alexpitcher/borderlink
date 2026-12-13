package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.block.LookNbt;
import io.github.alexpitcher.borderlink.core.booklet.Booklet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** The wire form of a {@link Booklet.Snapshot}. Reading is defensive and bounded: a bad packet yields a null, never an exception on the client thread. */
public final class BookletCodec {

    private BookletCodec() {}

    public static CompoundTag write(Booklet.Snapshot s) {
        CompoundTag t = new CompoundTag();
        var id = s.identity();
        CompoundTag i = new CompoundTag();
        i.putString("holder", id.holderName()); i.put("nat", LookNbt.write(id.nationality())); i.putString("serial", id.serial());
        i.putLong("issued", id.issuedDay()); i.putLong("expires", id.expiresDay()); i.putLong("now", id.nowDay()); i.putString("status", id.status().name());
        t.put("id", i);
        ListTag visas = new ListTag();
        for (Booklet.Visa v : s.visas()) {
            CompoundTag c = new CompoundTag();
            c.putString("kind", v.kind()); c.put("issuer", LookNbt.write(v.issuer())); c.putString("status", v.status());
            c.putLong("from", v.validFrom()); c.putLong("until", v.validUntil()); c.putInt("stay", v.stayDays()); c.putInt("left", v.remaining());
            visas.add(c);
        }
        t.put("visas", visas);
        ListTag stamps = new ListTag();
        for (Booklet.Stamp st : s.stamps()) {
            CompoundTag c = new CompoundTag();
            c.putBoolean("entry", st.entry()); c.put("country", LookNbt.write(st.country())); c.putString("cp", st.checkpoint()); c.putLong("at", st.epochMillis());
            stamps.add(c);
        }
        t.put("stamps", stamps);
        t.putInt("entries", s.stats().entries()); t.putInt("departures", s.stats().departures()); t.putInt("countries", s.stats().countries());
        return t;
    }

    /** @return the snapshot, or null when the tag is not a valid booklet */
    public static Booklet.Snapshot read(CompoundTag t) {
        try {
            if (t == null) return null;
            CompoundTag i = t.getCompound("id");
            var id = new Booklet.Identity(i.getString("holder"), LookNbt.read(i.getCompound("nat")), i.getString("serial"), i.getLong("issued"), i.getLong("expires"),
                    i.getLong("now"), Booklet.DocStatus.valueOf(i.getString("status")));
            List<Booklet.Visa> visas = new ArrayList<>();
            ListTag vl = t.getList("visas", Tag.TAG_COMPOUND);
            for (int k = 0; k < vl.size() && k < Booklet.MAX_VISAS; k++) {
                CompoundTag c = vl.getCompound(k);
                visas.add(new Booklet.Visa(c.getString("kind"), LookNbt.read(c.getCompound("issuer")), c.getString("status"), c.getLong("from"), c.getLong("until"), c.getInt("stay"), c.getInt("left")));
            }
            List<Booklet.Stamp> stamps = new ArrayList<>();
            ListTag sl = t.getList("stamps", Tag.TAG_COMPOUND);
            for (int k = 0; k < sl.size() && k < Booklet.MAX_STAMPS; k++) {
                CompoundTag c = sl.getCompound(k);
                stamps.add(new Booklet.Stamp(c.getBoolean("entry"), LookNbt.read(c.getCompound("country")), c.getString("cp"), c.getLong("at")));
            }
            return new Booklet.Snapshot(id, visas, stamps, new Booklet.Stats(t.getInt("entries"), t.getInt("departures"), t.getInt("countries")));
        } catch (RuntimeException bad) {
            return null;
        }
    }
}
