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
        min:     { en: "min", fr: "min", de: "Min", ru: "мин" }
    },
    // Real-time deviation within +-ON_TIME_MS counts as on time (handoff rule).
    ON_TIME_MS: 60000,
    PAGE_MS: 5000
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

// Pure: what an entry means right now. e = {arrival, departure, deviation, realtime, terminating}
BL.classify = function (e, now) {
    // expected departure, or in an arrivals board the expected arrival (MTR adds the deviation to its times)
    var dep = BL.isArr() ? (e.arrival > 0 ? e.arrival : e.departure) : (e.departure > 0 ? e.departure : e.arrival);
    var known = e.realtime && isFinite(e.deviation);
    var sched = dep - (known ? e.deviation : 0);
    var minutes = Math.max(0, Math.ceil((dep - now) / 60000));     // never negative
    var kind, late = 0;
    if (!e.realtime) kind = "sched";
    else if (!known) kind = "unknown";
    else if (e.deviation > BL.ON_TIME_MS) { kind = "delayed"; late = Math.round(e.deviation / 60000); }
    else if (e.deviation < -BL.ON_TIME_MS) kind = "early";
    else kind = "on_time";
    var at = BL.isArr() && !e.departed && e.arrived === true;
    return { kind: kind, sched: sched, expected: dep, minutes: minutes, late: late, at: at };
};

BL.statusColour = function (kind) {
    var c = BL_THEME.status;
    return kind === "on_time" ? c.on_time : kind === "delayed" ? c.delayed : kind === "early" ? c.early : c.sched;
};

// Pure: departures only (a terminating train is not a boarding departure), already departed ones dropped, paged.
BL.collect = function (list, now) {
    var out = [];
    for (var i = 0; i < list.length; i++) {
        var a = list[i];
        if (a.departed) continue;
        if (a.terminating && !BL.isArr()) continue;
        var dep = BL.isArr() ? (a.arrival > 0 ? a.arrival : a.departure) : (a.departure > 0 ? a.departure : a.arrival);
        if (!isFinite(dep) || dep <= 0) continue;
        out.push({ a: a, c: BL.classify(a, now) });
    }
    out.sort(function (a, b) { return a.c.expected - b.c.expected; });
    return out;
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
    return { origin: origin, arrived: (typeof w.arrived === "function") ? !!w.arrived() : undefined,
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

// Time cell. On time / scheduled / early: one time. Delayed (as on German station monitors): the planned time small and struck through,
// the expected time beneath it in the delay colour. Box width is the text's own width (about 0.5 em per digit) so the strike-through fits it.
BL.timeCell = function (ctx, r, x, y, rowH, colW, anchor, bold) {
    var T = BL_THEME, txtH = rowH * 0.56;
    if (r.c.kind !== "delayed") { BL.text(ctx, BL.hhmm(r.c.kind === "early" ? r.c.expected : r.c.sched), x, y + (rowH - txtH) / 2, colW, txtH, T.text, anchor, true); return; }
    var sh = rowH * 0.36, sw = Math.min(colW, sh * 2.6), eh = rowH * 0.5, top = y + rowH * 0.03;
    var sx = anchor === "r" ? x - sw : x;
    BL.text(ctx, BL.hhmm(r.c.sched), x, top, sw, sh, T.muted, anchor, false);
    BL.rect(ctx, sx, top + sh * 0.52, sw, Math.max(0.25, sh * 0.09), T.muted);
    BL.text(ctx, BL.hhmm(r.c.expected), x, top + sh + rowH * 0.04, colW, eh, T.status.delayed, anchor, true);
};

BL.statusText = function (c) {
    if (c.at) return BL.words("at_plat");
    if (c.kind === "delayed") return BL.withSuffix("delayed", " +" + c.late + " min");
    return BL.words(c.kind);
};

// ---------------------------------------------------------------- layouts (all measurements derive from W and H)
BL.drawWide = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.02;
    var headH = H * 0.14, colH = H * 0.09, footH = H * 0.07;
    var avail = H - headH - colH - footH, per = H >= 90 ? 5 : 3;      // 1A is 186x60: three rows at ~9px text beat five at ~5px
    var rowH = avail / per, txtH = rowH * (per === 3 ? 0.62 : 0.56);
    BL.rect(ctx, 0, 0, W, H, T.bg);
    BL.text(ctx, BL.title(), pad, headH * 0.16, W * 0.5, headH * 0.68, T.text, "l", true);
    BL.text(ctx, BL.hhmm(now), W - pad, headH * 0.16, W * 0.2, headH * 0.68, T.text, "r", true);
    BL.rect(ctx, pad, headH, W - pad * 2, Math.max(0.4, H * 0.006), T.accent);
    var org = BL.hasOrigin(rows);
    // Two city names plus a status do not fit legibly side by side on a 186 px board, so when origins are known the one wide column
    // alternates every four seconds between "From <origin>" and "Towards <destination>" (the header changes with it).
    var showFrom = org && (Math.floor(now / 4000) % 2 === 0);
    var x = { time: pad, route: W * 0.115, dest: W * 0.215, stat: W * 0.60, plat: W * 0.98 }, dw = W * 0.37;
    if (org) dw = W * 0.37;
    var yc = headH + colH * 0.15, hh = colH * 0.62;
    BL.text(ctx, BL.words("time"), x.time, yc, W * 0.1, hh, T.muted, "l");
    BL.text(ctx, BL.words("route"), x.route, yc, W * 0.09, hh, T.muted, "l");
    BL.text(ctx, showFrom ? BL.words("from") : (BL.isArr() ? BL.words("towards") : BL.words("dest")), x.dest, yc, dw, hh, T.muted, "l");
    BL.text(ctx, BL.words("status"), x.stat, yc, W * 0.27, hh, T.muted, "l");
    BL.text(ctx, BL.words("plat"), x.plat, yc, W * 0.10, hh, T.muted, "r");
    var pg = BL.page(rows, per, now);
    if (pg.rows.length === 0) BL.text(ctx, BL.words(BL.isArr() ? "none_arr" : "none"), pad, headH + colH + rowH * 0.2, W - pad * 2, txtH, T.muted, "l");
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], y = headH + colH + i * rowH, ty = y + (rowH - txtH) / 2;
        if (i % 2 === 1) BL.rect(ctx, pad, y, W - pad * 2, rowH, T.stripe);
        BL.timeCell(ctx, r, x.time, y, rowH, W * 0.1, "l", true);
        BL.rect(ctx, x.route, y + rowH * 0.18, W * 0.085, rowH * 0.64, T.badge(r.a.routeColor));
        BL.text(ctx, r.a.routeNumber || r.a.routeName, x.route + W * 0.004, ty, W * 0.077, txtH, T.badgeText, "l", true);
        BL.text(ctx, showFrom ? r.a.origin : BL.destText(r.a), x.dest, ty, dw, txtH, T.text, "l", true);
        BL.text(ctx, BL.statusText(r.c), x.stat, ty, W * 0.31, txtH, BL.statusColour(r.c.kind), "l");
        BL.chip(ctx, r.a.platformName, x.plat, y + rowH * 0.14, W * 0.05, rowH * 0.72, T.accent);
    }
    if (pg.pages > 1) BL.text(ctx, (pg.page + 1) + "/" + pg.pages, W - pad, H - footH * 0.95, W * 0.1, footH * 0.8, T.muted, "r");
};

