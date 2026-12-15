#!/usr/bin/env node
// Logic and layout tests for resourcepacks/borderlink-pids, run against a mock of JCM's script API (Text/Rect/TextUtil/pids).
// This proves the script's data handling and that every draw call stays inside the board; it is NOT an in-game test.
// Usage: node scripts/pids/test_board.js [--dump out.json]
const fs = require("fs"), path = require("path"), vm = require("vm"), assert = require("assert");
const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-pids", "assets", "borderlink_pids");
const THEMES = fs.readdirSync(path.join(PACK, "scripts", "themes")).filter(f => f.endsWith(".js"));

function sandbox(calls) {
  const mk = (kind) => ({ create() { const o = { kind, _: { x: 0, y: 0, w: 0, h: 0, scale: 1, align: "l", colour: 0 } };
    o.text = s => (o._.text = s, o); o.scale = k => (o._.scale = k, o); o.size = (w, h) => (o._.w = w, o._.h = h, o); o.pos = (x, y) => (o._.x = x, o._.y = y, o);
    o.color = c => (o._.colour = c, o); for (const n of ["stretchXY", "fontMC", "bold"]) o[n] = () => o;
    o.rightAlign = () => (o._.align = "r", o); o.centerAlign = () => (o._.align = "c", o);
    o.draw = () => { calls.push({ kind, ...o._ }); }; return o; } });
  const ctx = { Text: mk("text"), Rect: mk("rect"), TextUtil: { cycleString: s => String(s).split("|")[0] }, Resources: { id: s => s }, Date,
    include: id => vm.runInContext(fs.readFileSync(path.join(PACK, id.replace("borderlink_pids:", "")), "utf8"), ctx), console };
  return vm.createContext(ctx);
}
const w = (o) => ({ destination: () => o.dest, arrivalTime: () => o.arr, departureTime: () => o.dep, deviation: () => o.dev, realtime: () => o.rt,
  terminating: () => !!o.term, departed: () => false, routeName: () => o.rn || "", routeNumber: () => o.num || "", routeColor: () => o.col || 0x1E88E5, platformName: () => o.pl });
const NOW = Date.UTC(2026, 0, 1, 14, 30, 0), MIN = 60000;
const mkPids = (W, H, entries) => ({ width: W, height: H, arrivals: () => ({ length: () => entries.length, get: i => w(entries[i]) }) });
const E = (dest, depMin, devMin, rt, pl, extra) => Object.assign({ dest, arr: NOW + depMin * MIN, dep: NOW + depMin * MIN, dev: devMin * MIN, rt, pl, num: "RE" + pl }, extra || {});

const scenarios = {
  mixed: [E("Strasbourg", 8, 0, true, "2"), E("Paris", 12, 5, true, "1"), E("Metz", 15, 0, false, "3"), E("Strasbourg", 20, -3, true, "2"), E("Strasbourg", 23, 0, true, "2")],
  terminatingOnly: [E("Here", 3, 0, true, "1", { term: true })],
  many: Array.from({ length: 13 }, (_, i) => E("Ziel " + i, 3 + i, 0, true, String(1 + i % 4))),
  empty: [],
  longName: [E("Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogogoch", 4, 12, true, "10")],
};
const layouts = { wide: [128, 32], portrait: [16, 32], platform: [64, 12], platformSmall: [32, 8] };
const dump = {};

for (const theme of THEMES) for (const [lname, [W, H]] of Object.entries(layouts)) for (const [sname, entries] of Object.entries(scenarios)) {
  const calls = [], c = sandbox(calls);
  vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", theme), "utf8"), c);
  const realNow = Date.now; Date.now = () => NOW;
  try { c.render({}, {}, mkPids(W, H, entries)); } finally { Date.now = realNow; }
  const tag = `${theme}/${lname}/${sname}`;
  assert(calls.length > 2, tag + ": draws something");
  for (const d of calls) {
    const tw = d.kind === "text" ? d.w * d.scale : d.w, th = d.kind === "text" ? 9 * d.scale : d.h;
    const x0 = d.align === "r" ? d.x - tw : d.align === "c" ? d.x - tw / 2 : d.x;
    assert(x0 >= -0.01 && x0 + tw <= W + 0.01 && d.y >= -0.01 && d.y + th <= H + 0.01, `${tag}: ${d.kind} "${d.text || ""}" out of bounds (${x0.toFixed(1)},${d.y.toFixed(1)} ${tw.toFixed(1)}x${th.toFixed(1)} on ${W}x${H})`);
    if (d.kind === "text" && d.text) {   // squeeze: first language, approx 0.5 em advance per char; stretchXY compresses to the box, never below 55%
      const first = String(d.text).split("|")[0], need = first.length * 0.5 * th;
      if (sname !== "longName") assert(need <= tw / 0.55 + 0.01, `${tag}: "${first}" needs too much squeeze (${need.toFixed(1)} > ${(tw / 0.55).toFixed(1)})`);
    }
  }
  dump[tag] = { W, H, theme: theme.replace(".js", ""), calls };
}

