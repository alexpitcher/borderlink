#!/usr/bin/env node
// Design preview of the large boards without a Minecraft client: runs the real layout (large.js) on sample data and writes the draw calls as JSON,
// which scripts/pids/preview_large.py paints with PIL using the shipped fonts (same size/shrink rules as the in-game java.awt painter).
// usage: node scripts/pids/preview_large.js <theme> <size> <mode> [scenario]   -> JSON on stdout.  scenario: normal | delay
const fs = require("fs"), path = require("path"), vm = require("vm");
const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-pids", "assets", "borderlink_pids");
const [theme = "fra", size = "10x4", mode = "both", scenario = "normal"] = process.argv.slice(2);
const NOW = Date.UTC(2026, 0, 1, 14, 30, 0), MIN = 60000;
const ctx = { Packages: { org: { mtr: { core: { tool: { Utilities: { getJsonObjectFromData: x => x.json } } } } }, com: { lx862: { mtrscripting: { mod: { impl: { mtr: { util: { ante: { ANTEGlobalRegisterJS: { get: () => null, put() {} } } } } } } } } } },
  Resources: { id: s => s }, Date, console, GraphicsTexture: function () {}, RawMeshBuilder: function () {}, RawModel: function () {}, DynamicModelHolder: function () {}, Matrices: function () {} };
ctx.include = id => vm.runInContext(fs.readFileSync(path.join(PACK, id.replace("borderlink_pids:", "")), "utf8"), ctx);
vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(PACK, "scripts", "large", `${theme}_${size}_${mode}.js`), "utf8"), ctx);
const BL = vm.runInContext("BL", ctx), L = vm.runInContext("BL_LARGE", ctx);
const dests = ["London Central", "Berlin Hbf", "Paris Nord", "Amsterdam Centraal", "Bruxelles-Midi", "Luxembourg", "Wien Hbf", "Dublin Connolly", "Москва Курская", "Köln Hbf"];
const ent = (i) => { const dep = 2 + i * 3, dev = scenario === "delay" && i === 1 ? 95 : scenario === "delay" && i === 0 ? 40 : 0;
  return { platformId: String(1 + i % 3), routeId: "7", departureIndex: i, destination: dests[i % dests.length], arrival: NOW + dep * MIN + dev * 1000, departure: NOW + dep * MIN + dev * 1000, deviation: dev * 1000, realtime: i % 4 !== 3,
    terminating: false, departed: false, arrived: scenario === "delay" && i < 2, routeName: "RE" + (1 + i % 3), routeNumber: "RE" + (1 + i % 3), routeColor: [0x1E88E5, 0xE53935, 0x43A047][i % 3], platformName: String(1 + i % 3), origin: null }; };
const ents = Array.from({ length: 16 }, (_, i) => ent(i));
Date.now = () => NOW;
const calls = [], G = { rect: (x, y, w, h, c) => calls.push(["rect", x, y, w, h, c]), rrect: (x, y, w, h, r, c) => calls.push(["rrect", x, y, w, h, r, c]),
  strike: (a, b, c2, d, col) => calls.push(["strike", a, b, c2, d, col]), text: (s, x, y, w, h, c, a, b) => calls.push(["text", String(s), x, y, w, h, c, a || "l", !!b]) };
const dat = { dep: [], arr: [], station: "Paris Nord|Paris North" }, sd = { bl: BL.newLedger() }, sa = { bl: BL.newLedger() };
if (L.mode !== "arrivals") dat.dep = BL.LG.rowsFor(ents, NOW, sd, "departures", "");
if (L.mode !== "departures") dat.arr = BL.LG.rowsFor(ents, NOW, sa, "arrivals", "");
BL.LG.layout(G, dat, NOW + 1000);
process.stdout.write(JSON.stringify({ w: L.w, h: L.h, calls, theme: vm.runInContext("BL_THEME", ctx).bg }));
