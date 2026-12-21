// BorderLink station boards: one shared renderer for JCM PIDS presets (JCM 2.3.0, MTR 4.0.5).
// A theme file sets BL_THEME and includes this file. Layout follows the block's own pids.width/pids.height:
//   wide (>= 2.5:1) concourse board, portrait (taller than wide), otherwise a platform board.
// Only data JCM hands the script is used (ArrivalWrapper: destination, routeName/Number/Color, platformName, arrivalTime,
// departureTime, deviation, realtime, terminating). Nothing is invented: no "cancelled", no location, no operator.
// ES5-style on purpose (Rhino).

var BL = {
    STR: {
        title:   { en: "Departures", fr: "Départs", de: "Abfahrt", ru: "Отправление" },
        title_arr: { en: "Arrivals", fr: "Arrivées", de: "Ankunft", ru: "Прибытие" },
        from:    { en: "From", fr: "De", de: "Von", ru: "Из" },
        towards: { en: "Towards", fr: "Vers", de: "Richtung", ru: "Направление" },
        terminates: { en: "Terminates here", fr: "Terminus", de: "Endet hier", ru: "Конечная" },
        at_plat: { en: "At platform", fr: "En gare", de: "Am Gleis", ru: "На пути" },
        none_arr: { en: "No arrival data", fr: "Pas de données", de: "Keine Daten", ru: "Нет данных" },
        next_arr: { en: "Next arrival", fr: "Prochaine arrivée", de: "Nächste Ankunft", ru: "Следующее прибытие" },
        page:    { en: "page", fr: "page", de: "Seite", ru: "стр." },
        time:    { en: "Time", fr: "Heure", de: "Zeit", ru: "Время" },
        route:   { en: "Service", fr: "Service", de: "Linie", ru: "Поезд" },
        dest:    { en: "Destination", fr: "Destination", de: "Ziel", ru: "Назначение" },
        status:  { en: "Status", fr: "Statut", de: "Status", ru: "Статус" },
        plat:    { en: "Platform", fr: "Voie", de: "Gleis", ru: "Путь" },
        on_time: { en: "On time", fr: "À l'heure", de: "Pünktlich", ru: "По расписанию" },
        delayed: { en: "Delayed", fr: "Retard", de: "Verspätet", ru: "Задержка" },
        early:   { en: "Early", fr: "En avance", de: "Früher", ru: "Раньше" },
        sched:   { en: "Scheduled", fr: "Prévu", de: "Planmäßig", ru: "По графику" },
        unknown: { en: "Status unknown", fr: "Statut inconnu", de: "Status unbekannt", ru: "Статус неизвестен" },
        none:    { en: "No departure data", fr: "Pas de données", de: "Keine Daten", ru: "Нет данных об отправлении" },
        due:     { en: "Due", fr: "Imminent", de: "Gleich", ru: "Прибывает" },
        next:    { en: "Next train", fr: "Prochain train", de: "Nächster Zug", ru: "Следующий поезд" },
        then:    { en: "Then", fr: "Ensuite", de: "Danach", ru: "Далее" },
        exp:     { en: "Expected", fr: "Prévu à", de: "Erwartet", ru: "Ожидается" },
        min:     { en: "min", fr: "min", de: "Min", ru: "мин" },
        sec:     { en: "s", fr: "s", de: "Sek", ru: "с" },
        approaching: { en: "Approaching", fr: "Approche", de: "Einfahrt", ru: "Приближается" },
        boarding:  { en: "Boarding", fr: "Embarquement", de: "Einsteigen", ru: "Посадка" },
        departing: { en: "Departing", fr: "Départ imminent", de: "Fährt ab", ru: "Отправляется" },
        departed:  { en: "Departed", fr: "Parti", de: "Abgefahren", ru: "Отправился" },
        cancelled: { en: "Cancelled", fr: "Supprimé", de: "Fällt aus", ru: "Отменён" },
        awaiting:  { en: "Awaiting live info", fr: "Info temps réel", de: "Warte auf Echtzeit", ru: "Ждём данные" },
        awaiting_s: { en: "No live info", fr: "Pas de live", de: "Keine Echtzeit", ru: "Нет данных" },
        await_board: { en: "Awaiting live information", fr: "En attente d'informations en direct", de: "Warte auf Echtzeitdaten", ru: "Ожидание данных" },
        exp_s:   { en: "Exp", fr: "Estimé", de: "Erw.", ru: "Ожид." }
    },
    // Real-time deviation within +-ON_TIME_MS counts as on time (handoff rule).
    // Delayed once MTR's live prediction is this much later than scheduled. Default 15 s: Minecraft journeys are short. The BorderLink mod can set it
    // (server config, published as borderlink.config); without the mod these defaults apply, so the standalone pack behaves the same.
    DELAY_MS: 15000,
    LATE_OFF_RATIO: 0.75,        // hysteresis: once delayed, stay delayed until the deviation falls below this share of the threshold (no flicker around it)
    EARLY_MS: 60000,             // Early keeps its own, longer threshold: being a few seconds early is not worth announcing
    LATE_OFF_MS: 45000,          // hysteresis for Early (0.75 x EARLY_MS)
    SECS_COUNTDOWN: false,       // optional: count down in seconds for the last minute
    STALE_MS: 10000,             // live data not refreshed for this long: stop claiming live status (0 = off)
    ALT_MS: 4000,                // the status cell alternates between the word and the expected time at this pace, in step on every board
    PAGE_MS: 8000,
    AWAIT_MS: 180000,            // a schedule-only service this close to its time has no vehicle assigned yet: "awaiting live info"
    APPROACH_MS: 60000,
    DEPARTING_MS: 20000,
    KEY_TOL_MS: 20000,           // the most a service's scheduled time is allowed to move and still be the same row (MTR: ~5 s once, going from schedule-only to live); the same tolerance as the server's ServiceKey.TOLERANCE_MS. It is shrunk per route to half the gap to the neighbouring service, so two services are never merged (BL.tolFor)
    DEPART_EDGE_MS: 6000,        // a row that vanishes counts as departed only if it was live and within this of its expected departure when last seen
    DEPART_SLACK_MS: 3000
};

// Arrivals presets set BL_THEME.mode = "arrivals"; everything else (departure presets) is unchanged.
BL.isArr = function () { return BL_THEME.mode === "arrivals"; };
BL.title = function () { return BL.words(BL.isArr() ? "title_arr" : "title"); };
BL.words = function (key) {
    var langs = BL_THEME.langs, parts = [];
    for (var i = 0; i < langs.length; i++) parts.push(BL.STR[key][langs[i]] || BL.STR[key].en);
    return parts.join("|");
};
// the same suffix on every language of a bilingual string ("Retard|Delayed" + " +5" -> "Retard +5|Delayed +5")
BL.withSuffix = function (key, suffix) {
    var parts = BL.words(key).split("|");
    for (var i = 0; i < parts.length; i++) parts[i] += suffix;
    return parts.join("|");
};
BL.onColour = function (c) {
    var r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
    return (0.299 * r + 0.587 * g + 0.114 * b) > 150 ? 0x131313 : 0xFFFFFF;
};
BL.chip = function (ctx, s, xRight, y, w, h, bg) {
    BL.rect(ctx, xRight - w, y, w, h, bg);
    BL.text(ctx, s, xRight - w / 2, y + h * 0.1, w * 0.84, h * 0.8, BL.onColour(bg), "c", true);
};
BL.pad2 = function (n) { return (n < 10 ? "0" : "") + n; };
BL.hhmm = function (ms) { var d = new Date(ms); return BL.pad2(d.getHours()) + ":" + BL.pad2(d.getMinutes()); };

// ---------------------------------------------------------------- service model (Level 1)
// MTR reports arrival = scheduled + deviation, so scheduled = expected - deviation. Measured on MTR 4.0.5 (docs/evidence/design-proposals/schedule-probe):
// that value stays within 1 ms for a service while the expected time moves. A row is therefore keyed by (platform, route, departureIndex,
// scheduled time) and shows its scheduled time only; the expected time is shown separately (the status cell alternates with it).
// Rows are ordered by scheduled time and keep their slot until they depart. A row that merely vanishes is NEVER called cancelled or departed
// unless the departure can be established (see BL.departureEstablished). "Cancelled" is rendered only for an entry that explicitly carries
// cancelled === true. The BorderLink mod (optional) sets that: it publishes the operators' cancellations (passenger information only, never the
// physical train) under the JCM global-register key "borderlink.cancelled" (see BL.cancelList). Without the mod the key is absent and nothing changes.
BL.expOf = function (e) {            // expected departure, or on an arrivals board the expected arrival (MTR adds the deviation to both)
    return BL.isArr() ? (e.arrival > 0 ? e.arrival : e.departure) : (e.departure > 0 ? e.departure : e.arrival);
};
BL.schedOf = function (e) { return BL.expOf(e) - (isFinite(e.deviation) ? e.deviation : 0); };
BL.phase = function (now) { return Math.floor(now / BL.ALT_MS) % 2; };    // 0: word, 1: expected time (same on every block: derived from the clock)

