// BorderLink station PA controller for Joban Client Mod (JCM 2.3+) scripted PIDS blocks.
// Plays positional borderlink_announce:<lang>.<cue> audio strictly from live MTR ArrivalWrapper data:
//   - Never plays for scheduled-only (!realtime) or departed entries.
//   - Never plays 'welcome' on arrival passport-control presets (avoids double-welcome with BorderLink ENTRY gates).
//   - Fires platform_changed only when the exact same live service (routeId:departureIndex) switches platformName,
//     or when an operator explicitly sets custom message PA:PLATFORM_CHANGE:<routeNumber> for a live service.
//   - Enforces sequential bilingual playback + station-wide anti-overlap cooldown across blocks sharing scope.

var BL_PA_HUB = (typeof GlobalRegister !== "undefined" && GlobalRegister !== null) ? GlobalRegister : null;
var BL_PA_LOCAL = {};

var BL_MIN_MS = 60000;
var BL_DELAY_THRESHOLD_MS = 2 * BL_MIN_MS;
var BL_DELAY_REARM_MS = 5 * BL_MIN_MS;
var BL_LOOKAHEAD_MS = 15 * BL_MIN_MS;
var BL_DEP_WINDOW_MIN_MS = 25000;
var BL_DEP_WINDOW_MAX_MS = 180000;
var BL_ARR_WINDOW_MIN_MS = -15000;
var BL_ARR_WINDOW_MAX_MS = 35000;
var BL_LANG_GAP_MS = 1800;
var BL_SEQUENCE_COOLDOWN_MS = 18000;
var BL_URGENT_GAP_MS = 1500;
var BL_TTL_MS = 45 * BL_MIN_MS;

function blStationKey(pids) {
    try {
        if (pids.station && pids.station() !== null && pids.station() !== undefined) {
            var st = pids.station();
            if (st.getId) return "st:" + String(st.getId());
            if (st.getName) return "st:" + String(st.getName());
        }
    } catch (e) {}
    try {
        if (pids.getTargetPlatformIds) {
            var ids = pids.getTargetPlatformIds();
            if (ids && ids.size && ids.size() > 0) {
                var parts = [];
                for (var i = 0; i < ids.size(); i++) parts.push(String(ids.getLong ? ids.getLong(i) : ids.get(i)));
                parts.sort();
                return "pl:" + parts.join(",");
            }
        }
    } catch (e2) {}
    try {
        if (pids.blockPos && pids.blockPos()) {
            var p = pids.blockPos();
            var bx = typeof p.x === "function" ? p.x() : p.x;
            var bz = typeof p.z === "function" ? p.z() : p.z;
            return "chunk:" + Math.floor(Number(bx || 0) / 64) + ":" + Math.floor(Number(bz || 0) / 64);
        }
    } catch (e3) {}
    return "station:default";
}

function blStationState(key) {
    var mapKey = "borderlink_pa:" + key;
    if (BL_PA_HUB && typeof BL_PA_HUB.get === "function" && typeof BL_PA_HUB.put === "function") {
        var existing = BL_PA_HUB.get(mapKey);
        if (!existing) {
            existing = { busyUntil: 0, cooldownUntil: 0, queue: [], announced: {}, platforms: {}, lastCue: "", lastAt: 0 };
            BL_PA_HUB.put(mapKey, existing);
        }
        return existing;
    }
    if (!BL_PA_LOCAL[mapKey]) {
        BL_PA_LOCAL[mapKey] = { busyUntil: 0, cooldownUntil: 0, queue: [], announced: {}, platforms: {}, lastCue: "", lastAt: 0 };
    }
    return BL_PA_LOCAL[mapKey];
}

function blPrune(st, now) {
    var k;
    for (k in st.announced) {
        if (Object.prototype.hasOwnProperty.call(st.announced, k) && now - st.announced[k].at > BL_TTL_MS) {
            delete st.announced[k];
        }
    }
    for (k in st.platforms) {
        if (Object.prototype.hasOwnProperty.call(st.platforms, k) && now - st.platforms[k].at > BL_TTL_MS) {
            delete st.platforms[k];
        }
    }
}

function blServiceKey(a) {
    var rid = a.routeId ? Number(a.routeId()) : 0;
    var depIdx = a.departureIndex ? Number(a.departureIndex()) : -1;
    if (rid !== 0 && depIdx >= 0) return String(rid) + ":" + String(depIdx);
    var rn = String((a.routeNumber && a.routeNumber()) || (a.routeName && a.routeName()) || "");
    var sched = Number(a.departureTime()) - Number(a.deviation ? a.deviation() : 0);
    if (!rn) return "";
    return rn + "@" + String(Math.round(sched / 1000));
}

function blClipMs(soundId) {
    var suffix = String(soundId).replace("borderlink_announce:voice.", "");
    if (typeof BL_CLIP_MS === "object" && BL_CLIP_MS && BL_CLIP_MS[suffix]) {
        return BL_CLIP_MS[suffix];
    }
    return 6500;
}

