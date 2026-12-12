package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.*;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.core.territory.Region;
import io.github.alexpitcher.borderlink.core.territory.TerritoryRegistry;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * Binary encoding of the dashboard protocol. Every count and string read from the wire is bounded <em>before</em> anything
 * is allocated, and anything malformed throws {@link IllegalArgumentException}: a hostile or corrupt packet can never make
 * the receiver allocate without limit or build an invalid object.
 */
public final class DashboardCodec {

    private static final int ID = 128, NAME = 128, TEXT = 512, LANGS = 8;
    private static final int MAX_EDITS = TerritoryRegistry.MAX_BATCH;

    private DashboardCodec() {}

    // ------------------------------------------------------------------ requests (client -> server)

    public static void writeRequest(FriendlyByteBuf b, Request r) {
        if (r instanceof Request.Refresh) {
            b.writeByte(0);
        } else if (r instanceof Request.ApplyEdits e) {
            b.writeByte(1);
            b.writeLong(e.revision());
            b.writeVarInt(e.edits().size());
            for (Edit edit : e.edits()) writeEdit(b, edit);
        } else if (r instanceof Request.AddCountry a) {
            b.writeByte(2);
            b.writeUtf(a.presetId(), ID);
        } else if (r instanceof Request.RemoveCountry a) {
            b.writeByte(3);
            b.writeUtf(a.countryId(), ID);
        } else if (r instanceof Request.ResolveGate g) {
            b.writeByte(4);
            b.writeUUID(g.equipmentId());
            b.writeUtf(g.from(), ID);
            b.writeUtf(g.to(), ID);
        } else if (r instanceof Request.ClearGateChoice g) {
            b.writeByte(5);
            b.writeUUID(g.equipmentId());
        } else if (r instanceof Request.Close) {
            b.writeByte(6);
        } else {
            throw new IllegalArgumentException("unknown request " + r);
        }
    }

    public static Request readRequest(FriendlyByteBuf b) {
        int kind = b.readByte();
        switch (kind) {
            case 0: return new Request.Refresh();
            case 1: {
                long rev = b.readLong();
                int n = count(b, MAX_EDITS);
                List<Edit> edits = new ArrayList<>(n);
                for (int i = 0; i < n; i++) edits.add(readEdit(b));
                return new Request.ApplyEdits(rev, edits);
            }
            case 2: return new Request.AddCountry(b.readUtf(ID));
            case 3: return new Request.RemoveCountry(b.readUtf(ID));
            case 4: return new Request.ResolveGate(b.readUUID(), b.readUtf(ID), b.readUtf(ID));
            case 5: return new Request.ClearGateChoice(b.readUUID());
            case 6: return new Request.Close();
            default: throw new IllegalArgumentException("unknown request kind " + kind);
        }
    }

    private static void writeEdit(FriendlyByteBuf b, Edit e) {
        if (e instanceof Edit.Add a) {
            b.writeByte(0);
            b.writeUtf(a.countryId(), ID);
            b.writeUtf(a.dimension(), ID);
            writeRect(b, a.rect());
        } else if (e instanceof Edit.Reshape s) {
            b.writeByte(1);
            b.writeUtf(s.regionId(), ID);
            writeRect(b, s.rect());
        } else if (e instanceof Edit.Remove r) {
            b.writeByte(2);
            b.writeUtf(r.regionId(), ID);
        } else {
            throw new IllegalArgumentException("unknown edit " + e);
        }
    }

    private static Edit readEdit(FriendlyByteBuf b) {
        int kind = b.readByte();
        switch (kind) {
            case 0: return new Edit.Add(b.readUtf(ID), b.readUtf(ID), readRect(b));
            case 1: return new Edit.Reshape(b.readUtf(ID), readRect(b));
            case 2: return new Edit.Remove(b.readUtf(ID));
            default: throw new IllegalArgumentException("unknown edit kind " + kind);
        }
    }

    private static void writeRect(FriendlyByteBuf b, Rect r) {
        b.writeInt(r.minX()); b.writeInt(r.minZ()); b.writeInt(r.maxX()); b.writeInt(r.maxZ());
    }

    private static Rect readRect(FriendlyByteBuf b) {
        int x1 = b.readInt(), z1 = b.readInt(), x2 = b.readInt(), z2 = b.readInt();
        if (x1 > x2 || z1 > z2) throw new IllegalArgumentException("rectangle not normalised");
        return new Rect(x1, z1, x2, z2);
    }

    // ------------------------------------------------------------------ replies (server -> client)

    public static void writeReply(FriendlyByteBuf b, Reply r) {
        b.writeBoolean(r.ok());
        b.writeUtf(r.key(), ID);
        b.writeVarInt(r.args().size());
        for (String a : r.args()) b.writeUtf(a.length() > TEXT ? a.substring(0, TEXT) : a, TEXT);
    }

    public static Reply readReply(FriendlyByteBuf b) {
        boolean ok = b.readBoolean();
        String key = b.readUtf(ID);
        int n = count(b, 8);
        List<String> args = new ArrayList<>(n);
        for (int i = 0; i < n; i++) args.add(b.readUtf(TEXT));
        return new Reply(ok, key, args);
    }

    // ------------------------------------------------------------------ snapshot (server -> client)