// ---------------------------------------------------------------- settings and freshness (both optional; defaults above)
BL.CFG_KEY = "borderlink.config";
BL.readConfigRaw = function () {
    try { return Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS.get(BL.CFG_KEY); } catch (e) { return null; }
};
BL.cfgRaw = null;
BL.cfg = function () {               // re-reads the register text only when it changed
    var raw = null;
    try { raw = BL.readConfigRaw(); } catch (e0) { raw = null; }
    raw = (raw === null || raw === undefined) ? "" : String(raw);
    if (raw !== BL.cfgRaw) {
        BL.cfgRaw = raw;
        BL.DELAY_MS = 15000; BL.SECS_COUNTDOWN = false; BL.STALE_MS = 10000;   // defaults, then whatever the server published
        try {
            var o = raw ? JSON.parse(raw) : {};
            if (typeof o.delay_s === "number" && o.delay_s >= 1 && o.delay_s <= 600) BL.DELAY_MS = Math.round(o.delay_s * 1000);
            if (typeof o.secs === "boolean") BL.SECS_COUNTDOWN = o.secs;
            if (typeof o.stale_s === "number" && o.stale_s >= 0 && o.stale_s <= 300) BL.STALE_MS = Math.round(o.stale_s * 1000);
        } catch (e) { }
    }
};
// Freshness. The API has no "last updated" for arrivals, but MTR's client cache sets its server-clock offset (server time minus local time)
// from EVERY answer, so a changing value means an answer arrived. If it has not changed for STALE_MS the data is not being refreshed.
// Heuristic: it cannot prove freshness, and an offset that happened to repeat for the whole window would look stale; it is only used to stop
// claiming live status, never to invent one.
BL.readOffset = function () {
    try { return Number(Packages.org.mtr.mod.data.ArrivalsCacheClient.INSTANCE.getMillisOffset()); } catch (e) { return NaN; }
};
BL.fr = { off: NaN, at: 0, seen: false };
BL.stale = function (now) {
    if (!(BL.STALE_MS > 0)) return false;
    var off = BL.readOffset();
    if (!isFinite(off)) return false;                           // not readable: say nothing
    if (!BL.fr.seen) { BL.fr = { off: off, at: now, seen: true, changed: false }; return false; }
    if (off !== BL.fr.off) { BL.fr.off = off; BL.fr.at = now; BL.fr.changed = true; return false; }
    return now - BL.fr.at > BL.STALE_MS;
};
// Tolerance for treating two sightings of one route on one platform as the same service: the shared maximum, but never more than half the
// distance to the neighbouring service, so two separate services cannot be merged.
BL.tolFor = function (sched, others) {
    var gap = Infinity;
    for (var i = 0; i < others.length; i++) { var d = Math.abs(others[i] - sched); if (d > 0 && d < gap) gap = d; }
    return Math.max(1000, Math.min(BL.KEY_TOL_MS, gap / 2));
};

BL.newLedger = function () { return { recs: [], n: 0, lastNow: 0 }; };
BL.fallbackLedger = null;
BL.ledgerOf = function (state) {
    if (state && typeof state === "object") { if (!state.bl) state.bl = BL.newLedger(); return state.bl; }
    return BL.fallbackLedger || (BL.fallbackLedger = BL.newLedger());
};
BL.keys = function (e) {
    return { plat: e.platformId !== undefined ? String(e.platformId) : "p" + e.platformName,
             route: e.routeId !== undefined ? String(e.routeId) : "r" + e.routeName + "|" + e.destination,
             idx: e.departureIndex !== undefined ? String(e.departureIndex) : "-" };
};
BL.find = function (led, k, sched, tol, taken) {              // the NEAREST record of this service within tol, one that no other entry took this frame
    var best = null, bd = Infinity;
    for (var i = 0; i < led.recs.length; i++) {
        var r = led.recs[i];
        if (taken && taken[r.id]) continue;
        if (r.plat !== k.plat || r.route !== k.route || r.idx !== k.idx) continue;
        var d = Math.abs(r.sched - sched);
        if (d <= tol && d < bd) { best = r; bd = d; }
    }
    return best;
};
// A vanished row is a departure only when MTR's own rule explains it: it drops a row at the expected departure. So: it was live, it was
// within DEPART_EDGE_MS of that departure when last seen, the clock has now reached it, the feed is demonstrably alive (other rows still
// arrive), and it is not a terminating service (those go to the siding, they do not depart).
BL.departureEstablished = function (rec, now, feedAlive) {
    var e = rec.e;
    if (!feedAlive || e.terminating || !rec.wasRt || !e.realtime) return false;
    var dep = e.departure > 0 ? e.departure : e.arrival;
    return dep - rec.last <= BL.DEPART_EDGE_MS && now >= dep - BL.DEPART_SLACK_MS;
};
BL.holdMs = function () { return BL_THEME.departedHold === undefined ? 15000 : BL_THEME.departedHold; };

// Updates the ledger with this frame's entries (already filtered) and returns the visible, ordered, classified rows.
BL.track = function (led, entries, now) {
    if (now < led.lastNow - 10000) led.recs = [];                   // the clock went backwards: start again rather than trust old identities
    led.lastNow = now;
    var seen = {}, i, r, near = {};
    for (i = 0; i < entries.length; i++) { var kk = BL.keys(entries[i]); (near[kk.plat + "|" + kk.route] = near[kk.plat + "|" + kk.route] || []).push(BL.schedOf(entries[i])); }
    for (i = 0; i < entries.length; i++) {
        var e = entries[i], sched = BL.schedOf(e), k = BL.keys(e);
        r = BL.find(led, k, sched, BL.tolFor(sched, near[k.plat + "|" + k.route]), seen);
        if (!r) { r = { id: led.n++, plat: k.plat, route: k.route, idx: k.idx, sched: sched, first: now, late: false, early: false, wasRt: false, gone: 0, departed: false }; led.recs.push(r); }
        r.e = e; r.last = now; r.gone = 0; r.departed = false; seen[r.id] = true; r.cxTime = BL.cxTime(e);
        if (e.realtime) r.wasRt = true;
        var dev = isFinite(e.deviation) ? e.deviation : 0;
        if (e.realtime && isFinite(e.deviation)) {
            r.late = dev >= BL.DELAY_MS || (r.late && dev >= BL.DELAY_MS * BL.LATE_OFF_RATIO);
            r.early = !r.late && (dev <= -BL.EARLY_MS || (r.early && dev <= -BL.LATE_OFF_MS));
        } else { r.late = false; r.early = false; }
    }
    var alive = entries.length > 0, keep = [];
    for (i = 0; i < led.recs.length; i++) {
        r = led.recs[i];
        if (!seen[r.id] && !r.gone && r.hold) {                      // MTR dropped the row but the operator's cancellation still stands: keep drawing it from the ledger
            r.e = BL.asCancelled(r.e); r.last = now;
        } else if (!seen[r.id] && !r.gone) { r.gone = now; r.departed = BL.departureEstablished(r, now, alive); }
        if (r.gone && (!r.departed || BL.holdMs() <= 0 || now - r.gone > BL.holdMs())) continue;   // not shown any more
        keep.push(r);
    }
    led.recs = keep;
    var rows = [];
    for (i = 0; i < keep.length; i++) rows.push({ a: keep[i].e, c: BL.classify(keep[i], now), rec: keep[i] });
    rows.sort(function (x, y) {
        if (x.c.sched !== y.c.sched) return x.c.sched - y.c.sched;
        if (x.a.platformName !== y.a.platformName) return x.a.platformName < y.a.platformName ? -1 : 1;
        if (x.rec.route !== y.rec.route) return x.rec.route < y.rec.route ? -1 : 1;
        return x.rec.id - y.rec.id;
    });
    return rows;
};