function blCustomTags(pids) {
    var tags = { international: false, safety: false, platformChanges: {} };
    if (!pids || typeof pids.getCustomMessage !== "function") return tags;
    var rows = pids.rows || 4;
    for (var i = 0; i < rows; i++) {
        var raw = String(pids.getCustomMessage(i) || "").trim();
        if (!raw) continue;
        var upper = raw.toUpperCase();
        if (upper.indexOf("PA:INTERNATIONAL") >= 0) tags.international = true;
        if (upper.indexOf("PA:SAFETY") >= 0) tags.safety = true;
        var m = upper.match(/PA:PLATFORM_CHANGE:([A-Z0-9_-]+)/);
        if (m && m[1]) tags.platformChanges[m[1]] = true;
    }
    return tags;
}

function blEnqueueSequence(st, langs, cue, tagKey, urgent, now, extraMeta) {
    if (!langs || !langs.length) return false;
    st.announced[tagKey] = { at: now, dev: (extraMeta && extraMeta.dev) || 0, pl: (extraMeta && extraMeta.pl) || "" };
    for (var i = 0; i < langs.length; i++) {
        var soundId = "borderlink_announce:voice." + langs[i] + "." + cue;
        var item = { soundId: soundId, cue: cue, lang: langs[i], urgent: !!urgent, firstInSeq: i === 0, lastInSeq: i === langs.length - 1 };
        if (urgent) {
            st.queue.splice(i, 0, item);
        } else {
            st.queue.push(item);
        }
    }
    return true;
}

function blEvaluateTriggers(st, preset, pids, now) {
    var list = pids.arrivals ? pids.arrivals() : null;
    if (!list) return { liveCount: 0, nextText: "NO LIVE DATA" };
    var n = list.length ? list.length() : 0;
    var tags = blCustomTags(pids);
    var liveCount = 0;
    var nextText = "STANDBY";

    for (var i = 0; i < n; i++) {
        var a = list.get(i);
        if (!a || (a.departed && a.departed())) continue;
        if (!a.realtime || !a.realtime()) continue;

        var sk = blServiceKey(a);
        if (!sk) continue;
        liveCount++;

        var arrEta = Number(a.arrivalTime()) - now;
        var depEta = Number(a.departureTime()) - now;
        var dev = Number(a.deviation ? a.deviation() : 0);
        var pl = String((a.platformName && a.platformName()) || "").trim();
        var rnum = String((a.routeNumber && a.routeNumber()) || "").trim().toUpperCase();
        var dest = TextUtil.cycleString(String((a.destination && a.destination()) || ""));

        if (liveCount === 1) {
            var mins = Math.max(0, Math.round((preset.mode === "arrivals" ? arrEta : depEta) / BL_MIN_MS));
            nextText = (dest || rnum || "SERVICE") + (pl ? " · PL " + pl : "") + " · " + mins + "M";
        }

        // 1. Verified platform change (highest priority: live platform switch on identical serviceId, or explicit operator tag for a live service)
        var rid = a.routeId ? Number(a.routeId()) : 0;
        var depIdx = a.departureIndex ? Number(a.departureIndex()) : -1;
        var strictRunId = rid !== 0 && depIdx >= 0;
        var prevPl = st.platforms[sk];
        var switched = strictRunId && prevPl && prevPl.pl && pl && prevPl.pl !== pl;
        var taggedChange = rnum && tags.platformChanges[rnum];
        if (pl) st.platforms[sk] = { pl: pl, at: now };

        if ((switched || taggedChange) && Math.min(arrEta, depEta) <= BL_LOOKAHEAD_MS) {
            var pcKey = sk + ":platform_changed:" + pl;
            if (!st.announced[pcKey]) {
                blEnqueueSequence(st, preset.langs, "platform_changed", pcKey, true, now, { pl: pl });
            }
        }

        // 2. Real-time delay >= 2 minutes within lookahead window
        var refEta = preset.mode === "arrivals" ? arrEta : depEta;
        if (dev >= BL_DELAY_THRESHOLD_MS && refEta >= -30000 && refEta <= BL_LOOKAHEAD_MS) {
            var dlKey = sk + ":service_delayed";
            var prevDl = st.announced[dlKey];
            if (!prevDl || dev - prevDl.dev >= BL_DELAY_REARM_MS) {
                blEnqueueSequence(st, preset.langs, "service_delayed", dlKey, false, now, { dev: dev });
            }
        }

        // 3. Mode-specific border control announcements (never 'welcome' on arrivals — avoids double-welcome with ENTRY gates)
        if (preset.mode === "departures" && !(a.terminating && a.terminating())) {
            if (depEta >= BL_DEP_WINDOW_MIN_MS && depEta <= BL_DEP_WINDOW_MAX_MS) {
                var depKey = sk + ":departure_passport_control";
                if (!st.announced[depKey]) {
                    blEnqueueSequence(st, preset.langs, "departure_passport_control", depKey, false, now, null);
                }
            } else if (tags.international && depEta > BL_DEP_WINDOW_MAX_MS && depEta <= 6 * BL_MIN_MS) {
                var intKey = sk + ":international_service";
                if (!st.announced[intKey]) {
                    blEnqueueSequence(st, preset.langs, "international_service", intKey, false, now, null);
                }
            }
            if (tags.safety && arrEta >= 0 && arrEta <= 45000) {
                var safKey = sk + ":platform_safety";
                if (!st.announced[safKey]) {
                    blEnqueueSequence(st, preset.langs, "platform_safety", safKey, false, now, null);
                }
            }
        } else if (preset.mode === "arrivals") {
            var arrivedNow = (a.arrived && a.arrived()) || (arrEta >= BL_ARR_WINDOW_MIN_MS && arrEta <= BL_ARR_WINDOW_MAX_MS);
            if (arrivedNow) {
                var arrKey = sk + ":arrival_passport_control";
                if (!st.announced[arrKey]) {
                    blEnqueueSequence(st, preset.langs, "arrival_passport_control", arrKey, false, now, null);
                }
            }
        }
    }
    return { liveCount: liveCount, nextText: nextText };
}

