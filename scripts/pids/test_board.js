#!/usr/bin/env node
// Logic and layout tests for resourcepacks/borderlink-pids, run against a mock of JCM's script API (Text/Rect/TextUtil/pids).
// This proves the script's data handling and that every draw call stays inside the board; it is NOT an in-game test.
// Usage: node scripts/pids/test_board.js [--dump out.json]
const fs = require("fs"), path = require("path"), vm = require("vm"), assert = require("assert");
const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-pids", "assets", "borderlink_pids");
const THEMES = fs.readdirSync(path.join(PACK, "scripts", "themes")).filter(f => f.endsWith(".js"));

const REGMOCK = { v: null };   // what the (mocked) JCM global register returns for borderlink.cancelled
function sandbox(calls) {
  const mk = (kind) => ({ create() { const o = { kind, _: { x: 0, y: 0, w: 0, h: 0, scale: 1, align: "l", colour: 0 } };
    o.text = s => (o._.text = s, o); o.scale = k => (o._.scale = k, o); o.size = (w, h) => (o._.w = w, o._.h = h, o); o.pos = (x, y) => (o._.x = x, o._.y = y, o);
    o.color = c => (o._.colour = c, o); for (const n of ["stretchXY", "fontMC", "bold"]) o[n] = () => o;
    o.rightAlign = () => (o._.align = "r", o); o.centerAlign = () => (o._.align = "c", o);
    o.draw = () => { calls.push({ kind, ...o._ }); }; return o; } });
  const ctx = { Packages: { org: { mtr: { core: { tool: { Utilities: { getJsonObjectFromData: (x) => { if (x.throws) throw new Error('no'); return x.json; } } } } } }, com: { lx862: { mtrscripting: { mod: { impl: { mtr: { util: { ante: { ANTEGlobalRegisterJS: { get: (k) => k === "borderlink.config" ? null : REGMOCK.v } } } } } } } } } },
    Text: mk("text"), Rect: mk("rect"), TextUtil: { cycleString: s => String(s).split("|")[0] }, Resources: { id: s => s }, Date,
    include: id => vm.runInContext(fs.readFileSync(path.join(PACK, id.replace("borderlink_pids:", "")), "utf8"), ctx), console };
  return vm.createContext(ctx);
}
const w = (o) => ({ destination: () => o.dest, arrivalTime: () => o.arr, departureTime: () => o.dep, deviation: () => o.dev, realtime: () => o.rt,
  terminating: () => !!o.term, departed: () => false, arrived: () => !!o.arrived, platformId: () => o.pid || Number(o.pl) || 1, routeId: () => o.rid || 7, departureIndex: () => o.idx || 0, cancelled: () => false, routeName: () => o.rn || "", routeNumber: () => o.num || "", routeColor: () => o.col || 0x1E88E5, platformName: () => o.pl });
const NOW = Date.UTC(2026, 0, 1, 14, 30, 0), MIN = 60000;
const mkPids = (W, H, entries) => ({ width: W, height: H, arrivals: () => ({ length: () => entries.length, get: i => w(entries[i]) }) });
const E = (dest, depMin, devMin, rt, pl, extra) => Object.assign({ dest, arr: NOW + depMin * MIN, dep: NOW + depMin * MIN, dev: devMin * MIN, rt, pl, num: "RE" + pl }, extra || {});

const scenarios = {
  mixed: [E("Strasbourg", 8, 0, true, "2"), E("Paris", 12, 5, true, "1"), E("Metz", 15, 0, false, "3"), E("Strasbourg", 20, -3, true, "2"), E("Strasbourg", 23, 0, true, "2")],
  terminatingOnly: [E("Here", 3, 0, true, "1", { term: true })],
  many: Array.from({ length: 13 }, (_, i) => E("Ziel " + i, 3 + i, 0, true, String(1 + i % 4))),
  empty: [],
  longName: [E("Llanfairpwllgwyngyllgogerychwyrndrobwllllantysiliogogogoch", 4, 12, true, "10")],
  cancelled: [E("Strasbourg", 8, 0, true, "2"), E("Paris", 12, 5, true, "1"), E("Metz", 15, 0, false, "3"), E("Strasbourg", 20, -3, true, "2")],   // + a stored ghost on platform 2 and a listed one
};
const CANCEL_REG = JSON.stringify([{ pl: "2", rt: "7", s: NOW + 8 * MIN, until: NOW + 40 * MIN, d: "Strasbourg", n: "RE2", u: "RE2", c: 0x1E88E5, p: "2", t: false },
  { pl: "2", rt: "7", s: NOW - 2 * MIN, until: NOW + 12 * MIN, d: "Colmar", n: "RE2", u: "RE2", c: 0x1E88E5, p: "2", t: false }]);
const layouts = { wide: [128, 32], portrait: [16, 32], platform: [64, 12], platformSmall: [32, 8] };
const dump = {};