// Pure: what a tracked service means right now. Never moves the scheduled time.
BL.classify = function (rec, now) {
    var e = rec.e, exp = BL.expOf(e), sched = rec.sched, rt = !!e.realtime, kind;
    var dev = isFinite(e.deviation) ? e.deviation : 0, late = 0;
    var arr = e.arrival > 0 ? e.arrival : exp;
    if (rec.gone) kind = "departed";
    else if (e.cancelled === true) kind = "cancelled";            // explicit confirmation only: set from the register (BL.collect), never inferred
    else if (!rt) kind = (sched - now <= BL.AWAIT_MS) ? "awaiting" : "sched";
    else if (!isFinite(e.deviation)) kind = "unknown";
    else if (rec.late) { kind = "delayed"; late = Math.max(1, Math.round(dev / 60000)); }   // minutes (>= 1); lateSec below keeps the exact seconds
    else if (rec.early) kind = "early";
    else kind = "on_time";
    // Delay and what the train is doing at the platform are separate facts: a late train that is boarding says both. `stage` is the platform state
    // (at / boarding / departing, "" otherwise); `kind` is the punctuality (delayed / on time / early) unless the train is at the platform and on time.
    var stage = "";
    if (kind !== "departed" && kind !== "cancelled" && rt && e.arrived === true && !e.departed) stage = BL.isArr() ? "at" : (exp - now <= BL.DEPARTING_MS ? "departing" : "boarding");     // arrived() is a clock test: only trusted while live
    if (stage && kind !== "delayed") kind = stage;
    else if ((kind === "on_time" || kind === "early") && rt && e.arrived !== true && arr - now <= BL.APPROACH_MS) kind = "approaching";
    var expected = (kind === "delayed" || kind === "early") ? exp : 0;
    var ref = (rt && isFinite(e.deviation)) ? exp : sched;           // what the countdown counts to: MTR's live prediction when there is one, else the timetable
    return { kind: kind, sched: sched, expected: expected, exp: exp, minutes: Math.max(0, Math.ceil((ref - now) / 60000)), secsLeft: Math.ceil((ref - now) / 1000),
             late: late, lateSec: kind === "delayed" ? Math.max(1, Math.round(dev / 1000)) : 0, at: kind === "at", stage: stage };
};

BL.statusColour = function (kind) {
    var c = BL_THEME.status;
    return kind === "on_time" || kind === "at" || kind === "boarding" ? c.on_time : kind === "delayed" || kind === "cancelled" ? c.delayed : kind === "early" || kind === "approaching" || kind === "departing" ? c.early : c.sched;
};

// ---------------------------------------------------------------- cancellations (Level 2, optional)
// The mod publishes the whole current set as JSON text: [{pl, rt, s, until, d, n, u, c, p, t}] = platform id and route id (strings: they are 64-bit),
// scheduled time (arrival - deviation, MTR's clock), the time its hold ends, destination, route name, route number, route colour, platform name,
// terminating. Anything unreadable is ignored: the board then shows exactly what MTR says.
BL.REG_KEY = "borderlink.cancelled";
BL.CX_TOL_MS = 20000;                // the server's own identity tolerance (ServiceKey.TOLERANCE_MS); the nearest service of the route wins
BL.readRegister = function () {      // the only place that touches the register (replaced by the tests)
    try { return Packages.com.lx862.mtrscripting.mod.impl.mtr.util.ante.ANTEGlobalRegisterJS.get(BL.REG_KEY); } catch (e) { return null; }
};
BL.cxRaw = null; BL.cxParsed = [];
BL.idStr = function (v) { var t = (typeof v === "string") ? v : null; return (t !== null && /^-?\d+$/.test(t)) ? t : null; };   // canonical decimal id string or null
BL.lossy = function (id) { return String(Number(id)); };       // what a Number-converted id looks like (only for the documented fallback)
// MTR ids are 64-bit. Rhino hands a Java long to a script as a double (digits above 2^53 are lost), so the exact id is read from the arrival's own
// JSON (org.mtr.* is open to PIDS scripts). Anything unreadable gives null and the match then degrades to the lossy comparison, never to a false exact one.
BL.exactIds = function (w) {
    try {
        var j = String(Packages.org.mtr.core.tool.Utilities.getJsonObjectFromData(w.arrivalResponse));
        var p = /"platformId":(-?\d+)/.exec(j), r = /"routeId":(-?\d+)/.exec(j);
        if (p && r) return { p: p[1], r: r[1] };
    } catch (e) { }
    return null;
};
BL.idsOf = function (e) { return (e && typeof e.ids === "function") ? e.ids() : null; };   // memoised per entry; only asked for while something is cancelled
BL.samePlat = function (c, e) { var x = BL.idsOf(e); return x ? x.p === c.pl : (e.platformId !== undefined && BL.lossy(c.pl) === String(e.platformId)); };
BL.sameRoute = function (c, e) { var x = BL.idsOf(e); return x ? x.r === c.rt : (e.routeId !== undefined && BL.lossy(c.rt) === String(e.routeId)); };
BL.cancelList = function (now) {
    var raw = null;
    try { raw = BL.readRegister(); } catch (e0) { raw = null; }
    if (raw === null || raw === undefined) { BL.cxRaw = null; BL.cxParsed = []; return []; }
    raw = String(raw);
    if (raw !== BL.cxRaw) {
        BL.cxRaw = raw; BL.cxParsed = [];
        try {
            var a = JSON.parse(raw);
            for (var i = 0; i < a.length; i++) {
                var o = a[i], pl = BL.idStr(o.pl), rt = BL.idStr(o.rt), sc = Number(o.s), un = Number(o.until);   // 64-bit ids stay exact decimal strings, never Numbers
                if (pl !== null && rt !== null && isFinite(sc) && isFinite(un)) BL.cxParsed.push({ pl: pl, rt: rt, s: sc, until: un, d: String(o.d || ""), n: String(o.n || ""), u: String(o.u || ""),
                    c: Number(o.c) || 0, p: String(o.p || ""), t: o.t === true, tol: isFinite(Number(o.tol)) && o.tol != null ? Math.max(1000, Math.min(BL.CX_TOL_MS, Number(o.tol))) : BL.CX_TOL_MS });
            }
        } catch (e) { BL.cxParsed = []; }
    }
    var out = [];
    for (var j = 0; j < BL.cxParsed.length; j++) if (BL.cxParsed[j].until > now) out.push(BL.cxParsed[j]);   // each entry ends by itself, whatever the connection does
    return out;
};
BL.cxTime = function (e) { return (e.arrival > 0 ? e.arrival : e.departure) - (isFinite(e.deviation) ? e.deviation : 0); };
// One rule for who is who (the same as ServiceKey.assign on the server): pair cancellations with entries one-to-one, nearest first, only on the
// same platform and route and only within min(20 s, half the distance to the neighbouring service) measured in each list on its own, so two
// services 12 s apart can be cancelled and reinstated independently and one cancellation never marks two rows. Returns, per entry, a cx index or -1.
BL.gapIn = function (items, i, timeOf) {
    var g = Infinity;
    for (var j = 0; j < items.length; j++) {
        if (j === i || !BL.samePlat(items[j], items[i]) || !BL.sameRoute(items[j], items[i])) continue;
        var d = Math.abs(timeOf(items[j]) - timeOf(items[i]));
        if (d > 0 && d < g) g = d;
    }
    return g;
};
BL.tolOf = function (gap) { return Math.max(1000, gap === Infinity ? BL.CX_TOL_MS : Math.min(BL.CX_TOL_MS, gap / 2)); };
BL.cxTolerance = function (cx, j) {
    var cap = cx[j].tol === undefined ? BL.CX_TOL_MS : cx[j].tol;
    return Math.min(cap, BL.tolOf(BL.gapIn(cx, j, function (x) { return x.s; })));
};
BL.assignCx = function (cx, es) {
    var out = [], pairs = [], i, j;
    for (i = 0; i < es.length; i++) out.push(-1);
    if (!cx.length) return out;
    var tc = [], te = [];
    for (j = 0; j < cx.length; j++) tc.push(BL.cxTolerance(cx, j));
    for (i = 0; i < es.length; i++) te.push((es[i].platformId === undefined || es[i].routeId === undefined) ? -1 : BL.tolOf(BL.gapIn(es, i, BL.cxTime)));
    for (i = 0; i < es.length; i++) {
        if (te[i] < 0) continue;
        for (j = 0; j < cx.length; j++) {
            if (!BL.samePlat(cx[j], es[i]) || !BL.sameRoute(cx[j], es[i])) continue;
            var d = Math.abs(cx[j].s - BL.cxTime(es[i]));
            if (d <= Math.min(tc[j], te[i])) pairs.push({ i: i, j: j, d: d });
        }
    }
    pairs.sort(function (x, y) { return x.d - y.d; });
    var takenC = {};
    for (var k = 0; k < pairs.length; k++) if (out[pairs[k].i] < 0 && !takenC[pairs[k].j]) { out[pairs[k].i] = pairs[k].j; takenC[pairs[k].j] = true; }
    return out;
};
BL.asCancelled = function (e) {
    var o = {}; for (var k in e) if (Object.prototype.hasOwnProperty.call(e, k)) o[k] = e[k];
    o.cancelled = true; return o;
};
BL.asStaleEntry = function (e) {
    var o = {}; for (var k in e) if (Object.prototype.hasOwnProperty.call(e, k)) o[k] = e[k];
    o.realtime = false; return o;
};
BL.ghost = function (c) {            // a cancelled service MTR does not list (it drops a row at its departure), drawn from what the operator's record kept
    return { platformId: c.pl, routeId: c.rt, ids: function () { return { p: c.pl, r: c.rt }; }, departureIndex: undefined, origin: null, arrived: false, destination: c.d, arrival: c.s, departure: c.s, deviation: 0,
             realtime: false, terminating: c.t, departed: false, routeName: c.n, routeNumber: c.u, routeColor: c.c, platformName: c.p, cancelled: true };
};