function blPumpAudio(ctx, pids, st, now) {
    var isKey = (!pids || typeof pids.isKeyBlock !== "function") ? true : !!pids.isKeyBlock();
    if (!isKey || !st.queue.length) return;

    var head = st.queue[0];
    if (now < st.busyUntil) return;
    if (head.firstInSeq && !head.urgent && now < st.cooldownUntil) return;

    st.queue.shift();
    var dur = blClipMs(head.soundId);
    st.busyUntil = now + dur + (head.lastInSeq ? BL_URGENT_GAP_MS : BL_LANG_GAP_MS);
    if (head.lastInSeq) {
        st.cooldownUntil = now + dur + BL_SEQUENCE_COOLDOWN_MS;
    }
    st.lastCue = head.lang.toUpperCase() + " · " + head.cue.replace(/_/g, " ").toUpperCase();
    st.lastAt = now;

    var sm = (ctx && typeof ctx.soundManager === "function") ? ctx.soundManager()
        : (ctx && typeof ctx.getSoundManager === "function") ? ctx.getSoundManager() : null;
    if (sm && typeof sm.playSound === "function") {
        var pos = (pids && typeof pids.blockPos === "function") ? pids.blockPos() : null;
        sm.playSound(head.soundId, pos, 1.0, 1.0);
    }
}

function blDrawStatus(pids, preset, st, summary, now) {
    var W = pids.width, H = pids.height;
    Rect.create().pos(0, 0).size(W, H).color(preset.bg).draw();
    var barH = Math.max(1.5, Math.min(4, H * 0.16));
    var active = now < st.busyUntil;
    Rect.create().pos(0, 0).size(W, barH).color(active ? preset.live : preset.accent).draw();

    var pad = Math.max(1.5, W * 0.03);
    var availW = Math.max(4, W - pad * 2);
    var langBadge = preset.langs.join("/").toUpperCase();

    if (H <= 14) {
        var sc = Math.min(0.55, (H - barH - 1.5) / 9);
        var line = active ? ("PA LIVE · " + st.lastCue) : ("PA " + preset.code + " [" + langBadge + "] · " + summary.nextText);
        Text.create().text(line).pos(pad, barH + 0.8).size(availW / sc, 9).scale(sc).stretchXY().color(preset.text).draw();
        return;
    }

    var hScale = Math.min(0.75, Math.max(0.38, H * 0.026));
    var y1 = barH + Math.max(1.5, H * 0.06);
    var title = "PA " + preset.code + " · " + (preset.mode === "arrivals" ? "ARRIVALS" : "DEPARTURES") + " [" + langBadge + "]";
    Text.create().text(title).pos(pad, y1).size(availW / hScale, 9).scale(hScale).stretchXY().bold().color(preset.text).draw();

    var bScale = Math.min(0.68, Math.max(0.34, H * 0.022));
    var y2 = y1 + 9 * hScale + Math.max(1.5, H * 0.06);
    var cueLine = active ? ("PLAYING: " + st.lastCue) : (st.queue.length > 0 ? ("QUEUED (" + st.queue.length + ")") : "PA READY");
    if (y2 + 9 * bScale <= H - 0.5) {
        Text.create().text(cueLine).pos(pad, y2).size(availW / bScale, 9).scale(bScale).stretchXY().color(active ? preset.live : preset.accent).draw();
    }

    var y3 = y2 + 9 * bScale + Math.max(1.2, H * 0.05);
    if (y3 + 9 * bScale <= H - 0.5) {
        Text.create().text(summary.nextText).pos(pad, y3).size(availW / bScale, 9).scale(bScale).stretchXY().color(preset.muted).draw();
    }
}

function render(ctx, state, pids) {
    var now = Date.now();
    var stKey = blStationKey(pids);
    var st = blStationState(stKey);
    blPrune(st, now);

    var isKey = (!pids || typeof pids.isKeyBlock !== "function") ? true : !!pids.isKeyBlock();
    var summary = isKey ? blEvaluateTriggers(st, BL_PA_PRESET, pids, now) : { liveCount: 0, nextText: "LINKED SPEAKER" };
    blPumpAudio(ctx, pids, st, now);
    blDrawStatus(pids, BL_PA_PRESET, st, summary, now);
}