    public static void writeSnapshot(FriendlyByteBuf b, DashboardSnapshot s) {
        b.writeLong(s.revision());
        b.writeUtf(s.dimension(), ID);
        b.writeInt(s.playerX());
        b.writeInt(s.playerZ());
        b.writeVarInt(s.countries().size());
        for (CountryInfo c : s.countries()) {
            b.writeUtf(c.id(), ID); b.writeUtf(c.name(), NAME); b.writeUtf(c.code(), 8);
            b.writeInt(c.colour()); writeLanguages(b, c.languages()); writeFlag(b, c.flag());
            b.writeVarInt(c.regions()); b.writeVarInt(c.equipment()); b.writeVarInt(c.passports());
            b.writeBoolean(c.removable()); b.writeUtf(c.removeBlock(), 32);
        }
        b.writeVarInt(s.presets().size());
        for (PresetInfo p : s.presets()) {
            b.writeUtf(p.id(), ID); b.writeUtf(p.name(), NAME); b.writeUtf(p.code(), 8);
            b.writeInt(p.colour()); writeLanguages(b, p.languages()); writeFlag(b, p.flag());
            b.writeUtf(p.source(), NAME); b.writeBoolean(p.added());
        }
        b.writeVarInt(s.regions().size());
        for (Region r : s.regions()) {
            b.writeUtf(r.id(), ID); b.writeUtf(r.countryId(), ID); b.writeUtf(r.dimension(), ID); writeRect(b, r.rect());
        }
        b.writeVarInt(s.equipment().size());
        for (EquipmentInfo e : s.equipment()) {
            b.writeUUID(e.id()); b.writeUtf(e.type(), ID); b.writeUtf(e.dimension(), ID);
            b.writeInt(e.x()); b.writeInt(e.y()); b.writeInt(e.z());
            b.writeEnum(e.status()); b.writeUtf(e.from(), ID); b.writeUtf(e.to(), ID); b.writeBoolean(e.byChoice());
        }
        b.writeBoolean(s.equipmentTruncated());
        b.writeVarInt(s.audit().size());
        for (AuditInfo a : s.audit()) {
            b.writeLong(a.epochMillisUtc()); b.writeUtf(a.actor(), NAME);
            b.writeUtf(a.summary().length() > TEXT ? a.summary().substring(0, TEXT) : a.summary(), TEXT);
        }
    }

    public static DashboardSnapshot readSnapshot(FriendlyByteBuf b) {
        long revision = b.readLong();
        String dimension = b.readUtf(ID);
        int px = b.readInt(), pz = b.readInt();
        int nc = count(b, DashboardSnapshot.MAX_COUNTRIES);
        List<CountryInfo> countries = new ArrayList<>(nc);
        for (int i = 0; i < nc; i++) {
            countries.add(new CountryInfo(b.readUtf(ID), b.readUtf(NAME), b.readUtf(8), b.readInt(), readLanguages(b), readFlag(b),
                    b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readUtf(32)));
        }
        int np = count(b, DashboardSnapshot.MAX_PRESETS);
        List<PresetInfo> presets = new ArrayList<>(np);
        for (int i = 0; i < np; i++) {
            presets.add(new PresetInfo(b.readUtf(ID), b.readUtf(NAME), b.readUtf(8), b.readInt(), readLanguages(b), readFlag(b), b.readUtf(NAME), b.readBoolean()));
        }
        int nr = count(b, TerritoryRegistry.MAX_REGIONS);
        List<Region> regions = new ArrayList<>(nr);
        for (int i = 0; i < nr; i++) regions.add(new Region(b.readUtf(ID), b.readUtf(ID), b.readUtf(ID), readRect(b)));
        int ne = count(b, DashboardSnapshot.MAX_EQUIPMENT);
        List<EquipmentInfo> equipment = new ArrayList<>(ne);
        for (int i = 0; i < ne; i++) {
            equipment.add(new EquipmentInfo(b.readUUID(), b.readUtf(ID), b.readUtf(ID), b.readInt(), b.readInt(), b.readInt(),
                    b.readEnum(Status.class), b.readUtf(ID), b.readUtf(ID), b.readBoolean()));
        }
        boolean truncated = b.readBoolean();
        int na = count(b, DashboardSnapshot.MAX_AUDIT);
        List<AuditInfo> audit = new ArrayList<>(na);
        for (int i = 0; i < na; i++) audit.add(new AuditInfo(b.readLong(), b.readUtf(NAME), b.readUtf(TEXT)));
        return new DashboardSnapshot(revision, dimension, px, pz, countries, presets, regions, equipment, truncated, audit);
    }

    private static void writeLanguages(FriendlyByteBuf b, List<String> l) {
        b.writeVarInt(l.size());
        for (String s : l) b.writeUtf(s, 8);
    }

    private static List<String> readLanguages(FriendlyByteBuf b) {
        int n = count(b, LANGS);
        List<String> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(b.readUtf(8));
        return l;
    }

    private static void writeFlag(FriendlyByteBuf b, Flag f) {
        b.writeEnum(f.pattern());
        b.writeVarInt(f.colours().size());
        for (int c : f.colours()) b.writeInt(c);
    }

    private static Flag readFlag(FriendlyByteBuf b) {
        Flag.Pattern p = b.readEnum(Flag.Pattern.class);
        int n = count(b, 4);
        List<Integer> cs = new ArrayList<>(n);
        for (int i = 0; i < n; i++) cs.add(b.readInt());
        return new Flag(p, cs);
    }

    private static int count(FriendlyByteBuf b, int max) {
        int n = b.readVarInt();
        if (n < 0 || n > max) throw new IllegalArgumentException("count " + n + " exceeds limit " + max);
        return n;
    }
}