// Entries the board may show: departures boards leave out terminating trains (they do not depart); invalid times are dropped.
BL.collect = function (list, now, state) {
    BL.cfg();
    var out = [], led = BL.ledgerOf(state), cx = BL.cancelList(now), used = {}, plats = {}, i, j, stale = BL.stale(now), own = BL.assignCx(cx, list);
    for (i = 0; i < led.recs.length; i++) led.recs[i].hold = null;
    for (i = 0; i < list.length; i++) {
        var a = list[i], m = own[i];
        if (stale && a.realtime) a = BL.asStaleEntry(a);                  // live data is not being refreshed: do not claim live status
        if (m >= 0) { used[m] = true; a = BL.asCancelled(a); }
        if (a.departed && m < 0) continue;
        if (a.terminating && !BL.isArr()) continue;
        var exp = BL.expOf(a);
        if (!isFinite(exp) || exp <= 0) continue;
        var ax = cx.length ? BL.idsOf(a) : null;
        plats[ax ? ax.p : BL.lossy(a.platformId)] = true;     // exact where readable, else the lossy form (matched by BL.lossy below)
        out.push(a);
    }
    for (j = 0; j < cx.length; j++) {
        if (used[j]) continue;
        var c = cx[j], tracked = null, td = Infinity, ctol = BL.cxTolerance(cx, j);
        for (i = 0; i < led.recs.length; i++) {
            var r = led.recs[i];
            if (BL.samePlat(c, r.e) && BL.sameRoute(c, r.e) && r.cxTime !== undefined && !r.hold) {     // nearest record not already held by another cancellation
                var dd = Math.abs(r.cxTime - c.s);
                if (dd <= ctol && dd < td) { tracked = r; td = dd; }
            }
            if (BL.samePlat(c, r.e)) plats[BL.idsOf(r.e) ? BL.idsOf(r.e).p : BL.lossy(r.e.platformId)] = true;
        }
        if (tracked) { tracked.hold = c; if (tracked.gone) { tracked.gone = 0; tracked.departed = false; } continue; }           // seen before: the ledger keeps drawing it
        if (!(plats[c.pl] || plats[BL.lossy(c.pl)]) || (c.t && !BL.isArr())) continue;   // not this board's platform (a board only ever shows platforms it has seen)
        out.push(BL.ghost(c));
    }
    return BL.track(led, out, now);
};
BL.page = function (rows, perPage, now) {
    var pages = Math.max(1, Math.ceil(rows.length / perPage));
    var p = Math.floor(now / BL.PAGE_MS) % pages;
    return { rows: rows.slice(p * perPage, (p + 1) * perPage), page: p, pages: pages };
};

// Pure. The origin of a service = the first stop of its route, shown only when that is reliable: a non-circular route with at least two
// stops, this stop is not the first one, and the first stop is a different station. Otherwise null (the board then omits the column).
// stops = [{stationName}], idx = index of this platform in the route (-1 if unknown). Never falls back to the destination.
BL.originOf = function (circular, stops, idx) {
    if (circular && circular !== "NONE") return null;
    if (!stops || stops.length < 2 || !(idx > 0) || idx >= stops.length) return null;
    var o = String(stops[0].stationName || ""), here = String(stops[idx].stationName || "");
    return (o && o !== here) ? o : null;
};
BL.destText = function (a) { return BL.isArr() && a.terminating ? BL.words("terminates") : a.destination; };
BL.hasOrigin = function (rows) {
    if (!BL.isArr() || rows.length === 0) return false;
    for (var i = 0; i < rows.length; i++) if (!rows[i].a.origin) return false;
    return true;
};
BL.fromWrapper = function (w) {
    var origin = null;
    try {
        if (!BL.isArr()) throw new Error("origin not needed for departures");
        var r = w.route(), st = r.getPlatforms(), stops = [];
        for (var k = 0; k < st.size(); k++) stops.push({ stationName: String(st.get(k).getStationName()) });
        origin = BL.originOf(String(r.getCircularState()), stops, r.getPlatformIndex(w.platformId()));
    } catch (e) { origin = null; }
    var ids = {};
    try { ids.platformId = Number(w.platformId()); ids.routeId = Number(w.routeId()); ids.departureIndex = Number(w.departureIndex()); } catch (e2) { ids = {}; }
    var memo;
    return { platformId: ids.platformId, routeId: ids.routeId, departureIndex: ids.departureIndex,
             ids: function () { if (memo === undefined) memo = BL.exactIds(w); return memo; },
             origin: origin, arrived: (typeof w.arrived === "function") ? !!w.arrived() : undefined,
             destination: String(w.destination()), arrival: Number(w.arrivalTime()), departure: Number(w.departureTime()),
             deviation: Number(w.deviation()), realtime: !!w.realtime(), terminating: !!w.terminating(), departed: !!w.departed(),
             routeName: String(w.routeName()), routeNumber: String(w.routeNumber()), routeColor: Number(w.routeColor()),
             platformName: String(w.platformName()) };
};

BL.text = function (ctx, s, x, y, w, h, colour, align, bold) {
    var k = h / 9;
    var t = Text.create("bl").text(TextUtil.cycleString(s)).scale(k).size(w / k, 9).stretchXY().fontMC().color(colour).pos(x, y);
    if (align === "r") t = t.rightAlign(); else if (align === "c") t = t.centerAlign();
    if (bold) t = t.bold();
    t.draw(ctx);
};
BL.rect = function (ctx, x, y, w, h, colour) { Rect.create("bl").size(w, h).pos(x, y).color(colour).draw(ctx); };

// Time cell: always the scheduled time (it never moves with MTR's live prediction); the expected time lives in the status cell.
BL.timeCell = function (ctx, r, x, y, rowH, colW, anchor, bold) {
    var txtH = rowH * 0.56;
    BL.text(ctx, BL.hhmm(r.c.sched), x, y + (rowH - txtH) / 2, colW, txtH, BL_THEME.text, anchor, true);
};

// The status cell. Delayed and Early alternate (in step on every block) between the word and the expected time.
BL.hms = function (ms) { var d = new Date(ms); return BL.hhmm(ms) + ":" + BL.pad2(d.getSeconds()); };
BL.expText = function (c) { return Math.abs(c.expected - c.sched) < 120000 ? BL.hms(c.expected) : BL.hhmm(c.expected); };   // a small delay stays visible: the minute alone would not change
BL.lateAmount = function (c) { return c.lateSec < 60 ? c.lateSec + " " + BL.STR.sec[BL_THEME.langs[0]] : c.late + " " + BL.STR.min[BL_THEME.langs[0]]; };
BL.withSecs = function (key, n) {      // "Approche 20 s|Approaching 20 s": each language with its own unit
    var langs = BL_THEME.langs, parts = [];
    for (var i = 0; i < langs.length; i++) parts.push(BL.STR[key][langs[i]] || BL.STR[key].en);
    for (i = 0; i < langs.length; i++) parts[i] += " " + n + " " + (BL.STR.sec[langs[i]] || BL.STR.sec.en);
    return parts.join("|");
};
BL.stageKey = function (stage) { return stage === "at" ? "at_plat" : stage; };
// A delayed train that is at the platform: "Delayed +30 s · Boarding", each language with its own words
BL.withStage = function (text, c) {
    if (!c.stage) return text;
    var parts = text.split("|"), langs = BL_THEME.langs;
    for (var i = 0; i < parts.length; i++) parts[i] += " · " + (BL.STR[BL.stageKey(c.stage)][langs[i]] || BL.STR[BL.stageKey(c.stage)].en);
    return parts.join("|");
};
BL.statusText = function (c, now, short) {
    if (c.expected && BL.phase(now || Date.now()) === 1) return BL.withStage(BL.withSuffix("exp_s", " " + BL.expText(c)), c);
    if (c.kind === "delayed") return short ? "+" + BL.lateAmount(c) + (c.stage ? " " + BL.STR[BL.stageKey(c.stage)][BL_THEME.langs[0]] : "") : BL.withStage(BL.withSuffix("delayed", " +" + BL.lateAmount(c)), c);
    if (BL.SECS_COUNTDOWN && c.kind === "approaching" && c.secsLeft > 0 && c.secsLeft < 60) return short ? c.secsLeft + " " + BL.STR.sec[BL_THEME.langs[0]] : BL.withSecs("approaching", c.secsLeft);
    if (c.kind === "awaiting") return BL.words(short ? "awaiting_s" : "awaiting");
    if (c.kind === "at") return BL.words("at_plat");
    if (c.kind === "unknown" || c.kind === "sched" || c.kind === "on_time" || c.kind === "early" || c.kind === "approaching" ||
        c.kind === "boarding" || c.kind === "departing" || c.kind === "departed" || c.kind === "cancelled") return BL.words(c.kind);
    return BL.words("unknown");
};
// The text board-level when there is nothing to list. An empty feed cannot tell "no service" from "no data", so it says only that it awaits information.
BL.emptyText = function (short) { return short ? BL.words(BL.isArr() ? "none_arr" : "none") : BL.words("await_board"); };   // short form for narrow boards