BL.drawPortrait = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.07;
    BL.rect(ctx, 0, 0, W, H, T.bg);
    BL.text(ctx, BL.title(), pad, H * 0.02, W * 0.58, H * 0.05, T.muted, "l");
    BL.text(ctx, BL.hhmm(now), W - pad, H * 0.02, W * 0.3, H * 0.05, T.text, "r", true);
    BL.rect(ctx, pad, H * 0.085, W - pad * 2, Math.max(0.4, H * 0.004), T.accent);
    if (rows.length === 0) { BL.text(ctx, BL.words(BL.isArr() ? "none_arr" : "none"), pad, H * 0.2, W - pad * 2, H * 0.05, T.muted, "l"); return; }
    var n = rows[0];
    BL.text(ctx, BL.words(BL.isArr() ? "next_arr" : "next"), pad, H * 0.10, W - pad * 2, H * 0.04, T.muted, "l");
    BL.text(ctx, BL.destText(n.a), pad, H * 0.145, W - pad * 2, H * 0.085, T.text, "l", true);
    if (BL.isArr() && n.a.origin) BL.text(ctx, BL.withSuffix("from", " " + n.a.origin), pad, H * 0.485, W - pad * 2, H * 0.04, T.muted, "l");
    if (n.c.kind === "delayed") {
        BL.text(ctx, BL.hhmm(n.c.sched), pad, H * 0.235, W * 0.2, H * 0.03, T.muted, "l");
        BL.rect(ctx, pad, H * 0.2495, W * 0.2, Math.max(0.25, H * 0.0025), T.muted);
        BL.text(ctx, BL.hhmm(n.c.expected), pad, H * 0.27, W * 0.4, H * 0.06, T.status.delayed, "l", true);
    } else BL.text(ctx, BL.hhmm(n.c.kind === "early" ? n.c.expected : n.c.sched), pad, H * 0.25, W * 0.4, H * 0.07, T.text, "l", true);
    BL.text(ctx, BL.withSuffix("plat", " " + n.a.platformName), W - pad, H * 0.25, W * 0.5, H * 0.07, T.accent, "r", true);
    BL.text(ctx, BL.statusText(n.c), pad, H * 0.345, W - pad * 2, H * 0.05, BL.statusColour(n.c.kind), "l");
    BL.text(ctx, n.c.minutes > 0 ? n.c.minutes + " " + BL.STR.min[BL_THEME.langs[0]] : BL.words("due"), pad, H * 0.41, W - pad * 2, H * 0.1, T.text, "l", true);
    BL.rect(ctx, pad, H * 0.55, W - pad * 2, Math.max(0.4, H * 0.003), T.muted);
    BL.text(ctx, BL.words("then"), pad, H * 0.565, W * 0.5, H * 0.035, T.muted, "l");
    for (var i = 1; i < Math.min(3, rows.length); i++) {
        var r = rows[i], y = H * (0.61 + (i - 1) * 0.12);
        BL.text(ctx, BL.hhmm(r.c.sched), pad, y, W * 0.3, H * 0.05, T.text, "l", true);
        BL.text(ctx, BL.destText(r.a), pad + W * 0.32, y, W * 0.46, H * 0.05, T.text, "l");
        BL.chip(ctx, r.a.platformName, W - pad, y, W * 0.12, H * 0.05, T.accent);
        BL.text(ctx, BL.statusText(r.c), pad, y + H * 0.055, W - pad * 2, H * 0.035, BL.statusColour(r.c.kind), "l");
    }
};

