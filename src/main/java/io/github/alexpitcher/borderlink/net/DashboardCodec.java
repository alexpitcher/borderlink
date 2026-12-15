package io.github.alexpitcher.borderlink.net;

import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot;
import io.github.alexpitcher.borderlink.core.dashboard.DashboardSnapshot.*;
import io.github.alexpitcher.borderlink.core.dashboard.Reply;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.model.Clearance;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.model.Flag;
import io.github.alexpitcher.borderlink.core.territory.CountryAdmins;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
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
        } else if (r instanceof Request.SaveCountry c) {
            b.writeByte(4);
            b.writeUtf(c.countryId(), ID);
            writeCountry(b, c.draft());
        } else if (r instanceof Request.AddAdmin a) {
            b.writeByte(7);
            b.writeUtf(a.countryId(), ID);
            b.writeUUID(a.player());
        } else if (r instanceof Request.RemoveAdmin a) {
            b.writeByte(8);
            b.writeUtf(a.countryId(), ID);
            b.writeUUID(a.player());
        } else if (r instanceof Request.ConfigureGate g) {
            b.writeByte(9);
            b.writeUUID(g.equipmentId());
            b.writeEnum(g.direction());
            b.writeUtf(g.foreign(), ID);
            b.writeUtf(g.authority(), ID);
            b.writeEnum(g.lane());
        } else if (r instanceof Request.ConfigureBooth c) {
            b.writeByte(10);
            b.writeUUID(c.equipmentId());
            b.writeBoolean(c.gate() != null);
            if (c.gate() != null) writeRequest(b, c.gate());
            writeBooth(b, c.booth());
        } else if (r instanceof Request.ClearGateChoice g) {
            b.writeByte(5);
            b.writeUUID(g.equipmentId());
        } else if (r instanceof Request.SetPassportsAcrossDimensions p) {
            b.writeByte(11);
            b.writeBoolean(p.enabled());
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
            case 4: return new Request.SaveCountry(b.readUtf(ID), readCountry(b));
            case 7: return new Request.AddAdmin(b.readUtf(ID), b.readUUID());
            case 8: return new Request.RemoveAdmin(b.readUtf(ID), b.readUUID());
            case 9: return new Request.ConfigureGate(b.readUUID(), b.readEnum(Direction.class), b.readUtf(ID), b.readUtf(ID), b.readEnum(LaneMode.class));
            case 10: {
                java.util.UUID id = b.readUUID();
                Request.ConfigureGate gate = null;
                if (b.readBoolean()) {
                    if (!(readRequest(b) instanceof Request.ConfigureGate g)) throw new IllegalArgumentException("a booth carries only a gate setup");
                    gate = g;
                }
                return new Request.ConfigureBooth(id, gate, readBooth(b));
            }
            case 5: return new Request.ClearGateChoice(b.readUUID());
            case 11: return new Request.SetPassportsAcrossDimensions(b.readBoolean());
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
        b.writeBoolean(s.viewer().global());
        writeStrings(b, s.viewer().countries());
        b.writeVarInt(s.countries().size());
        for (CountryInfo c : s.countries()) {
            writeCountry(b, c.country());
            b.writeVarInt(c.regions()); b.writeVarInt(c.equipment()); b.writeVarInt(c.passports());
            b.writeBoolean(c.removable()); b.writeUtf(c.removeBlock(), 32);
            writePlayers(b, c.admins());
        }
        b.writeVarInt(s.presets().size());
        for (PresetInfo p : s.presets()) {
            writeCountry(b, p.country());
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
            b.writeEnum(e.status()); b.writeUtf(e.location(), ID); b.writeUtf(e.authority(), ID);
            b.writeUtf(e.origin(), ID); b.writeUtf(e.destination(), ID); b.writeEnum(e.clearance());
            writeSetting(b, e.setting()); b.writeBoolean(e.byChoice());
            b.writeBoolean(e.booth() != null);
            if (e.booth() != null) writeBooth(b, e.booth());
        }
        b.writeBoolean(s.equipmentTruncated());
        writePlayers(b, s.players());
        b.writeVarInt(s.audit().size());
        for (AuditInfo a : s.audit()) {
            b.writeLong(a.epochMillisUtc()); b.writeUtf(a.actor(), NAME);
            b.writeUtf(a.summary().length() > TEXT ? a.summary().substring(0, TEXT) : a.summary(), TEXT);
        }
        b.writeBoolean(s.passportsAcrossDimensions());
    }

    public static DashboardSnapshot readSnapshot(FriendlyByteBuf b) {
        long revision = b.readLong();
        String dimension = b.readUtf(ID);
        int px = b.readInt(), pz = b.readInt();
        boolean global = b.readBoolean();
        var viewer = new Viewer(global, new java.util.LinkedHashSet<>(readStrings(b, DashboardSnapshot.MAX_COUNTRIES)));
        int nc = count(b, DashboardSnapshot.MAX_COUNTRIES);
        List<CountryInfo> countries = new ArrayList<>(nc);
        for (int i = 0; i < nc; i++) {
            countries.add(new CountryInfo(readCountry(b), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readUtf(32), readPlayers(b, CountryAdmins.MAX_PER_COUNTRY)));
        }
        int np = count(b, DashboardSnapshot.MAX_PRESETS);
        List<PresetInfo> presets = new ArrayList<>(np);
        for (int i = 0; i < np; i++) presets.add(new PresetInfo(readCountry(b), b.readUtf(NAME), b.readBoolean()));
        int nr = count(b, TerritoryRegistry.MAX_REGIONS);
        List<Region> regions = new ArrayList<>(nr);
        for (int i = 0; i < nr; i++) regions.add(new Region(b.readUtf(ID), b.readUtf(ID), b.readUtf(ID), readRect(b)));
        int ne = count(b, DashboardSnapshot.MAX_EQUIPMENT);
        List<EquipmentInfo> equipment = new ArrayList<>(ne);
        for (int i = 0; i < ne; i++) {
            equipment.add(new EquipmentInfo(b.readUUID(), b.readUtf(ID), b.readUtf(ID), b.readInt(), b.readInt(), b.readInt(),
                    b.readEnum(Status.class), b.readUtf(ID), b.readUtf(ID), b.readUtf(ID), b.readUtf(ID), b.readEnum(Clearance.class),
                    readSetting(b), b.readBoolean(), b.readBoolean() ? readBooth(b) : null));
        }
        boolean truncated = b.readBoolean();
        List<PlayerInfo> players = readPlayers(b, DashboardSnapshot.MAX_PLAYERS);
        int na = count(b, DashboardSnapshot.MAX_AUDIT);
        List<AuditInfo> audit = new ArrayList<>(na);
        for (int i = 0; i < na; i++) audit.add(new AuditInfo(b.readLong(), b.readUtf(NAME), b.readUtf(TEXT)));
        return new DashboardSnapshot(revision, dimension, px, pz, viewer, countries, presets, regions, equipment, truncated, players, audit, b.readBoolean());
    }

    // ------------------------------------------------------------------ shared pieces

    static void writeBooth(FriendlyByteBuf b, io.github.alexpitcher.borderlink.core.booth.BoothSettings s) {
        b.writeUtf(s.laneLabel(), 8);
        b.writeUtf(s.title(), 4 * io.github.alexpitcher.borderlink.core.booth.BoothSettings.MAX_TITLE);
        b.writeBoolean(s.open());
        b.writeVarInt(s.inspectSeconds());
        b.writeVarInt(s.appearance());
    }

    static io.github.alexpitcher.borderlink.core.booth.BoothSettings readBooth(FriendlyByteBuf b) {
        return new io.github.alexpitcher.borderlink.core.booth.BoothSettings(b.readUtf(8), b.readUtf(4 * io.github.alexpitcher.borderlink.core.booth.BoothSettings.MAX_TITLE),
                b.readBoolean(), b.readVarInt(), b.readVarInt());
    }

    static void writeCountry(FriendlyByteBuf b, Country c) {
        b.writeUtf(c.id(), ID); b.writeUtf(c.displayName(), NAME); b.writeUtf(c.demonym(), NAME); b.writeUtf(c.code(), 8);
        b.writeVarInt(c.passportValidityDays()); b.writeBoolean(c.selfServiceIssuance());
        EntryPolicy e = c.entry();
        b.writeEnum(e.mode()); writeStrings(b, new java.util.TreeSet<>(e.visaFreeFrom())); b.writeBoolean(e.allowOwnNationals()); b.writeVarInt(e.minValidityDays());
        b.writeInt(c.colour()); writeLanguages(b, c.languages()); writeFlag(b, c.flag());
        var pd = c.passportDesign();
        b.writeInt(pd.coverColour());
        b.writeUtf(pd.headerLine(), io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_HEADER);
        b.writeUtf(pd.titleLine(), io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_TITLE);
        b.writeUtf(pd.documentWord(), io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_WORD);
        b.writeEnum(pd.emblem());
        b.writeBoolean(pd.biometricSymbol());
    }

    /** Throws {@link IllegalArgumentException} for anything the {@link Country} invariants refuse. */
    static Country readCountry(FriendlyByteBuf b) {
        String id = b.readUtf(ID), name = b.readUtf(NAME), demonym = b.readUtf(NAME), code = b.readUtf(8);
        int validity = b.readVarInt();
        boolean self = b.readBoolean();
        EntryPolicy.Mode mode = b.readEnum(EntryPolicy.Mode.class);
        var visaFree = new java.util.LinkedHashSet<>(readStrings(b, DashboardSnapshot.MAX_COUNTRIES));
        boolean own = b.readBoolean();
        int minValidity = b.readVarInt();
        int colour = b.readInt();
        List<String> languages = readLanguages(b);
        Flag flag = readFlag(b);
        int pCover = b.readInt();
        String pHeader = b.readUtf(io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_HEADER);
        String pTitle = b.readUtf(io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_TITLE);
        String pWord = b.readUtf(io.github.alexpitcher.borderlink.core.model.PassportDesign.MAX_WORD);
        var pEmb = b.readEnum(io.github.alexpitcher.borderlink.core.model.PassportDesign.Emblem.class);
        boolean pBio = b.readBoolean();
        var pd = new io.github.alexpitcher.borderlink.core.model.PassportDesign(pCover, pHeader, pTitle, pWord, pEmb, pBio);
        return new Country(id, name, demonym, code, validity, self, new EntryPolicy(mode, visaFree, own, minValidity), colour, languages, flag, pd);
    }

    private static void writeSetting(FriendlyByteBuf b, GateSetting s) {
        b.writeBoolean(s.direction() != null);
        if (s.direction() != null) b.writeEnum(s.direction());
        b.writeUtf(s.foreign(), ID); b.writeUtf(s.authority(), ID); b.writeEnum(s.lane());
    }

    private static GateSetting readSetting(FriendlyByteBuf b) {
        Direction d = b.readBoolean() ? b.readEnum(Direction.class) : null;
        return new GateSetting(d, b.readUtf(ID), b.readUtf(ID), b.readEnum(LaneMode.class));
    }

    private static void writePlayers(FriendlyByteBuf b, List<PlayerInfo> l) {
        b.writeVarInt(l.size());
        for (PlayerInfo p : l) { b.writeUUID(p.id()); b.writeUtf(p.name(), 32); }
    }

    private static List<PlayerInfo> readPlayers(FriendlyByteBuf b, int max) {
        int n = count(b, max);
        List<PlayerInfo> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(new PlayerInfo(b.readUUID(), b.readUtf(32)));
        return l;
    }

    private static void writeStrings(FriendlyByteBuf b, java.util.Collection<String> l) {
        b.writeVarInt(l.size());
        for (String s : l) b.writeUtf(s, ID);
    }

    private static List<String> readStrings(FriendlyByteBuf b, int max) {
        int n = count(b, max);
        List<String> l = new ArrayList<>(n);
        for (int i = 0; i < n; i++) l.add(b.readUtf(ID));
        return l;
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
