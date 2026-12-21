#!/usr/bin/env node
// Layout and logic tests for the large Decoration-Object boards (resourcepacks/borderlink-pids, scripts/large/*.js) against mocked game APIs.
// Proves: every generated board script loads, the layout of every theme x size x mode stays inside its canvas, rows per page and paging,
// that board.js statuses (scheduled time fixed, Delayed + expected time, cancelled) reach the big boards unchanged, and that nothing
// in the layout asks for stretched text. It is NOT an in-game test.
const fs = require("fs"), path = require("path"), vm = require("vm"), assert = require("assert");
const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-pids", "assets", "borderlink_pids");
const files = fs.readdirSync(path.join(PACK, "scripts", "large")).filter(f => f.endsWith(".js")).sort();
const MIN = 60000, NOW = Date.UTC(2026, 0, 1, 14, 30, 0);
const REG = { cancelled: null };

function load(file) {
  const ctx = { Packages: { org: { mtr: { core: { tool: { Utilities: { getJsonObjectFromData: x => x.json } } } } }, com: { lx862: { mtrscripting: { mod: { impl: { mtr: { util: { ante: { ANTEGlobalRegisterJS: { get: k => k === "borderlink.cancelled" ? REG.cancelled : null } } } } } } } } } },
    Resources: { id: s => s }, Date, console, GraphicsTexture: function () {}, RawMeshBuilder: function () {}, RawModel: function () {}, DynamicModelHolder: function () {}, Matrices: function () {} };
  ctx.include = id => vm.runInContext(fs.readFileSync(path.join(PACK, id.replace("borderlink_pids:", "")), "utf8"), ctx);
  vm.createContext(ctx);
  vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "large", file), "utf8"), ctx);
  return ctx;
}
const entry = (dest, depMin, devSec, rt, pl, extra) => Object.assign({ platformId: String(pl), routeId: "7", departureIndex: depMin, destination: dest, arrival: NOW + depMin * MIN + devSec * 1000, departure: NOW + depMin * MIN + devSec * 1000,
  deviation: devSec * 1000, realtime: rt, terminating: false, departed: false, routeName: "RE" + pl, routeNumber: "RE" + pl, routeColor: 0x1E88E5, platformName: String(pl), origin: null }, extra || {});
const many = n => Array.from({ length: n }, (_, i) => entry("Ziel " + i, 3 + i * 2, 0, i % 2 === 0, 1 + i % 4, i % 5 === 4 ? { terminating: true } : {}));

function record() {
  const calls = [];
  return { calls, rect: (x, y, w, h, c) => calls.push({ k: "rect", x, y, w, h, c }), rrect: (x, y, w, h, r, c) => calls.push({ k: "rect", x, y, w, h, c }), strike: (a, b, c2, d, col) => calls.push({ k: "strike", x: a, y: b, w: c2 - a, h: d - b, c: col }),
    text: (s, x, y, w, h, c, a, b) => calls.push({ k: "text", s: String(s), x, y, w, h, c, a, b }) };
}
let runs = 0;
for (const file of files) {
  const c = load(file), BL = vm.runInContext("BL", c), L = vm.runInContext("BL_LARGE", c), key = L.w + "x" + L.h, W = L.w * 60, H = L.h * 60;
  const ents = many(26), t0 = vm.runInContext("Date", c);
  const dat = { dep: [], arr: [] };
  const sd = { bl: BL.newLedger() }, sa = { bl: BL.newLedger() };
  const realNow = Date.now; Date.now = () => NOW;
  try {
    if (L.mode !== "arrivals") dat.dep = BL.LG.rowsFor(ents, NOW, sd, "departures", "");
    if (L.mode !== "departures") dat.arr = BL.LG.rowsFor(ents, NOW, sa, "arrivals", "");
    for (const now of [NOW, NOW + 8000, NOW + 16000, NOW + 24000]) {
      const G = record(), info = BL.LG.layout(G, dat, now);
      assert(G.calls.length > 5, file + ": draws something");
      const expectPer = L.mode === "both" ? BL.LG.ROWS_BOTH[key] : BL.LG.ROWS[key];
      assert.strictEqual(info.per[0], expectPer, file + ": rows per page");
      for (const d of G.calls) {
        const x0 = d.a === "r" ? d.x - d.w : d.a === "c" ? d.x - d.w / 2 : d.x;
        assert(x0 >= -0.6 && x0 + d.w <= W + 0.6 && d.y >= -0.6 && d.y + d.h <= H + 0.6, `${file}: ${d.k} "${d.s || ""}" out of the canvas (${x0.toFixed(1)},${d.y.toFixed(1)} ${d.w.toFixed(1)}x${d.h.toFixed(1)} on ${W}x${H})`);
      }
      // rows drawn: count time cells on this page
      const times = G.calls.filter(d => d.k === "text" && /^\d\d:\d\d$/.test(d.s) && d.s !== BL.hhmm(now)).length;
      assert(times >= Math.min(L.mode === "both" ? 2 * expectPer : expectPer, 1), file + ": rows drawn");
      assert(times <= (L.mode === "both" ? 2 * expectPer : expectPer), file + ": no more rows than a page holds");
    }
    runs++;
  } finally { Date.now = realNow; }
}