// ---- pure logic
const c0 = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "fra.js"), "utf8"), c0);
const BL = vm.runInContext("BL", c0);
const mk = (dep, dev, rt, term) => ({ arrival: dep, departure: dep, deviation: dev, realtime: rt, terminating: !!term, departed: false });
assert.strictEqual(BL.classify(mk(NOW + 5 * MIN, 0, true), NOW).kind, "on_time");
assert.strictEqual(BL.classify(mk(NOW + 5 * MIN, 59 * 1000, true), NOW).kind, "on_time", "within 60 s is on time");
assert.strictEqual(BL.classify(mk(NOW + 5 * MIN, 61 * 1000, true), NOW).kind, "delayed");
assert.strictEqual(BL.classify(mk(NOW + 5 * MIN, -90 * 1000, true), NOW).kind, "early");
assert.strictEqual(BL.classify(mk(NOW + 5 * MIN, 9 * MIN, false), NOW).kind, "sched", "schedule-only never says on time");
const d = BL.classify(mk(NOW + 8 * MIN, 3 * MIN, true), NOW);
assert.strictEqual(d.late, 3); assert.strictEqual(d.sched, NOW + 5 * MIN, "scheduled = expected - deviation"); assert.strictEqual(d.expected, NOW + 8 * MIN);
assert.strictEqual(BL.classify(mk(NOW - 2 * MIN, 0, true), NOW).minutes, 0, "no negative countdown");
assert.strictEqual(BL.collect([mk(NOW + MIN, 0, true, true)], NOW).length, 0, "terminating trains are not departures");
assert.strictEqual(BL.classify(mk(NOW + MIN, NaN, true), NOW).kind, "unknown", "missing deviation must not report on time");
// Replay of real MTR 4.0.5 rows (docs/evidence/transit-boards/arrivals-log-excerpt.txt, 15 Dec 2026): MTR/JCM hand the script `deviation` in
// MILLISECONDS (ArrivalWrapper.deviation() returns ArrivalResponse.getDeviation() unchanged). The harness logged 135, 136, 124 and 135 seconds.
for (const secs of [135, 136, 124, 135]) {
  const live = BL.classify(mk(NOW + 3 * MIN, secs * 1000, true), NOW);
  assert.strictEqual(live.kind, "delayed", `a live deviation of ${secs} s is delayed`);
  assert.strictEqual(live.late, 2, `${secs} s reads as +2 min`);
}
assert.strictEqual(BL.classify(mk(NOW + 3 * MIN, 1000, true), NOW).kind, "on_time", "the live 0-1 s rows are on time");
assert.strictEqual(BL.classify(mk(NOW + 3 * MIN, 0, false), NOW).kind, "sched", "the live realtime=false rows are schedule-only, never on time");

assert.strictEqual(BL.collect([mk(NaN, 0, true)], NOW).length, 0, "invalid departure time is omitted");
assert.strictEqual(BL.collect([mk(NOW + 5 * MIN, 0, true), mk(NOW + MIN, 0, true)], NOW)[0].c.expected, NOW + MIN, "sort by expected departure");