// Stack position, set by the operator in the block's first custom message as "2/3" (slice 2 of a stack of 3). Default: a single board.
BL.stackOf = function (pids) {
    try {
        for (var i = 0; i < 4; i++) {
            var m = String(pids.getCustomMessage(i) || "").replace(/^\s+|\s+$/g, "");
            var mt = /^(\d+)\s*\/\s*(\d+)$/.exec(m);
            if (mt) { var k = parseInt(mt[1], 10), n = parseInt(mt[2], 10); if (k >= 1 && n >= k && n <= 6) return { k: k, n: n }; }
        }
    } catch (e) { }
    return { k: 1, n: 1 };
};

// ---------------------------------------------------------------- layouts (all measurements derive from W and H)
BL.drawWide = function (ctx, pids, rows, now, stack) {
    stack = stack || { k: 1, n: 1 };
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.02;
    var headH = H * 0.14, colH = H * 0.09, footH = H * 0.07;
    var avail = H - headH - colH - footH, per = H >= 90 ? 5 : 3;      // 1A is 186x60: three rows at ~9px text beat five at ~5px
    var rowH = avail / per, txtH = rowH * (per === 3 ? 0.62 : 0.56);
    BL.rect(ctx, 0, 0, W, H, T.bg);
    if (stack.k === 1) {
        BL.text(ctx, BL.title(), pad, headH * 0.16, W * 0.5, headH * 0.68, T.text, "l", true);
        BL.text(ctx, BL.hhmm(now), W - pad, headH * 0.16, W * 0.2, headH * 0.68, T.text, "r", true);
    } else {   // a continuation of the same table: every slice has identical row geometry, so the stack reads as one display
        BL.text(ctx, BL.title(), pad, headH * 0.2, W * 0.4, headH * 0.6, T.muted, "l");
        BL.text(ctx, stack.k + "/" + stack.n, W - pad, headH * 0.2, W * 0.1, headH * 0.6, T.muted, "r");
    }
    BL.rect(ctx, pad, headH, W - pad * 2, Math.max(0.4, H * 0.006), T.accent);
    var org = BL.hasOrigin(rows);
    // Two city names plus a status do not fit legibly side by side on a 186 px board, so when origins are known the one wide column
    // alternates every four seconds between "From <origin>" and "Towards <destination>" (the header changes with it).
    var showFrom = org && BL.phase(now) === 0;
    var x = { time: pad, route: W * 0.115, dest: W * 0.215, stat: W * 0.60, plat: W * 0.98 }, dw = W * 0.37;
    var yc = headH + colH * 0.15, hh = colH * 0.62;
    BL.text(ctx, BL.words("time"), x.time, yc, W * 0.1, hh, T.muted, "l");
    BL.text(ctx, BL.words("route"), x.route, yc, W * 0.09, hh, T.muted, "l");
    BL.text(ctx, showFrom ? BL.words("from") : (BL.isArr() ? BL.words("towards") : BL.words("dest")), x.dest, yc, dw, hh, T.muted, "l");
    BL.text(ctx, BL.words("status"), x.stat, yc, W * 0.27, hh, T.muted, "l");
    BL.text(ctx, BL.words("plat"), x.plat, yc, W * 0.10, hh, T.muted, "r");
    var cap = per * stack.n, pages = Math.max(1, Math.ceil(rows.length / cap));
    var page = Math.floor(now / BL.PAGE_MS) % pages;                  // from the clock, so every slice flips together
    var from = page * cap + (stack.k - 1) * per, shown = rows.slice(from, from + per);
    if (rows.length === 0 && stack.k === 1) BL.text(ctx, BL.emptyText(), pad, headH + colH + rowH * 0.2, W - pad * 2, txtH, T.muted, "l");
    for (var i = 0; i < shown.length; i++) {
        var r = shown[i], y = headH + colH + i * rowH, ty = y + (rowH - txtH) / 2;
        if ((from + i) % 2 === 1) BL.rect(ctx, pad, y, W - pad * 2, rowH, T.stripe);     // stripes follow the row number, so they continue across slices
        BL.timeCell(ctx, r, x.time, y, rowH, W * 0.1, "l", true);
        BL.rect(ctx, x.route, y + rowH * 0.18, W * 0.085, rowH * 0.64, T.badge(r.a.routeColor));
        BL.text(ctx, r.a.routeNumber || r.a.routeName, x.route + W * 0.004, ty, W * 0.077, txtH, T.badgeText, "l", true);
        BL.text(ctx, showFrom ? r.a.origin : BL.destText(r.a), x.dest, ty, dw, txtH, T.text, "l", true);
        BL.text(ctx, BL.statusText(r.c, now), x.stat, ty, W * 0.31, txtH, BL.statusColour(r.c.kind), "l");
        BL.chip(ctx, r.a.platformName, x.plat, y + rowH * 0.14, W * 0.05, rowH * 0.72, T.accent);
    }
    if (pages > 1 && stack.k === stack.n) BL.text(ctx, (page + 1) + "/" + pages, W - pad, H - footH * 0.95, W * 0.1, footH * 0.8, T.muted, "r");
};

// The small-board countdown counts down to the SCHEDULED time. A confirmed late service stops counting and says Delayed (alternating with the
// expected time) so the figure never jumps backwards; a service with no live data counts down on its schedule alone.
BL.countdown = function (c) {
    if (c.kind === "delayed") return "+" + BL.lateAmount(c) + (c.stage ? " " + BL.STR[BL.stageKey(c.stage)][BL_THEME.langs[0]] : "");
    if (c.kind === "departed") return BL.words("departed");
    if (c.kind === "cancelled") return BL.words("cancelled");
    if (c.kind === "at" || c.kind === "boarding" || c.kind === "departing") return BL.statusText(c, c.sched);
    if (BL.SECS_COUNTDOWN && c.secsLeft > 0 && c.secsLeft < 60 && c.kind !== "sched" && c.kind !== "awaiting") return c.secsLeft + " " + BL.STR.sec[BL_THEME.langs[0]];
    return c.minutes > 0 ? c.minutes + " " + BL.STR.min[BL_THEME.langs[0]] : BL.words("due");
};