for (const theme of THEMES) for (const [lname, [W, H]] of Object.entries(layouts)) for (const [sname, entries] of Object.entries(scenarios)) {
  const calls = [], c = sandbox(calls);
  vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", theme), "utf8"), c);
  const realNow = Date.now; Date.now = () => NOW; REGMOCK.v = sname === "cancelled" ? CANCEL_REG : null;
  try { c.render({}, {}, mkPids(W, H, entries)); } finally { Date.now = realNow; REGMOCK.v = null; }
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
const mk = (dep, dev, rt, term, extra) => Object.assign({ arrival: dep, departure: dep, deviation: dev, realtime: rt, terminating: !!term, departed: false, platformId: "1", routeId: "7", departureIndex: 0, platformName: "1", routeName: "R", destination: "X" }, extra || {});
const cls = (e, now) => { const r = BL.collect([e], now, { bl: BL.newLedger() }); return r.length ? r[0].c : null; };
assert.strictEqual(cls(mk(NOW + 5 * MIN, 0, true), NOW).kind, "on_time");
assert.strictEqual(cls(mk(NOW + 5 * MIN, 14 * 1000, true), NOW).kind, "on_time", "within the 15 s default threshold is on time");
assert.strictEqual(cls(mk(NOW + 5 * MIN, 16 * 1000, true), NOW).kind, "delayed", "past the default 15 s threshold is delayed");
assert.strictEqual(cls(mk(NOW + 5 * MIN, -90 * 1000, true), NOW).kind, "early");
assert.strictEqual(cls(mk(NOW + 5 * MIN, 60000, false), NOW).kind, "sched", "schedule-only never says on time");
assert.strictEqual(cls(mk(NOW + 90 * 1000, 0, false), NOW).kind, "awaiting", "schedule-only and due soon: awaiting live data");
const d = cls(mk(NOW + 8 * MIN, 3 * MIN, true), NOW);
assert.strictEqual(d.late, 3); assert.strictEqual(d.sched, NOW + 5 * MIN, "scheduled = expected - deviation"); assert.strictEqual(d.expected, NOW + 8 * MIN);
assert.strictEqual(d.minutes, 8, "the countdown follows MTR's live prediction (the scheduled time stays fixed in d.sched)");
assert.strictEqual(cls(mk(NOW - 2 * MIN, 0, true), NOW).minutes, 0, "no negative countdown");
assert.strictEqual(BL.collect([mk(NOW + MIN, 0, true, true)], NOW, {}).length, 0, "terminating trains are not departures");
assert.strictEqual(cls(mk(NOW + MIN, NaN, true), NOW).kind, "unknown", "missing deviation must not report on time");
assert.notStrictEqual(cls(mk(NOW + 5 * MIN, 0, true, false, { cancelled: false }), NOW).kind, "cancelled");
assert.strictEqual(cls(mk(NOW + 5 * MIN, 0, true, false, { cancelled: true }), NOW).kind, "cancelled", "only an explicit flag cancels");
// real MTR rows: deviation is MILLISECONDS (harness logged 135, 136, 124, 135 s)
for (const secs of [135, 136, 124, 135]) { const l = cls(mk(NOW + 3 * MIN, secs * 1000, true), NOW); assert.strictEqual(l.kind, "delayed"); assert.strictEqual(l.late, 2); }
assert.strictEqual(cls(mk(NOW + 3 * MIN, 1000, true), NOW).kind, "on_time");
assert.strictEqual(cls(mk(NOW + 5 * MIN, 0, false), NOW).kind, "sched");
assert.strictEqual(BL.collect([mk(NaN, 0, true)], NOW, {}).length, 0, "invalid departure time is omitted");
assert.strictEqual(BL.collect([mk(NOW + 5 * MIN, 0, true), mk(NOW + MIN, 0, true, false, { departureIndex: 1 })], NOW, {})[0].c.sched, NOW + MIN, "sorted by scheduled time");

// ---- ledger: stability, hysteresis, departure
{
  const led = { bl: BL.newLedger() }, S = NOW + 10 * MIN, step = (t, dev, rt) => BL.collect([mk(S + dev, dev, rt !== false)], t, led)[0];
  const r0 = step(NOW, 0), r1 = step(NOW + 3000, 2 * MIN), r2 = step(NOW + 6000, 2 * MIN + 30000);
  assert.strictEqual(r0.c.sched, S); assert.strictEqual(r1.c.sched, S); assert.strictEqual(r2.c.sched, S, "scheduled time never moves while the expected time does");
  assert.strictEqual(r1.c.kind, "delayed"); assert.strictEqual(r1.c.expected, S + 2 * MIN);
  assert(r1.c.minutes === r0.c.minutes + 2, "the countdown follows the live prediction while the row stays in its slot");
  // hysteresis: a delay that flickers around the threshold does not toggle the status every poll
  const h = { bl: BL.newLedger() }, kinds = [16, 13, 11.5, 10, 13, 16, 12].map((s, i) => BL.collect([mk(S + s * 1000, s * 1000, true)], NOW + i * 3000, h)[0].c.kind);
  assert.deepStrictEqual(kinds, ["delayed", "delayed", "delayed", "on_time", "on_time", "delayed", "delayed"].map((k, i) => i === 3 ? "on_time" : k), "hysteresis: enter at 15 s, leave below 11.25 s");
}
// ---- timing settings, seconds countdown, delayed wording, stable rows, freshness (all work with no BorderLink: defaults apply)
{
  const load = (theme) => { const cc = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", theme), "utf8"), cc); return vm.runInContext("BL", cc); };
  const T = load("fra.js"), S = NOW + 10 * MIN, row = (t, dev, rt, extra) => T.collect([mk(S + dev, dev, rt !== false, false, extra)], t, { bl: T.newLedger() })[0];
  // defaults without any register: 15 s, no seconds countdown, stale after 10 s
  assert.strictEqual(T.DELAY_MS, 15000); assert.strictEqual(T.SECS_COUNTDOWN, false);
  // the server's settings arrive as JSON in the register and are re-read when they change
  let cfg = '{"delay_s":30,"secs":true,"stale_s":0}'; T.readConfigRaw = () => cfg;
  assert.strictEqual(row(NOW, 20000).c.kind, "on_time", "20 s is within a configured 30 s threshold");
  assert.strictEqual(T.DELAY_MS, 30000); assert.strictEqual(T.SECS_COUNTDOWN, true); assert.strictEqual(T.STALE_MS, 0);
  assert.strictEqual(row(NOW, 31000).c.kind, "delayed");
  cfg = "{not json"; row(NOW, 0); assert.strictEqual(T.DELAY_MS, 15000, "unreadable settings fall back to the defaults");
  cfg = '{"delay_s":0,"secs":"yes"}'; row(NOW, 0); assert.strictEqual(T.DELAY_MS, 15000, "out-of-range / wrong-typed values are ignored");
  cfg = null; row(NOW, 0); assert.strictEqual(T.DELAY_MS, 15000);

  // wording: Delayed + amount, alternating with the expected time (seconds shown while the delay is under 2 minutes)
  const dl = row(NOW, 20000).c;
  assert.strictEqual(dl.kind, "delayed"); assert.strictEqual(dl.lateSec, 20); assert.strictEqual(dl.sched, S, "scheduled time unchanged");
  assert.strictEqual(T.statusText(dl, 1), "Retard +20 s|Delayed +20 s"); assert.strictEqual(T.statusText(dl, 1, true), "+20 s");
  const ph1 = T.ALT_MS;   // phase 1: the expected time, with seconds because the minute alone would not change
  assert.strictEqual(T.statusText(dl, ph1), "Estimé " + T.hms(S + 20000) + "|Exp " + T.hms(S + 20000));
  const dl3 = row(NOW, 3 * MIN).c; assert.strictEqual(T.statusText(dl3, 1, true), "+3 min"); assert.strictEqual(T.statusText(dl3, ph1), "Estimé " + T.hhmm(S + 3 * MIN) + "|Exp " + T.hhmm(S + 3 * MIN));

  // optional seconds countdown for the last minute, following the live prediction
  T.readConfigRaw = () => '{"secs":true}';
  const near = (dev) => T.countdown(T.collect([mk(NOW + 20000 + dev, dev, true)], NOW, { bl: T.newLedger() })[0].c);
  assert.strictEqual(near(0), "20 s", "20 s away");
  T.readConfigRaw = () => '{"secs":false}';
  assert.strictEqual(near(0), "1 min", "off by default: whole minutes, as before");
  T.readConfigRaw = () => '{"secs":true}';
  const held = T.collect([mk(NOW + 30000, 10000, true)], NOW, { bl: T.newLedger() })[0].c;
  assert.strictEqual(held.kind, "approaching"); assert.strictEqual(T.countdown(held), "30 s", "a signal hold 20 s -> 30 s: the countdown follows MTR's new prediction, below the delay threshold");
  assert.strictEqual(T.countdown(T.collect([mk(NOW + 3 * MIN, 0, false)], NOW, { bl: T.newLedger() })[0].c), "3 min", "schedule-only rows never count seconds");
  assert.strictEqual(T.statusText(held, 1), "Approche 30 s|Approaching 30 s", "wide boards: the word with the seconds, in each language");
  assert.strictEqual(T.statusText(held, 1, true), "30 s");
  T.readConfigRaw = () => '{"secs":false}'; T.collect([], NOW, {}); assert.strictEqual(T.statusText(held, 1), "Approche|Approaching", "off: unchanged");
  T.readConfigRaw = () => null;

  // a train held at a signal: 20 s away -> 30 s away -> recovers; the row never moves, the scheduled time never changes
  {
    const led = { bl: T.newLedger() }, SCH = NOW + 20000, step = (t, dev) => T.collect([mk(SCH + dev, dev, true), mk(SCH + 4 * MIN, 0, true, false, { departureIndex: 9 })], t, led);
    const a = step(NOW, 0), b = step(NOW + 3000, 12000), c = step(NOW + 6000, 40000), d2 = step(NOW + 9000, 40000), e2 = step(NOW + 12000, 5000);
    for (const r of [a, b, c, d2, e2]) { assert.strictEqual(r[0].c.sched, SCH, "scheduled time fixed"); assert.strictEqual(r[0].rec.id, a[0].rec.id, "same row throughout"); assert.strictEqual(r.length, 2); }
    assert.deepStrictEqual([a, b, c, d2, e2].map(r => r[0].c.kind), ["approaching", "approaching", "delayed", "delayed", "approaching"]);
    assert.strictEqual(c[0].c.expected, SCH + 40000); assert.strictEqual(e2[0].c.expected, 0, "recovered: no expected time shown");
  }

  // rows do not move or duplicate when MTR's prediction changes; a scheduled-time shift within tolerance stays one row
  {
    const led = { bl: T.newLedger() }, mkAt = (sched) => mk(sched, 0, true, false, { departureIndex: 2 });
    const r0 = T.collect([mkAt(S)], NOW, led), r1 = T.collect([mkAt(S + 8000)], NOW + 3000, led);
    assert.strictEqual(r1.length, 1, "an 8 s shift (schedule-only to live) is the same row, not a duplicate"); assert.strictEqual(r1[0].rec.id, r0[0].rec.id);
    assert.strictEqual(r1[0].c.sched, S, "the original scheduled time is kept");
  }
  // two services 12 s apart carry independent cancellations; one cancellation never marks two rows; a departed one is not adopted by its neighbour
  {
    const cxOf = (list) => JSON.stringify(list.map(t => ({ pl: "1", rt: "7", s: t, until: NOW + 40 * MIN, d: "X", n: "R", u: "", c: 0, p: "1", t: false })));
    const run = (cxTimes, entries, led) => { REGMOCK.v = cxOf(cxTimes); const realNow = Date.now; Date.now = () => NOW; try { return T.collect(entries, NOW, led || { bl: T.newLedger() }); } finally { Date.now = realNow; REGMOCK.v = null; } };
    const A = mk(S, 0, false, false, { departureIndex: 1 }), B = mk(S + 12000, 0, false, false, { departureIndex: 2 });
    const live = (rs, e) => rs.find(r => r.e === e || (r.e && r.e.departureIndex === e.departureIndex));
    let r = run([S], [A, B]); assert.strictEqual(r.length, 2);
    assert.strictEqual(JSON.stringify(r.map(x => x.c.kind === "cancelled")), JSON.stringify([true, false]), "only A cancelled");
    r = run([S + 12000], [A, B]); assert.strictEqual(JSON.stringify(r.map(x => x.c.kind === "cancelled")), JSON.stringify([false, true]), "only B cancelled");
    r = run([S, S + 12000], [A, B]); assert.strictEqual(JSON.stringify(r.map(x => x.c.kind === "cancelled")), JSON.stringify([true, true]), "both cancelled independently");
    r = run([S, S + 12000], [mk(S + 3000, 0, false, false, { departureIndex: 1 }), mk(S + 14000, 0, false, false, { departureIndex: 2 })]);
    assert.strictEqual(JSON.stringify(r.map(x => x.c.kind === "cancelled")), JSON.stringify([true, true]), "both follow their own service when both drift");
    r = run([S], [mk(S + 5000, 0, false, false, { departureIndex: 1 }), mk(S + 9000, 0, false, false, { departureIndex: 2 })]);
    assert.strictEqual(r.filter(x => x.c.kind === "cancelled").length, 1, "one cancellation marks at most one row");
    // With only A cancelled, the remembered gap survives A disappearing, even for a newly loaded board.
    REGMOCK.v = JSON.stringify([{ pl: "1", rt: "7", s: S, until: NOW + 40 * MIN, tol: 6000, d: "X" }]);
    const oneGone = T.collect([B], NOW, { bl: T.newLedger() });
    REGMOCK.v = null;
    assert.strictEqual(oneGone.length, 2, "one cancelled ghost and one live neighbour");
    assert.strictEqual(oneGone.filter(x => x.c.kind === "cancelled").length, 1);
    assert(oneGone.some(x => x.c.kind !== "cancelled" && x.c.sched === S + 12000));
    // A departs (MTR drops its row) while B is still listed: A's record is drawn from its own record, B is not mistaken for it
    const led = { bl: T.newLedger() }; run([S, S + 12000], [A, B], led);
    r = run([S, S + 12000], [B], led);
    assert.strictEqual(JSON.stringify(r.map(x => x.c.kind === "cancelled").sort()), JSON.stringify([true, true].sort()), "A stays drawn as cancelled and B is cancelled on its own");
    assert.strictEqual(r.length, 2, "two rows: a departed cancelled A and a cancelled B");
  }
  // a train held at the platform past the threshold keeps saying Delayed (not Boarding/Departing); an on-time one standing there still boards
  {
    const led = { bl: T.newLedger() }, held = mk(S, 25000, true, false, { departureIndex: 5, arrived: true }), r = T.collect([held], NOW, led);
    assert.strictEqual(r[0].c.kind, "delayed", "held at the platform 25 s late: Delayed"); assert.strictEqual(r[0].c.lateSec, 25);
    assert(r[0].c.stage === "boarding" || r[0].c.stage === "departing", "...and the platform state is kept separately: " + r[0].c.stage);
    const txt = T.statusText(r[0].c, NOW); assert(/\+25/.test(txt) && /(Boarding|Departing)/.test(txt), "one status shows both Delayed and Boarding: " + txt);
    assert(/Embarquement|Départ/.test(txt) && txt.split("|").length === 2, "each language carries its own words: " + txt);
    const ok = T.collect([mk(S, 2000, true, false, { departureIndex: 6, arrived: true })], NOW, { bl: T.newLedger() });
    assert(ok[0].c.kind === "boarding" || ok[0].c.kind === "departing", "on-time train at the platform: " + ok[0].c.kind);
  }
  // two separate services are never merged: close neighbours shrink the tolerance to half their gap
  {
    const led = { bl: T.newLedger() }, one = mk(S, 0, true, false, { departureIndex: 1 }), two = mk(S + 12000, 0, true, false, { departureIndex: 1 });
    const r = T.collect([one, two], NOW, led); assert.strictEqual(r.length, 2, "12 s apart on one route/platform: two services");
    const r2 = T.collect([two, one], NOW + 3000, led); assert.strictEqual(r2.length, 2); assert.deepStrictEqual(r2.map(x => x.rec.id).sort(), r.map(x => x.rec.id).sort(), "identities stay with their own service");
    assert.strictEqual(T.tolFor(S, [S, S + 12000]), 6000); assert.strictEqual(T.tolFor(S, [S, S + 10 * MIN]), 20000); assert.strictEqual(T.tolFor(S, [S]), 20000);
    // a record cannot be claimed by two entries in one frame
    const led2 = { bl: T.newLedger() }; T.collect([one], NOW, led2);
    const both = T.collect([mk(S + 3000, 0, true, false, { departureIndex: 1 }), mk(S + 9000, 0, true, false, { departureIndex: 1 })], NOW + 3000, led2);
    assert.strictEqual(both.length, 2, "an entry that finds its record already taken becomes its own row");
  }
  // freshness: a changing MTR offset means answers keep arriving; a frozen one for STALE_MS means they do not
  {
    const F = load("fra.js"); let off = 1000; F.readOffset = () => off; F.readConfigRaw = () => '{"stale_s":10}';
    const led = { bl: F.newLedger() }, st = (t) => F.collect([mk(S, 0, true)], t, led)[0].c.kind;
    assert.strictEqual(st(NOW), "on_time"); off = 1003; assert.strictEqual(st(NOW + 5000), "on_time"); off = 1001; assert.strictEqual(st(NOW + 9000), "on_time");
    assert.strictEqual(st(NOW + 19000), "on_time", "9.99 s unchanged is not yet stale"); assert.strictEqual(st(NOW + 19100), "sched", "10 s without an answer: no longer claims live status (not 'delayed', not 'cancelled')");
    off = 1007; assert.strictEqual(st(NOW + 20000), "on_time", "an answer arrived: live again, nothing was lost");
    F.readOffset = () => NaN; assert.strictEqual(F.stale(NOW + 99000), false, "an unreadable offset is never reported as stale");
    F.readConfigRaw = () => '{"stale_s":0}'; off = 5; F.collect([mk(S, 0, true)], NOW + 100000, led); assert.strictEqual(F.stale(NOW + 999000), false, "0 turns it off");
    // a stale feed never invents a departure or a cancellation
    F.readOffset = () => 7; F.readConfigRaw = () => '{"stale_s":10}'; const l3 = { bl: F.newLedger() };
    F.collect([mk(NOW + 60000, 0, true)], NOW, l3); F.collect([mk(NOW + 60000, 0, true)], NOW + 5000, l3);
    const rows = F.collect([], NOW + 61000, l3); assert(!rows.some(r => r.c.kind === "departed" || r.c.kind === "cancelled"));
  }
}

{ // identity survives a shifted schedule within tolerance and different order of the feed
  const led = { bl: BL.newLedger() }, a = mk(NOW + 5 * MIN, 0, true, false, { departureIndex: 0 }), b = mk(NOW + 9 * MIN, 0, true, false, { departureIndex: 1 });
  const o1 = BL.collect([a, b], NOW, led).map(r => r.rec.id), o2 = BL.collect([b, a], NOW + 3000, led).map(r => r.rec.id);
  assert.deepStrictEqual(o1, o2, "feed order does not change row order or identity");
}
{ // Departed: positively established only
  const dep = NOW + 60000, other = mk(NOW + 10 * MIN, 0, true, false, { departureIndex: 5, platformId: "2", platformName: "2" });
  const led = { bl: BL.newLedger() }, t = (n, list) => BL.collect(list, n, led);
  t(NOW + 54000, [mk(dep, 0, true), other]); t(NOW + 57000, [mk(dep, 0, true), other]);
  let rows = t(NOW + 61000, [other]);
  assert(rows.some(r => r.c.kind === "departed"), "vanished at its departure with a live feed = departed");
  rows = t(NOW + 61000 + 16000, [other]); assert(!rows.some(r => r.c.kind === "departed"), "hold ends after 15 s");
  // vanished early (chunk unload, siding change): not departed
  const l2 = { bl: BL.newLedger() }; BL.collect([mk(dep, 0, true), other], NOW, l2); rows = BL.collect([other], NOW + 3000, l2);
  assert(!rows.some(r => r.c.kind === "departed"), "a row that disappears 57 s early is not a departure");
  // empty feed: never departed
  const l3 = { bl: BL.newLedger() }; BL.collect([mk(dep, 0, true)], NOW + 57000, l3); rows = BL.collect([], NOW + 61000, l3);
  assert.strictEqual(rows.length, 0, "an empty or interrupted feed removes the row without claiming a departure");
  // terminating services never depart (arrivals board still shows them, but with no departure claim)
  const l4 = { bl: BL.newLedger() }; BL.collect([mk(dep, 0, true, true), other], NOW + 57000, l4); rows = BL.collect([other], NOW + 61000, l4);
  assert(!rows.some(r => r.c.kind === "departed"), "terminating is not departed");
  // schedule-only rows never become departed
  const l5 = { bl: BL.newLedger() }; BL.collect([mk(dep, 0, false), other], NOW + 57000, l5); rows = BL.collect([other], NOW + 61000, l5);
  assert(!rows.some(r => r.c.kind === "departed"), "never-live service is not departed");
}
{ // chunk reload: a fresh ledger fed the same rows gives the same order and the same scheduled times
  const feed = [mk(NOW + 5 * MIN + 400, 400, true), mk(NOW + 9 * MIN, 0, false, false, { departureIndex: 1 }), mk(NOW + 12 * MIN, 0, false, false, { departureIndex: 2 })];
  const a = BL.collect(feed, NOW, { bl: BL.newLedger() }), b = BL.collect(feed.slice().reverse(), NOW + 9000, { bl: BL.newLedger() });
  assert.deepStrictEqual(a.map(r => r.c.sched), b.map(r => r.c.sched)); assert.deepStrictEqual(a.map(r => r.a.departureIndex), b.map(r => r.a.departureIndex));
}
{ // replay the committed live probe (healthy line, 9 min, 3300 rows): every service keeps ONE scheduled time and rows never reorder
  const f = path.join(__dirname, "..", "..", "docs", "evidence", "design-proposals", "schedule-probe", "live-arrivals-probe.txt");
  if (fs.existsSync(f)) {
    const polls = {}; for (const l of fs.readFileSync(f, "utf8").split("\n")) { const m = {}; l.replace(/(\w+)=(\S+)/g, (_, k, v) => (m[k] = v)); if (m.now && m.arr) (polls[m.now] = polls[m.now] || []).push(m); }
    const led = { bl: BL.newLedger() }, seenSched = {}; let maxMove = 0, n = 0;
    for (const now of Object.keys(polls).sort((x, y) => x - y)) {
      const list = polls[now].map(m => mk(+m.arr, +m.dev, m.rt === "true", m.term === "true", { departure: +m.dep, platformId: m.plat, routeId: m.route, departureIndex: +m.idx, platformName: m.plat, destination: m.dest }));
      const rows = BL.collect(list, +now, led); n++;
      for (let i = 1; i < rows.length; i++) assert(rows[i - 1].c.sched <= rows[i].c.sched, "rows ordered by scheduled time");
      for (const r of rows) { const k = r.rec.id; if (seenSched[k] !== undefined) maxMove = Math.max(maxMove, Math.abs(seenSched[k] - r.c.sched)); seenSched[k] = r.c.sched; }
    }
    assert.strictEqual(maxMove, 0, "scheduled time never moves across the live replay"); assert(n > 50, "replayed " + n + " polls");
  }
}
{ // stacked slices: every slice computes the same page from the clock and shows contiguous, non-overlapping row ranges; same geometry
  const mkRows = n => Array.from({ length: n }, (_, i) => E("Ziel " + i, 3 + i, 0, true, String(1 + i % 4), { idx: i }));
  const draw = (k, n, now, nrows) => { const calls = [], c = sandbox(calls); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "deu_conc.js"), "utf8"), c);
    const rn = Date.now; Date.now = () => now; const state = {};
    c.render({}, state, { width: 186, height: 60, getCustomMessage: i => i === 0 ? k + "/" + n : "", isRowHidden: () => false, arrivals: () => ({ length: () => nrows, get: i => w(mkRows(nrows)[i]) }) }); Date.now = rn; return calls; };
  for (const now of [NOW, NOW + 8000, NOW + 16000]) {
    const seen = []; let ys = null;
    for (let k = 1; k <= 3; k++) { const t = draw(k, 3, now, 27).filter(d => d.kind === "text" && /^Ziel /.test(d.text)); seen.push(...t.map(d => d.text)); const y = t.map(d => d.y.toFixed(2)).join(); ys = ys || y; assert.strictEqual(t.length, 3, "slice shows its rows"); }
    assert.strictEqual(new Set(seen).size, seen.length, "no row repeats across slices"); 
    const nums = seen.map(x => +x.split(" ")[1]); for (let i = 1; i < nums.length; i++) assert.strictEqual(nums[i], nums[i - 1] + 1, "slices continue one another");
  }
  const p0 = draw(1, 3, NOW, 27).filter(d => /^Ziel /.test(d.text || "")).map(d => d.text)[0], p1 = draw(1, 3, NOW + 8000, 27).filter(d => /^Ziel /.test(d.text || "")).map(d => d.text)[0];
  assert.notStrictEqual(p0, p1, "pages advance with the clock");
}
{ // localisation: every status string has all four languages; every theme renders each kind in its own languages
  for (const k of Object.keys(BL.STR)) { const v = BL.STR[k]; for (const l of ["en", "fr", "de", "ru"]) assert(v[l], `string ${k} missing ${l}`); }
  const kinds = ["on_time", "delayed", "early", "sched", "unknown", "awaiting", "approaching", "boarding", "departing", "at", "departed", "cancelled"];
  for (const th of THEMES) { const cc = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", th), "utf8"), cc); const B = vm.runInContext("BL", cc);
    for (const kd of kinds) { const t = B.statusText({ kind: kd, late: 3, expected: NOW, sched: NOW }, NOW); assert(t && t !== "undefined" && !/undefined/.test(t), `${th}: ${kd} -> ${t}`); }
    assert(B.emptyText() && !/undefined/.test(B.emptyText())); }
}
const rows = Array.from({ length: 12 }, (_, i) => i);
const p0 = BL.page(rows, 5, NOW), p1 = BL.page(rows, 5, NOW + 8000);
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
{ const dl = { kind: "delayed", late: 5, expected: NOW + 5 * MIN }, ph = [NOW, NOW + 4000].map(t => BL.statusText(dl, t));
  assert(ph.some(t => t.split("|").every(x => x.includes("+5 min"))), "delay shown in every language");
  assert(ph.some(t => t.split("|").every(x => x.includes(BL.hhmm(NOW + 5 * MIN)))), "alternates with the expected time"); }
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
  const clsA = (e, n) => { const r = A.collect([e], n, { bl: A.newLedger() }); return r.length ? r[0].c : null; };
  const ar = (arr, dev, rt, term, extra) => Object.assign({ platformId: '1', routeId: '7', departureIndex: 0, platformName: '1', routeName: 'R', destination: 'X',  arrival: arr, departure: arr + 30000, deviation: dev, realtime: rt, terminating: !!term, departed: false }, extra || {});
  assert.strictEqual(vm.runInContext("BL_THEME.mode", ca), "arrivals");
  assert.strictEqual(vm.runInContext("BL_THEME.mode", c0), "departures");
  assert.strictEqual(A.collect([ar(NOW + MIN, 0, true, true)], NOW, { bl: A.newLedger() }).length, 1, "terminating services ARE arrivals");
  assert.strictEqual(A.collect([ar(NOW + MIN, 0, true), Object.assign(ar(NOW + 2 * MIN, 0, true), { departed: true })], NOW, { bl: A.newLedger() }).length, 1, "already departed are dropped");
  const c = clsA(ar(NOW + 8 * MIN, 3 * MIN, true), NOW);
  assert.strictEqual(c.expected, NOW + 8 * MIN, "expected ARRIVAL time, not departure"); assert.strictEqual(c.sched, NOW + 5 * MIN); assert.strictEqual(c.late, 3);
  assert.strictEqual(clsA(ar(NOW + MIN, 0, true), NOW).at, false);
  assert.strictEqual(clsA(ar(NOW - MIN, 0, true), NOW).at, false, "elapsed ETA alone does not prove a train is at the platform");
  assert.strictEqual(clsA(ar(NOW - MIN, 0, true, false, { arrived: true }), NOW).at, true, "arrived and not departed = at platform");
  assert.strictEqual(clsA(ar(NOW + 5 * MIN, 0, false), NOW).kind, "sched", "schedule-only never says on time");
  assert.strictEqual(A.statusText(clsA(ar(NOW - MIN, 0, true, false, { arrived: true }), NOW)).split("|").length, 2);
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