// ---- housing geometry: every mount of every size stays sane (finite, uv inside the texture, screen quad exactly w x h, posts/rods reach where they should)
{
  const c = load("fra_10x4_departures.js"), BL = vm.runInContext("BL", c);
  for (const [k, [w, h]] of Object.entries(BL.LG.SIZES)) for (const mount of BL.LG.MOUNTS) for (const frame of [true, false]) {
    const q = BL.LG.geometry(w, h, { mount, frame, legs: 2 }, 0.96);
    const screen = q.filter(x => x.screen); assert.strictEqual(screen.length, 1, k + " " + mount + ": one screen quad");
    assert.deepStrictEqual(JSON.parse(JSON.stringify(screen[0].p)), [[0, 0, 0], [w, 0, 0], [w, h, 0], [0, h, 0]]);
    for (const f of q) { assert.strictEqual(f.p.length, 4); assert.strictEqual(f.uv.length, 4); for (const u of f.uv) assert(u[0] >= 0 && u[0] <= 1 && u[1] >= 0 && u[1] <= 1, "uv in the texture"); for (const p of f.p) assert(p.every(Number.isFinite)); }
    const ys = q.flatMap(f => f.p.map(p => p[1]));
    if (mount === "post") assert(Math.min(...ys) <= -1.9 && Math.max(...ys) <= h + 0.25, k + ": legs reach the floor"); if (mount === "hanging") assert(Math.max(...ys) >= h + 1.5, k + ": rods reach the ceiling");
    if (mount === "none") assert.strictEqual(q.length, 1);
  }
  assert.strictEqual(BL.LG.look({ getCustomConfig: (k, d) => ({ mount: "Hanging", frame: "false", legs: "40" })[k] || d }).mount, "hanging");
  assert.strictEqual(BL.LG.look({ getCustomConfig: (k, d) => ({ mount: "sideways", legs: "40" })[k] || d }).mount, "wall", "an unknown mount falls back to wall");
  assert.strictEqual(BL.LG.look({ getCustomConfig: (k, d) => ({ legs: "40" })[k] || d }).legs, 8, "legs are clamped");
}