BL.drawPortrait = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.07;
    BL.rect(ctx, 0, 0, W, H, T.bg);
    BL.text(ctx, BL.title(), pad, H * 0.02, W * 0.58, H * 0.05, T.muted, "l");
    BL.text(ctx, BL.hhmm(now), W - pad, H * 0.02, W * 0.3, H * 0.05, T.text, "r", true);
    BL.rect(ctx, pad, H * 0.085, W - pad * 2, Math.max(0.4, H * 0.004), T.accent);
    if (rows.length === 0) { BL.text(ctx, BL.emptyText(true), pad, H * 0.2, W - pad * 2, H * 0.05, T.muted, "l"); return; }
    var ni = 0;                                   // the featured "next" service is the first one that is still running; a cancelled one is listed below it
    while (ni < rows.length - 1 && rows[ni].c.kind === "cancelled") ni++;
    var n = rows[ni], rest = rows.slice(0, ni).concat(rows.slice(ni + 1));
    BL.text(ctx, BL.words(BL.isArr() ? "next_arr" : "next"), pad, H * 0.10, W - pad * 2, H * 0.04, T.muted, "l");
    BL.text(ctx, BL.destText(n.a), pad, H * 0.145, W - pad * 2, H * 0.085, T.text, "l", true);
    if (BL.isArr() && n.a.origin) BL.text(ctx, BL.withSuffix("from", " " + n.a.origin), pad, H * 0.485, W - pad * 2, H * 0.04, T.muted, "l");
    BL.text(ctx, BL.hhmm(n.c.sched), pad, H * 0.25, W * 0.4, H * 0.07, T.text, "l", true);      // the scheduled time never changes
    BL.text(ctx, BL.withSuffix("plat", " " + n.a.platformName), W - pad, H * 0.25, W * 0.5, H * 0.07, T.accent, "r", true);
    BL.text(ctx, BL.statusText(n.c, now), pad, H * 0.345, W - pad * 2, H * 0.05, BL.statusColour(n.c.kind), "l");
    BL.text(ctx, BL.countdown(n.c), pad, H * 0.41, W - pad * 2, H * 0.1, n.c.kind === "delayed" ? T.status.delayed : T.text, "l", true);
    BL.rect(ctx, pad, H * 0.55, W - pad * 2, Math.max(0.4, H * 0.003), T.muted);
    BL.text(ctx, BL.words("then"), pad, H * 0.565, W * 0.5, H * 0.035, T.muted, "l");
    for (var i = 1; i < Math.min(3, rows.length); i++) {
        var r = rest[i - 1], y = H * (0.61 + (i - 1) * 0.12);
        BL.text(ctx, BL.hhmm(r.c.sched), pad, y, W * 0.3, H * 0.05, T.text, "l", true);
        BL.text(ctx, BL.destText(r.a), pad + W * 0.32, y, W * 0.46, H * 0.05, T.text, "l");
        BL.chip(ctx, r.a.platformName, W - pad, y, W * 0.12, H * 0.05, T.accent);
        BL.text(ctx, BL.statusText(r.c, now, true), pad, y + H * 0.055, W - pad * 2, H * 0.035, BL.statusColour(r.c.kind), "l");
    }
};

BL.drawPlatform = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.03;
    BL.rect(ctx, 0, 0, W, H, T.bg);
    var per = H >= 14 ? 3 : 2, headH = H * 0.2, rowH = (H - headH) / per, txtH = rowH * 0.5;
    BL.text(ctx, BL.title(), pad, headH * 0.1, W * 0.5, headH * 0.75, T.muted, "l");
    BL.text(ctx, BL.hhmm(now), W - pad, headH * 0.1, W * 0.25, headH * 0.75, T.text, "r", true);
    var pg = BL.page(rows, per, now);
    if (pg.rows.length === 0) BL.text(ctx, BL.emptyText(W < 100), pad, headH + rowH * 0.25, W - pad * 2, txtH, T.muted, "l");
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], y = headH + i * rowH + (rowH - txtH) / 2;
        BL.text(ctx, BL.hhmm(r.c.sched), pad, y, W * 0.2, txtH, T.text, "l", true);
        BL.text(ctx, BL.destText(r.a), W * 0.27, y, W * 0.38, txtH, T.text, "l", true);
        var eta = r.c.expected && BL.phase(now) === 1 ? BL.withSuffix("exp_s", " " + BL.hhmm(r.c.expected)) : BL.countdown(r.c);
        BL.text(ctx, eta, W - pad, y, W * 0.3, txtH, BL.statusColour(r.c.kind), "r");
    }
};

// ---------------------------------------------------------------- RZD layouts (BL_THEME.layout === "rzd")
// After the RZD unified wayfinding guide (2013), section 5.3: a blue-grey frieze with the white information disc, the title in Russian
// with English beneath, a black clock box; a red band of column headings (Russian, English beneath); light alternating rows. The compact
// platform board keeps the frieze and band and shows its data as yellow-green LED text on black. Only fields MTR supplies are shown:
// no train category or origin column, and the delay column is empty when MTR has no real-time data.
BL.RZD = { frieze: 0x2B4859, band: 0xE8352B, row: 0xFFFFFF, rowAlt: 0xE4E7EA, ink: 0x1D2B36, led: 0xC6E83A, ledBg: 0x050705 };
BL.RZD_STR = {
    title: ["Отправление поездов", "Departures"], title_arr: ["Прибытие поездов", "Arrivals"],
    num: ["Номер поезда", "Train number"], dest: ["Назначение", "Destination"], dest_plat: ["Станция назначения", "Destination"],
    dep: ["Отправление", "Departs"], arr: ["Прибытие", "Arrives"], track: ["Путь", "Track"], delay: ["Опоздание (мин)", "Delay (min)"],
    delay_short: ["Опозд. (мин)", "Delay (min)"],
    plat_dep: ["Отправление поездов", "Departure trains"], plat_arr: ["Прибытие поездов", "Arriving trains"],
    none: ["Нет данных", "No data"]
};
BL.rzdPair = function (ctx, key, x, y, w, h, colour, align) {   // Russian above, English smaller beneath
    var t = BL.RZD_STR[key];
    BL.text(ctx, t[0], x, y, w, h * 0.58, colour, align, true);
    BL.text(ctx, t[1], x, y + h * 0.6, w, h * 0.36, colour, align, false);
};
BL.rzdDisc = function (ctx, cx, cy, r, fg, bg) {                // a stepped disc with a lower-case i
    BL.rect(ctx, cx - r * 0.42, cy - r, r * 0.84, r * 2, fg);
    BL.rect(ctx, cx - r * 0.78, cy - r * 0.72, r * 1.56, r * 1.44, fg);
    BL.rect(ctx, cx - r, cy - r * 0.42, r * 2, r * 0.84, fg);
    BL.rect(ctx, cx - r * 0.13, cy - r * 0.62, r * 0.26, r * 0.26, bg);
    BL.rect(ctx, cx - r * 0.13, cy - r * 0.22, r * 0.26, r * 0.86, bg);
};
BL.rzdDelay = function (r) {
    if (r.c.kind === "cancelled") return BL.words("cancelled");   // Отменён | Cancelled, in the delay column
    if (r.c.kind === "delayed") return r.c.lateSec < 60 ? r.c.lateSec + " " + BL.STR.sec[BL_THEME.langs[0]] : String(r.c.late);
    if (r.c.kind === "on_time" || r.c.kind === "early") return "0";
    return "";                                                    // no real-time data: say nothing rather than guess
};
BL.rzdOrder = function (rows) {                                 // RZD boards list trains by timetable, delay shown beside
    return rows.slice().sort(function (a, b) { return a.c.sched - b.c.sched; });
};
BL.rzdTrack = function (rows) {                                 // the header number only when every train shown uses that track
    if (rows.length === 0) return "";
    for (var i = 1; i < rows.length; i++) if (rows[i].a.platformName !== rows[0].a.platformName) return "";
    return rows[0].a.platformName;
};
BL.rzdClock = function (ctx, now, xRight, y, w, h) {
    BL.rect(ctx, xRight - w, y, w, h, 0x000000);
    BL.text(ctx, BL.hhmm(now), xRight - w / 2, y + h * 0.15, w * 0.86, h * 0.7, 0xFFFFFF, "c", true);
};