const rows = Array.from({ length: 12 }, (_, i) => i);
const p0 = BL.page(rows, 5, NOW), p1 = BL.page(rows, 5, NOW + 5000);
assert.strictEqual(p0.pages, 3); assert.notDeepStrictEqual(p0.rows, p1.rows); assert.deepStrictEqual(BL.page(rows, 5, NOW + 100).rows, p0.rows, "stable within a page interval");
assert.strictEqual(BL.words("on_time").split("|").length, 2, "FRA: two languages");
assert.strictEqual(vm.runInContext("BL_THEME.langs.join()", c0), "fr,en");
{ // RZD layout: timetable order, track number only when shared, empty delay without real-time data
  const cr = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "rus.js"), "utf8"), cr);
  const R = vm.runInContext("BL", cr), row = (sched, pl, kind, late) => ({ a: { platformName: pl }, c: { sched, kind, late } });
  assert.deepStrictEqual(R.rzdOrder([row(5, "1"), row(2, "1")]).map(r => r.c.sched), [2, 5]);
  assert.strictEqual(R.rzdTrack([row(1, "2"), row(2, "2")]), "2");
  assert.strictEqual(R.rzdTrack([row(1, "2"), row(2, "1")]), "");
  assert.strictEqual(R.rzdDelay(row(1, "1", "delayed", 7)), "7");
  assert.strictEqual(R.rzdDelay(row(1, "1", "sched")), "");
  assert.strictEqual(R.rzdDelay(row(1, "1", "unknown")), "");
}
{ // Russian-first board: every string has Russian, and the Russian title leads
  const cr = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "rus.js"), "utf8"), cr);
  const BR = vm.runInContext("BL", cr);
  for (const k of Object.keys(BR.STR)) assert(BR.STR[k].ru, "board string " + k + " has no Russian");
  assert.strictEqual(BR.words("title"), "Отправление|Departures");
}
assert.strictEqual(BL.statusText({ kind: "delayed", late: 5, expected: NOW + 5 * MIN }).split("|").every(x => x.includes("+5 min")), true, "delay shown in every language");
{ // a delayed row draws the planned time AND the expected time, with a strike-through rect between them
  const calls = [], cc = sandbox(calls); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "deu.js"), "utf8"), cc);
  const rn = Date.now; Date.now = () => NOW; cc.render({}, {}, mkPids(128, 32, [E("Paris", 12, 5, true, "1")])); Date.now = rn;
  const times = calls.filter(d => d.kind === "text" && /^\d\d:\d\d$/.test(d.text)).map(d => d.text);
  assert.strictEqual(times.length, 3, "clock + planned + expected"); assert(times.includes(BL.hhmm(NOW + 7 * MIN)) && times.includes(BL.hhmm(NOW + 12 * MIN)));
}
assert.strictEqual(BL.withSuffix("plat", " 2"), "Voie 2|Gleis 2".replace("Gleis", "Platform"), "platform number on every language");
// JCM 2.3.0 reads exactly jsblock:joban_custom_resources.json; a copy in this pack's own namespace is never loaded (verified in a real client with JCM)
assert(!fs.existsSync(path.join(PACK, "joban_custom_resources.json")), "the definition file must not sit in the pack's own namespace, JCM would not read it");
const cj = JSON.parse(fs.readFileSync(path.join(PACK, "..", "jsblock", "joban_custom_resources.json"), "utf8")).pids_images;
assert.strictEqual(cj.length, THEMES.length); assert.strictEqual(new Set(cj.map(p => p.id)).size, cj.length);
for (const p of cj) for (const f of p.scriptFiles) assert(fs.existsSync(path.join(PACK, f.replace("borderlink_pids:", ""))), "missing " + f);