// ---- what the rows say (one theme, 10x4 departures)
{
  const c = load("fra_10x4_departures.js"), BL = vm.runInContext("BL", c), realNow = Date.now; Date.now = () => NOW;
  try {
    const st = { bl: BL.newLedger() };
    const sched = NOW + 6 * MIN;
    const on = entry("Lille", 6, 0, true, 1, { departureIndex: 3 }), other = entry("Paris", 9, 0, true, 2, { departureIndex: 4 });
    let r = BL.LG.rowsFor([on, other], NOW, st, "departures", "");
    assert.strictEqual(r[0].c.sched, sched);
    // held train: 20 s late, then 30 s: scheduled time and row slot unchanged, Delayed with the revised time
    const late20 = entry("Lille", 6, 20, true, 1, { departureIndex: 3 }); r = BL.LG.rowsFor([late20, other], NOW + 3000, st, "departures", "");
    let ln = BL.LG.line(r[0], NOW + 3000, "departures");
    assert.strictEqual(ln.time, BL.hhmm(sched)); assert.strictEqual(ln.kind, "delayed"); assert(/Retard|Delayed/.test(ln.status), ln.status);
    const lnx = BL.LG.line(r[0], NOW + 3000 + BL.ALT_MS, "departures"); assert(/Pr[eé]vu|Exp/.test(lnx.status) && /:\d\d:\d\d/.test(lnx.status), "expected time with seconds: " + lnx.status);
    const late30 = entry("Lille", 6, 30, true, 1, { departureIndex: 3 }); const r2 = BL.LG.rowsFor([late30, other], NOW + 6000, st, "departures", "");
    assert.strictEqual(r2[0].rec.id, r[0].rec.id, "same row"); assert.strictEqual(BL.LG.line(r2[0], NOW + 6000, "departures").time, BL.hhmm(sched));
    const back = entry("Lille", 6, 2, true, 1, { departureIndex: 3 }); const r3 = BL.LG.rowsFor([back, other], NOW + 60000, st, "departures", "");
    assert.strictEqual(BL.LG.line(r3[0], NOW + 60000, "departures").kind, "on_time");
    // route filter
    assert.strictEqual(BL.LG.rowsFor([on, other], NOW, { bl: BL.newLedger() }, "departures", "RE2").length, 1);
    // cancelled: struck through, time kept
    REG.cancelled = JSON.stringify([{ pl: "1", rt: "7", s: sched, until: NOW + 40 * MIN, d: "Lille", n: "RE1", u: "RE1", c: 0, p: "1", t: false }]);
    const cs = BL.LG.rowsFor([on, other], NOW + 1000, { bl: BL.newLedger() }, "departures", "");
    const G = record(); BL.LG.layout(G, { dep: cs, arr: [] }, NOW + 1000);
    assert(G.calls.some(d => d.k === "strike"), "a cancelled row is struck through");
    assert(G.calls.some(d => d.k === "text" && d.s === BL.hhmm(sched)), "its scheduled time stays");
    REG.cancelled = null;
    // arrivals: a terminating train says it terminates
    const at = BL.LG.rowsFor([entry("Here", 5, 0, true, 1, { terminating: true })], NOW, { bl: BL.newLedger() }, "arrivals", "");
    assert.strictEqual(at.length, 1); assert(/Termin|terminat/i.test(BL.LG.line(at[0], NOW, "arrivals").place), BL.LG.line(at[0], NOW, "arrivals").place);
    // signature is stable while nothing changes and moves when a status does
    const s1 = BL.LG.signature({ dep: r, arr: [] }, NOW + 3000), s2 = BL.LG.signature({ dep: r, arr: [] }, NOW + 3500);
    assert.strictEqual(s1, s2, "unchanged board: no redraw"); assert.notStrictEqual(s1, BL.LG.signature({ dep: r3, arr: [] }, NOW + 3000));
    // text never asks to be stretched: the awt layer shrinks then cuts; check that long names reach it whole
    const long = entry("Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogogoch", 4, 0, true, 3);
    const G2 = record(); BL.LG.layout(G2, { dep: BL.LG.rowsFor([long], NOW, { bl: BL.newLedger() }, "departures", ""), arr: [] }, NOW);
    assert(G2.calls.some(d => d.k === "text" && d.s.startsWith("Llanfair")), "long names are handed over whole (the drawing layer shrinks then cuts)");
  } finally { Date.now = realNow; }
}
// ---- live ArrivalResponse path: the clock flags are meaningful only on realtime data
{
  const c = load("fra_10x4_departures.js"), BL = vm.runInContext("BL", c), offset = 1234;
  const response = (realtime, arrival, departure) => ({
    getArrival: () => arrival + offset, getDeparture: () => departure + offset, getDeviation: () => 25000,
    getRealtime: () => realtime, getIsTerminating: () => false, getPlatformId: () => 1,
    getRouteId: () => 7, getDepartureIndex: () => 1, getDestination: () => "Lille", getRouteName: () => "RE1",
    getRouteNumber: () => "RE1", getRouteColor: () => 0x1e88e5
  });
  const a = BL.LG.fromResponse(response(true, NOW - 1000, NOW + 30000), offset, {"1":"1"}, NOW);
  assert.strictEqual(a.arrived, true); assert.strictEqual(a.departed, false);
  const rows = BL.LG.rowsFor([a], NOW, { bl: BL.newLedger() }, "departures", "");
  assert.strictEqual(rows[0].c.kind, "delayed"); assert.strictEqual(rows[0].c.stage, "boarding");
  const gone = BL.LG.fromResponse(response(true, NOW - 30000, NOW - 1000), offset, {}, NOW);
  assert.strictEqual(gone.departed, true);
  const scheduled = BL.LG.fromResponse(response(false, NOW - 1000, NOW + 30000), offset, {}, NOW);
  assert.strictEqual(scheduled.arrived, false); assert.strictEqual(scheduled.departed, false);
}
{
  const c = load("fra_10x4_both.js"), BL = vm.runInContext("BL", c);
  const deps = BL.LG.rowsFor(many(20), NOW, { bl: BL.newLedger() }, "departures", "");
  const arrs = BL.LG.rowsFor([entry("Onward destination", 5, 0, true, 1)], NOW, { bl: BL.newLedger() }, "arrivals", "");
  for (let i = 0; i < 10; i++) {
    const G = record(); BL.LG.layout(G, {dep: deps, arr: arrs}, NOW + i * BL.PAGE_MS);
    assert(G.calls.some(d => d.k === "text" && d.s === "Onward destination"), "short arrivals list stays populated while departures page");
    assert(!G.calls.some(d => d.k === "text" && /^(From|De)$/.test(d.s)), "raw destination is never labelled as origin");
  }
}
{
  const c = load("fra_10x4_departures.js"), BL = vm.runInContext("BL", c);
  const area = (id) => ({ getId: () => id, getName: () => "Central" });
  const a = area("station-a"), b = area("station-b");
  const platform = (id, station, pos) => ({ area: station, getId: () => id, getName: () => String(id), getMidPosition: () => ({ getX: () => pos, getY: () => 0, getZ: () => 0 }) });
  const platforms = [platform(1,a,5), platform(2,a,20), platform(3,b,10)];
  c.Packages.org.mtr.mod = { client: { MinecraftClientData: { getInstance: () => ({platforms: {iterator: () => {let i=0; return {hasNext:()=>i<platforms.length, next:()=>platforms[i++]};}}}) } } };
  assert.deepStrictEqual(Array.from(BL.LG.stationFor(0,0,0,"","").ids), [1,2], "same-name stations don't mix platforms");
}
console.log(`large board tests passed: ${runs} generated boards (themes x sizes x modes), layout bounds, paging, statuses`);