BL.drawRzdWide = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, Z = BL.RZD, pad = W * 0.015;
    var headH = H * 0.2, bandH = H * 0.13, per = H >= 40 ? 7 : 5, rowH = (H - headH - bandH) / per, txtH = rowH * 0.56;
    BL.rect(ctx, 0, 0, W, H, Z.row);
    BL.rect(ctx, 0, 0, W, headH, Z.frieze);
    var r = headH * 0.32;
    BL.rzdDisc(ctx, pad + r, headH / 2, r, 0xFFFFFF, Z.frieze);
    BL.rzdPair(ctx, BL.isArr() ? "title_arr" : "title", pad + r * 2 + W * 0.02, headH * 0.14, W * 0.6, headH * 0.74, 0xFFFFFF, "l");
    BL.rzdClock(ctx, now, W - pad, headH * 0.25, W * 0.11, headH * 0.5);
    BL.rect(ctx, 0, headH, W, bandH, Z.band);
    var x = { num: pad, dest: W * 0.19, time: W * 0.58, track: W * 0.73, delay: W - pad };
    var hy = headH + bandH * 0.1, hh = bandH * 0.8;
    BL.rzdPair(ctx, "num", x.num, hy, W * 0.16, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, "dest", x.dest, hy, W * 0.37, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, BL.isArr() ? "arr" : "dep", x.time, hy, W * 0.14, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, "track", x.track, hy, W * 0.08, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, "delay", x.delay, hy, W * 0.17, hh, 0xFFFFFF, "r");
    var top = headH + bandH, pg = BL.page(BL.rzdOrder(rows), per, now);
    for (var i = 0; i < per; i++) if (i % 2 === 1) BL.rect(ctx, 0, top + i * rowH, W, rowH, Z.rowAlt);
    if (pg.rows.length === 0) BL.rzdPair(ctx, "none", W / 2, top + rowH * 0.15, W * 0.5, rowH * 0.8, Z.ink, "c");
    for (var j = 0; j < pg.rows.length; j++) {
        var row = pg.rows[j], ty = top + j * rowH + (rowH - txtH) / 2;
        BL.text(ctx, row.a.routeNumber || row.a.routeName, x.num, ty, W * 0.16, txtH, Z.ink, "l", true);
        BL.text(ctx, BL.destText(row.a), x.dest, ty, W * 0.37, txtH, Z.ink, "l", true);
        BL.text(ctx, BL.hhmm(row.c.sched), x.time, ty, W * 0.13, txtH, Z.ink, "l", true);
        BL.text(ctx, row.a.platformName, x.track, ty, W * 0.08, txtH, Z.ink, "l", true);
        BL.text(ctx, BL.rzdDelay(row), x.delay, ty, W * 0.1, txtH, row.c.kind === "delayed" || row.c.kind === "cancelled" ? Z.band : Z.ink, "r", true);
    }
    if (pg.pages > 1) BL.text(ctx, (pg.page + 1) + "/" + pg.pages, W - pad, H - rowH * 0.45, W * 0.06, rowH * 0.4, Z.ink, "r");
};

BL.drawRzdPlatform = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, Z = BL.RZD, pad = W * 0.025;
    var headH = H * 0.34, bandH = H * 0.14, per = H >= 14 ? 3 : 2, rowH = (H - headH - bandH) / per, txtH = rowH * 0.6;
    BL.rect(ctx, 0, 0, W, H, Z.ledBg);
    BL.rect(ctx, 0, 0, W, headH, Z.frieze);
    var pg = BL.page(BL.rzdOrder(rows), per, now), track = BL.rzdTrack(pg.rows);
    if (track) {
        BL.text(ctx, "Путь", pad, headH * 0.1, W * 0.1, headH * 0.42, 0xFFFFFF, "l", false);
        BL.text(ctx, "Track", pad, headH * 0.56, W * 0.1, headH * 0.32, 0xFFFFFF, "l", false);
        BL.text(ctx, track, pad + W * 0.11, headH * 0.06, W * 0.12, headH * 0.88, 0xFFFFFF, "l", true);
    }
    BL.rzdPair(ctx, BL.isArr() ? "plat_arr" : "plat_dep", W - pad, headH * 0.1, W * 0.55, headH * 0.8, 0xFFFFFF, "r");
    BL.rect(ctx, 0, headH, W, bandH, Z.band);
    var x = { num: pad, dest: W * 0.25, time: W * 0.64, delay: W - pad }, hy = headH + bandH * 0.08, hh = bandH * 0.84;
    BL.rzdPair(ctx, "num", x.num, hy, W * 0.19, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, "dest_plat", x.dest, hy, W * 0.34, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, BL.isArr() ? "arr" : "dep", x.time, hy, W * 0.15, hh, 0xFFFFFF, "l");
    BL.rzdPair(ctx, "delay_short", x.delay, hy, W * 0.14, hh, 0xFFFFFF, "r");
    var top = headH + bandH;
    if (pg.rows.length === 0) BL.text(ctx, BL.RZD_STR.none[0], pad, top + rowH * 0.2, W * 0.5, txtH, Z.led, "l", true);
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], ty = top + i * rowH + (rowH - txtH) / 2;
        BL.text(ctx, r.a.routeNumber || r.a.routeName, x.num, ty, W * 0.19, txtH, Z.led, "l", true);
        BL.text(ctx, BL.destText(r.a), x.dest, ty, W * 0.36, txtH, Z.led, "l", true);
        BL.text(ctx, BL.hhmm(r.c.sched), x.time, ty, W * 0.15, txtH, Z.led, "l", true);
        BL.text(ctx, BL.rzdDelay(r), x.delay, ty, W * 0.12, txtH, Z.led, "r", true);
    }
};

// ---------------------------------------------------------------- MPS layouts (BL_THEME.layout === "mps", the Soviet Union, #106)
// A late-Soviet (1970s-1991) station of the Ministry of Railways (МПС СССР): an electromechanical split-flap board. Dark housing, a recessed flap
// window per cell with the horizontal split of the two flaps, painted ivory lettering, a crimson header with a gold rule, and on the platform a
// backlit opal-glass "ПУТЬ" lantern. References and the choice of period: docs/research/soviet-mps-boards-106.md. Same data rules as every
// layout: only what MTR supplies. The remarks cell is empty when nothing is known (no live data); no train category, no invented origin.
BL.MPS = { bg: 0x151719, frieze: 0x8A1B18, gold: 0xD9A938, bar: 0x25282D, flap: 0x212428, seam: 0x0F1113, ink: 0xF3ECD8, muted: 0xCFC6AE,
           amber: 0xF2BE4B, opal: 0xEFE1B6, opalInk: 0x181614, clock: 0x111315 };
BL.MPS_STR = {
    title: ["ОТПРАВЛЕНИЕ ПОЕЗДОВ", "USSR Railways · Departures"], title_arr: ["ПРИБЫТИЕ ПОЕЗДОВ", "USSR Railways · Arrivals"],
    badge: "МПС СССР", num: ["№ ПОЕЗДА", "Train"], dest: ["СТАНЦИЯ НАЗНАЧЕНИЯ", "Destination"], orig: ["СТАНЦИЯ ОТПРАВЛЕНИЯ", "Origin"],
    dep: ["ОТПРАВЛ.", "Departs"], arr: ["ПРИБЫТИЕ", "Arrives"], track: ["ПУТЬ", "Track"], rem: ["ПРИМЕЧАНИЕ", "Remarks"],
    none: ["НЕТ ДАННЫХ", "No data"], plat_dep: "ОТПРАВЛЕНИЕ ПОЕЗДОВ", plat_arr: "ПРИБЫТИЕ ПОЕЗДОВ"
};
BL.mpsRemark = function (c, short) {          // { t: text, hot: lit amber } - empty text when MTR gives no basis for a remark
    switch (c.kind) {
        case "delayed": return { t: (short ? "+" + c.late + " М" : "ОПОЗД. +" + c.late + " МИН") + (c.stage ? (short ? " " : " · ") + (c.stage === "boarding" ? "ПОСАДКА" : c.stage === "departing" ? (short ? "ОТПР." : "ОТПРАВЛ.") : "НА ПУТИ") : ""), hot: true };
        case "boarding": return { t: "ПОСАДКА", hot: true };
        case "departing": return { t: short ? "ОТПРАВЛ." : "ОТПРАВЛЯЕТСЯ", hot: true };
        case "approaching": return { t: short ? "ПРИБЫВ." : "ПРИБЫВАЕТ", hot: true };
        case "at": return { t: "НА ПУТИ", hot: true };
        case "on_time": return { t: short ? "ПО РАСП." : "ПО РАСПИСАНИЮ", hot: false };
        case "early": return { t: "РАНЬШЕ", hot: false };
        case "departed": return { t: short ? "УШЁЛ" : "ОТПРАВИЛСЯ", hot: false };
        case "cancelled": return { t: "ОТМЕНЁН", hot: true };
        default: return { t: "", hot: false };   // scheduled-only, awaiting, unknown: say nothing rather than guess
    }
};
BL.mpsPair = function (ctx, key, x, y, w, h, colour, align) {   // Russian caps above, English smaller beneath
    var t = BL.MPS_STR[key];
    BL.text(ctx, t[0], x, y, w, h * 0.58, colour, align, true);
    BL.text(ctx, t[1], x, y + h * 0.62, w, h * 0.34, BL.MPS.muted, align, false);
};
BL.mpsFlap = function (ctx, x, y, w, h) {                       // one recessed flap window with the seam between its two flaps
    BL.rect(ctx, x, y, w, h, BL.MPS.flap);
    BL.rect(ctx, x, y + h * 0.49, w, Math.max(0.3, h * 0.03), BL.MPS.seam);
};
BL.mpsText = function (ctx, s, x, y, w, h, colour, align) { BL.text(ctx, s, x, y + h * 0.16, w, h * 0.68, colour, align, true); };

