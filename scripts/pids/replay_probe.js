#!/usr/bin/env node
// Replays a recorded arrivals probe (docs/evidence/**/probe.txt: one `now=.. plat=.. route=.. idx=.. arr=.. dep=.. dev=.. rt=.. term=.. dest=..` row per line)
// through the real board.js ledger and reports how stable the scheduled times and row order were. Usage: replay_probe.js probe.txt [boundary_now ...]
// A boundary is a poll time (the `now` value); the report is split before/after each one (e.g. a depot regeneration).
const fs = require("fs"), path = require("path"), vm = require("vm");
const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-pids", "assets", "borderlink_pids");
const ctx = vm.createContext({ Date, Resources: { id: s => s }, include: id => vm.runInContext(fs.readFileSync(path.join(PACK, id.replace("borderlink_pids:", "")), "utf8"), ctx), console });
vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "themes", "deu.js"), "utf8"), ctx);
const BL = vm.runInContext("BL", ctx);
const polls = {};
for (const l of fs.readFileSync(process.argv[2], "utf8").split("\n")) { const m = {}; l.replace(/(\w+)=(\S+)/g, (_, k, v) => (m[k] = v)); if (m.now && m.arr) (polls[m.now] = polls[m.now] || []).push(m); }
const times = Object.keys(polls).map(Number).sort((a, b) => a - b), bounds = process.argv.slice(3).map(Number);
const led = { bl: BL.newLedger() }, first = {}, drift = {}, orderBreaks = [], created = {};
let prevOrder = null, prevIds = new Set(), churn = [];
for (const now of times) {
  const list = polls[now].map(m => ({ arrival: +m.arr, departure: +m.dep, deviation: +m.dev, realtime: m.rt === "true", terminating: m.term === "true", departed: false,
    platformId: m.plat, routeId: m.route, departureIndex: +m.idx, platformName: m.plat, routeName: m.route, destination: m.dest }));
  const rows = BL.collect(list, now, led), ids = new Set(rows.map(r => r.rec.id));
  for (const r of rows) { if (first[r.rec.id] === undefined) { first[r.rec.id] = r.c.sched; created[r.rec.id] = now; } drift[r.rec.id] = Math.max(drift[r.rec.id] || 0, Math.abs(r.c.sched - first[r.rec.id])); }
  for (let i = 1; i < rows.length; i++) if (rows[i - 1].c.sched > rows[i].c.sched) orderBreaks.push(now);
  // rows that were visible and vanished that were not near their scheduled time = lost on the board
  const lost = [...prevIds].filter(id => !ids.has(id)).length, added = [...ids].filter(id => !prevIds.has(id)).length;
  churn.push({ now, rows: rows.length, lost, added, departed: rows.filter(r => r.c.kind === "departed").length });
  prevIds = ids;
}
const seg = (a, b) => churn.filter(c => c.now >= a && c.now < b);
const edges = [-Infinity, ...bounds, Infinity];
console.log(`polls ${times.length}, distinct services ${Object.keys(first).length}, max scheduled-time drift ${Math.max(0, ...Object.values(drift))} ms, order violations ${orderBreaks.length}`);
for (let i = 0; i < edges.length - 1; i++) { const s = seg(edges[i], edges[i + 1]); if (!s.length) continue;
  console.log(`segment ${i} (${s.length} polls): rows ${Math.min(...s.map(c => c.rows))}..${Math.max(...s.map(c => c.rows))}, rows lost ${s.reduce((a, c) => a + c.lost, 0)}, rows added ${s.reduce((a, c) => a + c.added, 0)}, departed shown in ${s.filter(c => c.departed).length} polls`); }