// ---- arrivals mode (dedicated presets *_arr.js); departure themes must behave exactly as before
{
  const ca = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "fra_arr.js"), "utf8"), ca);
  const A = vm.runInContext("BL", ca);
  const ar = (arr, dev, rt, term, extra) => Object.assign({ arrival: arr, departure: arr + 30000, deviation: dev, realtime: rt, terminating: !!term, departed: false }, extra || {});
  assert.strictEqual(vm.runInContext("BL_THEME.mode", ca), "arrivals");
  assert.strictEqual(vm.runInContext("BL_THEME.mode", c0), "departures");
  assert.strictEqual(A.collect([ar(NOW + MIN, 0, true, true)], NOW).length, 1, "terminating services ARE arrivals");
  assert.strictEqual(A.collect([ar(NOW + MIN, 0, true), Object.assign(ar(NOW + 2 * MIN, 0, true), { departed: true })], NOW).length, 1, "already departed are dropped");
  const c = A.classify(ar(NOW + 8 * MIN, 3 * MIN, true), NOW);
  assert.strictEqual(c.expected, NOW + 8 * MIN, "expected ARRIVAL time, not departure"); assert.strictEqual(c.sched, NOW + 5 * MIN); assert.strictEqual(c.late, 3);
  assert.strictEqual(A.classify(ar(NOW + MIN, 0, true), NOW).at, false);
  assert.strictEqual(A.classify(ar(NOW - MIN, 0, true), NOW).at, false, "elapsed ETA alone does not prove a train is at the platform");
  assert.strictEqual(A.classify(ar(NOW - MIN, 0, true, false, { arrived: true }), NOW).at, true, "arrived and not departed = at platform");
  assert.strictEqual(A.classify(ar(NOW + 5 * MIN, 0, false), NOW).kind, "sched", "schedule-only never says on time");
  assert.strictEqual(A.statusText(A.classify(ar(NOW - MIN, 0, true, false, { arrived: true }), NOW)).split("|").length, 2);
  assert.strictEqual(A.destText({ terminating: true, destination: "Here" }).includes("Terminus"), true, "terminating shows 'terminates here', not a destination");
  assert.strictEqual(c0 && BL.destText({ terminating: true, destination: "X" }), "X", "departure boards unchanged");
  // origin: never the destination, never guessed
  const stops = [{ stationName: "Paris" }, { stationName: "Metz" }, { stationName: "Strasbourg" }];
  assert.strictEqual(A.originOf("NONE", stops, 1), "Paris");
  assert.strictEqual(A.originOf("NONE", stops, 0), null, "first stop: the service starts here, no origin");
  assert.strictEqual(A.originOf("CLOCKWISE", stops, 1), null, "circular routes have no origin");
  assert.strictEqual(A.originOf("NONE", stops, -1), null, "unknown platform index");
  assert.strictEqual(A.originOf("NONE", [{ stationName: "A" }], 0), null);
  assert.strictEqual(A.originOf("NONE", [{ stationName: "A" }, { stationName: "A" }], 1), null, "same station: omit");
  assert.strictEqual(A.hasOrigin([{ a: { origin: "Paris" } }, { a: { origin: null } }]), false, "column omitted unless every shown row has an origin");
  assert.strictEqual(A.hasOrigin([{ a: { origin: "Paris" } }]), true);
  assert.strictEqual(BL.hasOrigin([{ a: { origin: "Paris" } }]), false, "departure boards never show an origin column");
  // fromWrapper tolerates a wrapper without route data (origin omitted, no exception)
  assert.strictEqual(A.fromWrapper(w({ dest: "X", arr: NOW, dep: NOW, dev: 0, rt: true, pl: "1" })).origin, null);
  const mkRoute = (circ, names, idx) => ({ getCircularState: () => circ, getPlatformIndex: () => idx, getPlatforms: () => ({ size: () => names.length, get: i => ({ getStationName: () => names[i] }) }) });
  assert.strictEqual(A.fromWrapper(Object.assign(w({ dest: "Strasbourg", arr: NOW, dep: NOW, dev: 0, rt: true, pl: "1" }), { route: () => mkRoute("NONE", ["Paris", "Metz", "Strasbourg"], 1), platformId: () => 5 })).origin, "Paris");
  // an arrivals board that shows an origin draws it, and the origin text is never the destination text of the same row
  const calls = [], cc = sandbox(calls); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "deu_arr.js"), "utf8"), cc);
  const rn = Date.now; Date.now = () => NOW;
  const mkW = (o, origin) => Object.assign(w(o), { route: () => mkRoute("NONE", [origin, "Metz", o.dest], 1), platformId: () => 1, arrived: () => false });
  const pids = { width: 128, height: 32, arrivals: () => ({ length: () => 2, get: i => mkW(E(["Strasbourg", "Nancy"][i], 6 + i, 0, true, "1"), "Paris") }) };
  cc.render({}, {}, pids); Date.now = () => NOW + 4000; cc.render({}, {}, pids); Date.now = rn;   // the wide column alternates From / Towards every 4 s
  const texts = calls.filter(d => d.kind === "text").map(d => d.text);
  assert(texts.includes("Paris") && texts.includes("Strasbourg"), "origin and destination both drawn, as separate cells, in alternating phases");
  assert(texts.some(t => /Ankunft/.test(t)), "title says arrivals");
}

const out = process.argv.indexOf("--dump");
if (out > 0) fs.writeFileSync(process.argv[out + 1], JSON.stringify(dump));
console.log(`board tests passed: ${Object.keys(dump).length} theme/layout/scenario renders, pure logic checks`);