BL.drawMpsWide = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, M = BL.MPS, pad = W * 0.016, arr = BL.isArr(), org = arr && BL.hasOrigin(rows);
    var headH = H * 0.2, bandH = H * 0.13, per = H >= 40 ? 4 : 3, top = headH + bandH + H * 0.012, rowH = (H - top - H * 0.02) / per;
    BL.rect(ctx, 0, 0, W, H, M.bg);
    BL.rect(ctx, 0, 0, W, headH, M.frieze);
    BL.rect(ctx, 0, headH - Math.max(0.4, H * 0.012), W, Math.max(0.4, H * 0.012), M.gold);
    var bw = W * 0.135, bh = headH * 0.62, bx = pad, by = headH * 0.14;                  // the framed МПС СССР badge
    BL.rect(ctx, bx, by, bw, bh, M.gold);
    BL.rect(ctx, bx + W * 0.004, by + H * 0.008, bw - W * 0.008, bh - H * 0.016, M.frieze);
    BL.text(ctx, BL.MPS_STR.badge, bx + bw / 2, by + bh * 0.2, bw * 0.84, bh * 0.6, M.gold, "c", true);
    var tx = bx + bw + W * 0.018, tt = BL.MPS_STR[arr ? "title_arr" : "title"];
    BL.text(ctx, tt[0], tx, headH * 0.08, W * 0.5, headH * 0.46, M.ink, "l", true);
    BL.text(ctx, tt[1], tx, headH * 0.57, W * 0.42, headH * 0.26, M.muted, "l");
    var cw = W * 0.125, ch = headH * 0.6, cx = W - pad - cw, cy = headH * 0.14;          // the clock: its own flap window
    BL.rect(ctx, cx, cy, cw, ch, M.clock);
    BL.rect(ctx, cx, cy + ch * 0.49, cw, Math.max(0.3, H * 0.008), M.seam);
    BL.text(ctx, BL.hhmm(now), cx + cw / 2, cy + ch * 0.12, cw * 0.84, ch * 0.76, M.ink, "c", true);
    BL.rect(ctx, 0, headH, W, bandH, M.bar);
    var x = { num: pad, stn: W * 0.16, time: W * 0.56, trk: W * 0.71, rem: W * 0.805 }, ww = { num: W * 0.135, stn: W * 0.385, time: W * 0.135, trk: W * 0.08, rem: W - pad - W * 0.805 };
    var hy = headH + bandH * 0.08, hh = bandH * 0.84;
    BL.mpsPair(ctx, "num", x.num, hy, ww.num, hh, M.ink, "l");
    BL.mpsPair(ctx, org ? "orig" : "dest", x.stn, hy, ww.stn, hh, M.ink, "l");
    BL.mpsPair(ctx, arr ? "arr" : "dep", x.time, hy, ww.time, hh, M.ink, "l");
    BL.mpsPair(ctx, "track", x.trk + ww.trk / 2, hy, ww.trk, hh, M.ink, "c");
    BL.mpsPair(ctx, "rem", W - pad, hy, ww.rem, hh, M.ink, "r");
    var pg = BL.page(rows, per, now);
    if (pg.rows.length === 0) { BL.mpsPair(ctx, "none", W * 0.5, top + rowH * 0.1, W * 0.4, rowH * 0.8, M.muted, "c"); return; }
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], fh = rowH * 0.84, fy = top + i * rowH + (rowH - fh) / 2, rem = BL.mpsRemark(r.c);
        for (var k in x) BL.mpsFlap(ctx, x[k], fy, ww[k] - W * 0.004, fh);
        BL.mpsText(ctx, r.a.routeNumber || r.a.routeName, x.num + W * 0.006, fy, ww.num - W * 0.014, fh, M.ink, "l");
        BL.mpsText(ctx, org ? r.a.origin : BL.destText(r.a), x.stn + W * 0.006, fy, ww.stn - W * 0.014, fh, M.ink, "l");
        BL.mpsText(ctx, BL.hhmm(r.c.sched), x.time + W * 0.006, fy, ww.time - W * 0.014, fh, M.ink, "l");
        BL.mpsText(ctx, r.a.platformName, x.trk + ww.trk / 2, fy, ww.trk - W * 0.012, fh, M.amber, "c");
        if (rem.t) BL.mpsText(ctx, rem.t, W - pad - W * 0.008, fy, ww.rem - W * 0.02, fh, rem.hot ? M.amber : M.muted, "r");
    }
    if (pg.pages > 1) BL.text(ctx, (pg.page + 1) + "/" + pg.pages, W - pad, H - H * 0.02 - rowH * 0.0, W * 0.05, H * 0.02, M.muted, "r");
};

BL.drawMpsPlatform = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, M = BL.MPS, arr = BL.isArr(), per = H >= 14 ? 3 : 2;
    var pg = BL.page(BL.rzdOrder(rows), per, now), track = BL.rzdTrack(pg.rows), lamp = track && W >= 60;
    BL.rect(ctx, 0, 0, W, H, M.bg);
    var rx = W * 0.015;
    if (lamp) {                                                                   // backlit opal-glass lantern: the track number, only when every row shares it
        var lw = W * 0.2;
        BL.rect(ctx, rx, H * 0.07, lw, H * 0.86, M.opal);
        BL.text(ctx, BL.MPS_STR.track[0], rx + lw / 2, H * 0.1, lw * 0.84, H * 0.2, M.opalInk, "c", true);
        BL.text(ctx, track, rx + lw / 2, H * 0.33, lw * 0.8, H * 0.55, M.opalInk, "c", true);
        rx += lw + W * 0.02;
    }
    var rw = W - rx - W * 0.015, headH = H * 0.26;
    BL.rect(ctx, rx, H * 0.06, rw, headH, M.frieze);
    BL.rect(ctx, rx, H * 0.06 + headH - Math.max(0.3, H * 0.018), rw, Math.max(0.3, H * 0.018), M.gold);
    BL.text(ctx, BL.MPS_STR[arr ? "plat_arr" : "plat_dep"], rx + rw * 0.02, H * 0.06 + headH * 0.12, rw * 0.62, headH * 0.64, M.ink, "l", true);
    BL.text(ctx, BL.hhmm(now), rx + rw * 0.98, H * 0.06 + headH * 0.12, rw * 0.22, headH * 0.64, M.gold, "r", true);
    var top = H * 0.06 + headH + H * 0.03, rowH = (H * 0.94 - top) / per;
    if (pg.rows.length === 0) BL.mpsText(ctx, BL.MPS_STR.none[0], rx + rw * 0.02, top, rw * 0.6, rowH, M.muted, "l");
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], fh = rowH * 0.84, fy = top + i * rowH + (rowH - fh) / 2, rem = BL.mpsRemark(r.c, true);
        BL.mpsFlap(ctx, rx, fy, rw, fh);
        BL.mpsText(ctx, r.a.routeNumber || r.a.routeName, rx + rw * 0.015, fy, rw * 0.17, fh, M.ink, "l");
        BL.mpsText(ctx, BL.destText(r.a), rx + rw * 0.2, fy, rw * 0.44, fh, M.ink, "l");
        BL.mpsText(ctx, BL.hhmm(r.c.sched), rx + rw * 0.66, fy, rw * 0.15, fh, M.ink, "l");
        if (rem.t) BL.mpsText(ctx, rem.t, rx + rw * 0.985, fy, rw * 0.16, fh, rem.hot ? M.amber : M.muted, "r");
    }
};

BL.render = function (ctx, pids, list, now, state) {
    var rows = BL.collect(list, now, state), ratio = pids.width / pids.height;
    var rzd = BL_THEME.layout === "rzd", mps = BL_THEME.layout === "mps";
    if ((BL_THEME.force === "wide" && pids.width >= pids.height) || (ratio >= 2.5 && pids.height >= 20)) {
        if (rzd) BL.drawRzdWide(ctx, pids, rows, now); else if (mps) BL.drawMpsWide(ctx, pids, rows, now); else BL.drawWide(ctx, pids, rows, now, BL.stackOf(pids));
    } else if (pids.height > pids.width) BL.drawPortrait(ctx, pids, rows, now);
    else (rzd ? BL.drawRzdPlatform : mps ? BL.drawMpsPlatform : BL.drawPlatform)(ctx, pids, rows, now);
};

function create(ctx, state, pids) {}
function render(ctx, state, pids) {
    var list = [], arr = pids.arrivals(), n = arr.length();
    for (var i = 0; i < n; i++) list.push(BL.fromWrapper(arr.get(i)));
    BL.render(ctx, pids, list, Date.now(), state);
}
function dispose(ctx, state, pids) {}
