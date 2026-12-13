package io.github.alexpitcher.borderlink.client.dashboard.layer;

import io.github.alexpitcher.borderlink.admin.TileService;
import io.github.alexpitcher.borderlink.core.dashboard.MapView;
import io.github.alexpitcher.borderlink.core.dashboard.TileGrid;
import io.github.alexpitcher.borderlink.core.dashboard.TransitMap;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The client's cache of distant railway tiles and the logic that decides which to ask the server for: the cells the map is
 * showing, nearest the centre first, one request at a time, a tile refreshed after a minute. It only draws what the server
 * sent; if the server has no railway mod (or the viewer may not ask) it stops asking for the rest of the session.
 */
public final class DistantTiles {

    static final long REFRESH_MILLIS = 60_000, RETRY_MILLIS = 10_000, GAP_MILLIS = 1_100, PENDING_TIMEOUT = 25_000;
    static final int MAX_CELLS_IN_VIEW = 6, KEEP = 24;

    private record Entry(TransitMap map, long at, boolean failed, boolean partial) {}

    private static final Map<Long, Entry> CACHE = new LinkedHashMap<>(32, 0.75f, true);
    private static String dimension = "";
    private static long pendingKey = Long.MIN_VALUE, pendingSince, lastSent, version;
    private static boolean unavailable;
    private static boolean tooWide, partialInView;
    private static boolean enabled = true;

    /** For the dev showcase only: switch the tiles off to take a "before" picture. */
    public static synchronized void setEnabled(boolean on) { enabled = on; if (!on) { CACHE.clear(); pendingKey = Long.MIN_VALUE; } version++; }

    private DistantTiles() {}

    /** Bumps whenever the set of tiles changes, so the merged picture is only rebuilt then. */
    public static synchronized long version() { return version; }

    public static synchronized boolean unavailable() { return unavailable; }

    /** True while the view is too wide for tiles to be requested ("zoom in to load distant railways"). */
    public static synchronized boolean tooWide() { return tooWide; }

    /**
     * True when a tile covering the current view was cut to fit (the server's picture was bigger than the packet allows, or a long
     * line was simplified) or could not be loaded, so the railways drawn there may be incomplete.
     */
    public static synchronized boolean partial() { return partialInView; }

    public static synchronized List<TransitMap> tiles() {
        List<TransitMap> out = new ArrayList<>();
        for (Entry e : CACHE.values()) if (!e.failed()) out.add(e.map());
        return out;
    }

    public static synchronized void reset() {
        CACHE.clear();
        pendingKey = Long.MIN_VALUE;
        unavailable = false;
        version++;
    }

    /** Called every frame the railway layers are on. */
    public static synchronized void update(MapView view, String dim, long now) {
        if (!dim.equals(dimension)) { dimension = dim; CACHE.clear(); pendingKey = Long.MIN_VALUE; version++; }
        if (unavailable || !enabled) return;
        List<int[]> cells = TileGrid.covering(view.toWorldX(view.viewX()), view.toWorldZ(view.viewY()),
                view.toWorldX(view.viewX() + view.viewWidth()), view.toWorldZ(view.viewY() + view.viewHeight()), view.centreX(), view.centreZ(), MAX_CELLS_IN_VIEW);
        tooWide = cells.isEmpty();
        boolean part = false;
        for (int[] c : cells) { Entry e = CACHE.get(TileGrid.key(c[0], c[1])); if (e != null && e.partial()) part = true; }
        partialInView = part;
        if (pendingKey != Long.MIN_VALUE && now - pendingSince > PENDING_TIMEOUT) pendingKey = Long.MIN_VALUE;
        if (pendingKey != Long.MIN_VALUE || now - lastSent < GAP_MILLIS) return;
        for (int[] c : cells) {
            long key = TileGrid.key(c[0], c[1]);
            Entry e = CACHE.get(key);
            boolean due = e == null || now - e.at() > (e.failed() ? RETRY_MILLIS : REFRESH_MILLIS);
            if (!due) continue;
            pendingKey = key;
            pendingSince = lastSent = now;
            BorderLinkNet.CHANNEL.sendToServer(new BorderLinkNet.TileRequestMessage(c[0], c[1]));
            return;
        }
    }

    public static synchronized void receive(BorderLinkNet.TileMessage m) {
        long key = TileGrid.key(m.cx(), m.cz());
        if (key == pendingKey) pendingKey = Long.MIN_VALUE;
        if (!m.dimension().equals(dimension) || !enabled) return;      // answered for a dimension the map has left
        switch (m.status()) {
            case TileService.OK -> { CACHE.put(key, new Entry(m.tile().map(), System.currentTimeMillis(), false, m.tile().truncated())); trim(); version++; }
            case TileService.BUSY -> { }                    // asked too soon: the next frame asks again
            case TileService.FAILED -> { CACHE.put(key, new Entry(TransitMap.EMPTY, System.currentTimeMillis(), true, true)); trim(); }
            default -> unavailable = true;                  // no railway mod on the server, or not allowed
        }
    }

    private static void trim() {
        while (CACHE.size() > KEEP) { var it = CACHE.keySet().iterator(); it.next(); it.remove(); }
    }
}