// ---- Level 2 cancellations (the BorderLink mod publishes them in the JCM register; without it nothing changes)
{
  const reg = { v: null }, load = (theme) => { const cc = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", theme), "utf8"), cc); const B = vm.runInContext("BL", cc); B.readRegister = () => reg.v; return B; };
  const B = load("fra.js"), S = NOW + 10 * MIN, HOLD = 15 * MIN;
  const live = (dev, extra) => mk(S + dev, dev, true, false, Object.assign({ platformId: "1", routeId: "7", departureIndex: 3, destination: "Lyon", routeName: "R1", platformName: "1" }, extra || {}));
  const cx = (extra) => Object.assign({ pl: "1", rt: "7", s: S, until: S + HOLD, d: "Lyon", n: "R1", u: "1", c: 0x1E88E5, p: "1", t: false }, extra || {});
  const put = (...a) => { reg.v = JSON.stringify(a); };
  const led = () => ({ bl: B.newLedger() });
  const T0 = NOW;

  // no register / garbage / throwing: exactly Level 1
  reg.v = null; assert.strictEqual(B.collect([live(0)], T0, led())[0].c.kind, "on_time");
  reg.v = "{not json"; assert.strictEqual(B.collect([live(0)], T0, led())[0].c.kind, "on_time", "unreadable register is ignored");
  reg.v = JSON.stringify([{ pl: "x" }, 5, null]); assert.strictEqual(B.collect([live(0)], T0, led())[0].c.kind, "on_time", "malformed entries are ignored");
  B.readRegister = () => { throw new Error("boom"); }; assert.strictEqual(B.collect([live(0)], T0, led())[0].c.kind, "on_time", "a failing register read is ignored"); B.readRegister = () => reg.v;

  // a listed service is flagged; its scheduled time is unchanged; live data never un-cancels it; neighbours are untouched
  put(cx());
  let L = led(), rows = B.collect([live(2 * MIN), live(5 * MIN, { departureIndex: 4 })].map((e, i) => i ? Object.assign(e, { arrival: S + 5 * MIN + 5 * MIN, departure: S + 10 * MIN, deviation: 0 }) : e), T0, L);
  rows = rows.sort((a, b) => a.c.sched - b.c.sched);
  assert.strictEqual(rows[0].c.kind, "cancelled"); assert.strictEqual(rows[0].c.sched, S, "cancelling never moves the scheduled time"); assert.strictEqual(rows[0].c.expected, 0, "no expected time on a cancelled row");
  assert.notStrictEqual(rows[1].c.kind, "cancelled", "the next service is not cancelled");
  // the cancelled row alternates nothing: its word is the localised Cancelled
  assert.strictEqual(B.statusText(rows[0].c, T0), "Supprimé|Cancelled");

  // MTR drops the row at its departure: the cancelled row stays for the hold, then goes
  L = led(); B.collect([live(0), mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 })], S - 30000, L);
  rows = B.collect([mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 })], S + 5000, L);
  assert(rows.some(r => r.c.kind === "cancelled" && r.c.sched === S), "a cancelled row survives MTR dropping it at departure");
  assert(!rows.some(r => r.c.kind === "departed"), "and is never called Departed");
  rows = B.collect([], S + HOLD - 1000, L); assert(rows.some(r => r.c.kind === "cancelled"), "an empty feed (network trouble) does not remove it inside the hold");
  rows = B.collect([], S + HOLD + 1000, L); assert(!rows.some(r => r.c.kind === "cancelled"), "it ends by itself when the hold ends, whatever the connection does");

  // reinstate: the correct live status returns (not stuck as cancelled, not Departed)
  L = led(); B.collect([live(2 * MIN)], T0, L);
  reg.v = JSON.stringify([]); rows = B.collect([live(2 * MIN)], T0 + 3000, L);
  assert.strictEqual(rows[0].c.kind, "delayed"); assert.strictEqual(rows[0].c.late, 2); assert.strictEqual(rows[0].c.sched, S);
  put(cx()); B.collect([live(2 * MIN)], T0 + 6000, L); reg.v = "[]";
  rows = B.collect([live(2 * MIN)], T0 + 9000, L); assert.strictEqual(rows[0].c.kind, "delayed", "reinstated while MTR still lists it");
  // reinstated after MTR had dropped it: no phantom row
  put(cx()); L = led(); B.collect([live(0), mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 })], S - 30000, L);
  B.collect([mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 })], S + 5000, L); reg.v = "[]";
  rows = B.collect([mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 })], S + 8000, L);
  assert(!rows.some(r => r.c.sched === S && r.c.kind === "cancelled"), "reinstating after MTR dropped the row removes the cancelled row");

  // a board loaded after MTR dropped the row still draws it from the record
  put(cx()); const other = mk(S + 20 * MIN, 0, true, false, { platformId: "1", routeId: "7", departureIndex: 5 });
  rows = B.collect([other], S + 5000, led()); const g = rows.find(r => r.c.kind === "cancelled");
  assert(g && g.a.destination === "Lyon" && g.a.routeName === "R1" && g.c.sched === S, "newly loaded board shows the cancelled service from the record");
  rows = B.collect([mk(S + 20 * MIN, 0, true, false, { platformId: "2", platformName: "2", routeId: "7" })], S + 5000, led());
  assert(!rows.some(r => r.c.kind === "cancelled"), "a board that shows other platforms does not draw it");
  put(cx({ t: true })); rows = B.collect([other], S + 5000, led()); assert(!rows.some(r => r.c.kind === "cancelled"), "a terminating service is not on a departures board");

  // identity: another route / platform / a neighbouring service is untouched; a move within 20 s still matches
  put(cx({ rt: "8" })); assert.notStrictEqual(B.collect([live(0)], T0, led())[0].c.kind, "cancelled");
  put(cx({ s: S + 25000 })); assert.notStrictEqual(B.collect([live(0)], T0, led())[0].c.kind, "cancelled", "25 s apart is another service");
  put(cx({ s: S + 5000 })); assert.strictEqual(B.collect([live(0)], T0, led())[0].c.kind, "cancelled", "a 5 s move (schedule-only to live) is the same service");
  // ids are 64-bit: they travel as strings and compare as MTR's own numbers
  put(cx({ pl: "123456789012345678", rt: "987654321098765432" }));
  assert.strictEqual(B.collect([live(0, { platformId: 123456789012345678, routeId: 987654321098765432 })], T0, led())[0].c.kind, "cancelled");

  // exact 64-bit identity: two ids that differ in the last digits collapse to the same double, so only exact strings may tell them apart
  {
    const P1 = "4354543726323262346", P2 = "4354543726323262347", R1 = "-6023826463852366762", R2 = "-6023826463852366763";
    assert.strictEqual(Number(P1), Number(P2), "premise: these ids are the same double"); assert.strictEqual(Number(R1), Number(R2));
    const withIds = (p, r) => live(0, { platformId: Number(p), routeId: Number(r), ids: () => ({ p, r }) });   // numeric fields are what Rhino hands over (lossy)
    // the record's destination is "Ghost" so an unmatched record drawn as a ghost row cannot be mistaken for the live "Lyon" row
    const liveRow = (rows) => rows.find(r => r.a.destination === "Lyon");
    put(cx({ pl: P1, rt: R1, d: "Ghost" }));
    assert.strictEqual(liveRow(B.collect([withIds(P1, R1)], T0, led())).c.kind, "cancelled", "the exact id matches");
    assert.notStrictEqual(liveRow(B.collect([withIds(P2, R1)], T0, led())).c.kind, "cancelled", "a neighbouring platform id is another platform");
    assert.notStrictEqual(liveRow(B.collect([withIds(P1, R2)], T0, led())).c.kind, "cancelled", "a neighbouring route id is another route");
    // a cancellation of the neighbour-platform service only marks that one, even when both are listed
    put(cx({ pl: P2, rt: R1, d: "Ghost" }));
    const both = B.collect([withIds(P1, R1), withIds(P2, R1)], T0, led()).filter(r => r.a.destination === "Lyon");
    assert.strictEqual(both.filter(r => r.c.kind === "cancelled").length, 1, "exactly one of the two neighbours is cancelled");
    // the register only carries ids as exact strings: a Number id is not an id
    reg.v = JSON.stringify([{ pl: 4354543726323262346, rt: 7, s: S, until: S + HOLD, d: "Lyon", n: "", u: "", c: 0, p: "1", t: false }]);
    assert.notStrictEqual(B.collect([live(0)], T0, led())[0].c.kind, "cancelled", "numeric ids are refused rather than rounded");
    // a ghost (MTR dropped the row) is only drawn for a board that has seen that exact platform
    put(cx({ pl: P1, rt: R1 }));
    const seenOther = B.collect([withIds(P2, R2)].map(e => Object.assign(e, { arrival: S + 30 * MIN, departure: S + 30 * MIN })), S + 5000, led());
    assert(!seenOther.some(r => r.c.kind === "cancelled"), "the neighbouring platform's board does not draw it");
    const seenSame = B.collect([withIds(P1, R2)].map(e => Object.assign(e, { arrival: S + 30 * MIN, departure: S + 30 * MIN })), S + 5000, led());
    assert(seenSame.some(r => r.c.kind === "cancelled"), "a board that has seen the exact platform does");
    // reading the exact ids from the arrival's own JSON (the lossy long never reaches the script as digits)
    const json = '{"platformId":' + P1 + ',"routeId":' + R1 + ',"x":1}';
    assert.strictEqual(JSON.stringify(B.exactIds({ arrivalResponse: { json } })), JSON.stringify({ p: P1, r: R1 }));
    assert.strictEqual(B.exactIds({ arrivalResponse: { throws: true } }), null, "unreadable: null, the lossy comparison is the documented fallback");
    assert.strictEqual(B.exactIds({ arrivalResponse: { json: "{}" } }), null);
    const fw = B.fromWrapper(Object.assign(w({ dest: "X", arr: NOW, dep: NOW, dev: 0, rt: true, pl: "1" }), { arrivalResponse: { json } }));
    assert.strictEqual(JSON.stringify(fw.ids()), JSON.stringify({ p: P1, r: R1 })); assert.strictEqual(fw.ids(), fw.ids(), "memoised");
  }

  // arrivals boards and departures boards agree on the same service (the key is arrival - deviation on both)
  const A = load("fra_arr.js"); A.readRegister = () => reg.v; put(cx({ s: S }));
  const arrE = { platformId: "1", routeId: "7", departureIndex: 3, platformName: "1", routeName: "R1", destination: "Lyon", arrival: S + 2 * MIN, departure: S + 2 * MIN + 40000, deviation: 2 * MIN, realtime: true, terminating: false, departed: false };
  const depE = Object.assign({}, arrE);
  assert.strictEqual(A.collect([arrE], T0, { bl: A.newLedger() })[0].c.kind, "cancelled", "arrivals board shows it cancelled");
  assert.strictEqual(B.collect([depE], T0, led())[0].c.kind, "cancelled", "departures board shows it cancelled");
  assert.strictEqual(A.collect([arrE], T0, { bl: A.newLedger() })[0].c.sched, S, "arrival scheduled time unchanged");

  // every theme has the cancelled word in each of its languages, and the register is read by the real theme files
  for (const t of THEMES) {
    const cc = sandbox([]); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", t), "utf8"), cc);
    const X = vm.runInContext("BL", cc), langs = vm.runInContext("BL_THEME.langs", cc), words = X.words("cancelled").split("|");
    assert.strictEqual(words.length, langs.length, t + ": one cancelled word per theme language");
    for (let i = 0; i < langs.length; i++) assert(vm.runInContext("BL.STR.cancelled", cc)[langs[i]], t + ": cancelled has a real " + langs[i] + " translation (not the English fallback)");
  }
  const ru = load("rus.js"); assert(/Отменён/.test(ru.words("cancelled")), "Russian wording");
  const de = load("deu.js"); assert(/Fällt aus/.test(de.words("cancelled")), "German wording");
  const fr = load("fra.js"); assert(/Supprimé/.test(fr.words("cancelled")), "French wording");
  // small and portrait layouts say Cancelled (never "Due", never a countdown), in the theme's language
  put(cx());
  const fraCalls = []; const cf = sandbox(fraCalls); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "fra.js"), "utf8"), cf); cf.BL_THEME && 0;
  vm.runInContext("BL.readRegister = function () { return " + JSON.stringify(reg.v) + "; };", cf);
  const rn2 = Date.now; Date.now = () => NOW;
  try {
    for (const [W, H] of [[64, 12], [32, 8], [16, 32], [128, 32]]) {
      fraCalls.length = 0;
      const es = [E("Lyon", 10, 0, true, "1", { rid: 7, pid: 1, idx: 3 }), E("Nice", 14, 0, true, "1", { rid: 8, pid: 1, idx: 4 }), E("Lille", 18, 0, true, "1", { rid: 9, pid: 1, idx: 5 })];
      es[0].arr = es[0].dep = S; es[0].dev = 0;
      for (const dt of [0, 8000, 16000]) { Date.now = () => NOW + dt; cf.render({}, {}, mkPids(W, H, es)); }   // every page of the board
      const t = fraCalls.filter(d => d.kind === "text").map(d => d.text);
      assert(t.some(x => /Supprimé/.test(x)), `${W}x${H}: the cancelled service says Supprimé`);
      assert(!t.some(x => x === "Imminent"), `${W}x${H}: a cancelled service is never "Imminent"/Due`);
      if (W === 16) { fraCalls.length = 0; Date.now = () => NOW; cf.render({}, {}, mkPids(W, H, es));
        const once = fraCalls.filter(d => d.kind === "text").map(d => d.text), at = once.findIndex(x => /Lyon/.test(x));
        assert.strictEqual(once.filter(x => /Supprimé/.test(x)).length, 1, "portrait lists the cancelled row once");
        assert(once.findIndex(x => /Nice/.test(x)) < at, "the featured next train is the first running service (Nice), the cancelled Lyon is listed below"); }
    }
  } finally { Date.now = rn2; }
  // the national RZD layout has no status column: its delay column carries the word
  {
    const rc = []; const cr = sandbox(rc); vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "rus.js"), "utf8"), cr);
    vm.runInContext("BL.readRegister = function () { return " + JSON.stringify(reg.v) + "; };", cr);
    const rn3 = Date.now;
    try {
      for (const [W, H] of [[128, 32], [64, 12], [32, 8]]) {
        rc.length = 0;
        const es = [E("Lyon", 10, 0, true, "1", { rid: 7, pid: 1, idx: 3 }), E("Nice", 14, 0, true, "1", { rid: 8, pid: 1, idx: 4 })]; es[0].arr = es[0].dep = S; es[0].dev = 0;
        for (const dt of [0, 8000, 16000]) { Date.now = () => NOW + dt; cr.render({}, {}, mkPids(W, H, es)); }
        const t = rc.filter(d => d.kind === "text").map(d => d.text);
        assert(t.some(x => /Отменён/.test(x)), `RZD ${W}x${H}: the cancelled service says Отменён`);
      }
    } finally { Date.now = rn3; }
  }
  reg.v = null;
}

const out = process.argv.indexOf("--dump");
if (out > 0) fs.writeFileSync(process.argv[out + 1], JSON.stringify(dump));
console.log(`board tests passed: ${Object.keys(dump).length} theme/layout/scenario renders, pure logic checks`);