BL.drawPlatform = function (ctx, pids, rows, now) {
    var W = pids.width, H = pids.height, T = BL_THEME, pad = W * 0.03;
    BL.rect(ctx, 0, 0, W, H, T.bg);
    var per = H >= 14 ? 3 : 2, headH = H * 0.2, rowH = (H - headH) / per, txtH = rowH * 0.5;
    BL.text(ctx, BL.title(), pad, headH * 0.1, W * 0.5, headH * 0.75, T.muted, "l");
    BL.text(ctx, BL.hhmm(now), W - pad, headH * 0.1, W * 0.25, headH * 0.75, T.text, "r", true);
    var pg = BL.page(rows, per, now);
    if (pg.rows.length === 0) BL.text(ctx, BL.words(BL.isArr() ? "none_arr" : "none"), pad, headH + rowH * 0.25, W - pad * 2, txtH, T.muted, "l");
    for (var i = 0; i < pg.rows.length; i++) {
        var r = pg.rows[i], y = headH + i * rowH + (rowH - txtH) / 2;
        BL.text(ctx, BL.hhmm(r.c.sched), pad, y, W * 0.2, txtH, T.text, "l", true);
        BL.text(ctx, BL.destText(r.a), W * 0.27, y, W * 0.38, txtH, T.text, "l", true);
        var eta = r.c.kind === "delayed" ? "+" + r.c.late + " min" : (r.c.minutes > 0 ? r.c.minutes + " " + BL.STR.min[T.langs[0]] : BL.words("due"));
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
    if (r.c.kind === "delayed") return String(r.c.late);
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
        BL.text(ctx, BL.rzdDelay(row), x.delay, ty, W * 0.1, txtH, row.c.kind === "delayed" ? Z.band : Z.ink, "r", true);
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

BL.render = function (ctx, pids, list, now) {
    var rows = BL.collect(list, now), ratio = pids.width / pids.height;
    var rzd = BL_THEME.layout === "rzd";
    if ((BL_THEME.force === "wide" && pids.width >= pids.height) || (ratio >= 2.5 && pids.height >= 20)) (rzd ? BL.drawRzdWide : BL.drawWide)(ctx, pids, rows, now);
    else if (pids.height > pids.width) BL.drawPortrait(ctx, pids, rows, now);
    else (rzd ? BL.drawRzdPlatform : BL.drawPlatform)(ctx, pids, rows, now);
};

function create(ctx, state, pids) {}
function render(ctx, state, pids) {
    var list = [], arr = pids.arrivals(), n = arr.length();
    for (var i = 0; i < n; i++) list.push(BL.fromWrapper(arr.get(i)));
    BL.render(ctx, pids, list, Date.now());
}
function dispose(ctx, state, pids) {}
