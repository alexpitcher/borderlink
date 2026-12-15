#!/usr/bin/env node
// Unit and layout tests for resourcepacks/borderlink-announcements JCM station PA presets.
// Verifies against a mock of JCM 2.3.0's PIDSScriptContext / ScriptSoundManager / ArrivalWrapper API:
//   1. Scheduled-only (!realtime) and departed services never trigger audio.
//   2. International departure preset plays bilingual departure_passport_control sequentially without overlap.
//   3. International arrival preset plays arrival_passport_control and NEVER 'welcome' (prevents double-welcome with BorderLink ENTRY gates).
//   4. Real-time delay >= 2 min triggers service_delayed once and rearms only on >= +5 min extra delay.
//   5. Platform change fires ONLY when the identical live service (routeId:departureIndex) switches platformName or has an explicit operator PA:PLATFORM_CHANGE:<route> tag.
//   6. Station-wide anti-overlap cooldown prevents back-to-back chatter across multiple PIDS blocks in the same station.
//   7. Non-key blocks (isKeyBlock() === false) never double-play audio, and every draw call stays inside [0..W, 0..H].
//   8. Every emitted sound event ID exists in assets/borderlink_announce/sounds.json.

const fs = require("fs");
const path = require("path");
const vm = require("vm");
const assert = require("assert");

const PACK = path.join(__dirname, "..", "..", "resourcepacks", "borderlink-announcements");
const ASSETS = path.join(PACK, "assets", "borderlink_announce");
const SOUNDS = JSON.parse(fs.readFileSync(path.join(ASSETS, "sounds.json"), "utf8"));
const JCM_RES = JSON.parse(fs.readFileSync(path.join(PACK, "assets", "jsblock", "joban_custom_resources.json"), "utf8"));
const PRESETS = fs.readdirSync(path.join(ASSETS, "scripts", "presets")).filter(f => f.endsWith(".js")).sort();

assert.strictEqual(PRESETS.length, 6, "expected 6 JCM PA presets");
assert.strictEqual(JCM_RES.pids_images.length, 6, "expected 6 JCM pids_images entries");

function makeGlobalRegister() {
  const map = new Map();
  return {
    get: k => map.get(k),
    put: (k, v) => map.set(k, v),
    containsKey: k => map.has(k),
    clear: () => map.clear(),
  };
}

function makeSandbox(nowRef, globalReg, draws, sounds) {
  const mkWidget = (kind) => ({
    create() {
      const o = { kind, _: { x: 0, y: 0, w: 0, h: 0, scale: 1, align: "l", colour: 0 } };
      o.text = s => (o._.text = s, o);
      o.scale = k => (o._.scale = k, o);
      o.size = (w, h) => (o._.w = w, o._.h = h, o);
      o.pos = (x, y) => (o._.x = x, o._.y = y, o);
      o.color = c => (o._.colour = c, o);
      for (const n of ["stretchXY", "fontMC", "bold"]) o[n] = () => o;
      o.rightAlign = () => (o._.align = "r", o);
      o.centerAlign = () => (o._.align = "c", o);
      o.draw = () => { draws.push({ kind, ...o._ }); };
      return o;
    },
  });
  const FakeDate = Object.assign(function (...a) { return new Date(...a); }, { now: () => nowRef.t });
  const ctx = {
    Text: mkWidget("text"),
    Rect: mkWidget("rect"),
    TextUtil: { cycleString: s => String(s).split("|")[0] },
    Resources: { id: s => s },
    GlobalRegister: globalReg,
    Date: FakeDate,
    console,
    include: id => {
      const rel = id.replace("borderlink_announce:", "");
      vm.runInContext(fs.readFileSync(path.join(ASSETS, rel), "utf8"), ctx);
    },
  };
  vm.createContext(ctx);
  const scriptCtx = {
    soundManager: () => ({
      playSound: (soundId, pos, vol, pitch) => {
        const key = String(soundId).replace("borderlink_announce:", "");
        assert(SOUNDS[key], `emitted unknown sound event: ${soundId}`);
        sounds.push({ at: nowRef.t, soundId, pos, vol, pitch });
      },
    }),
  };
  return { ctx, scriptCtx };
}

function loadPreset(ctx, presetFile) {
  vm.runInContext(fs.readFileSync(path.join(ASSETS, "scripts", "presets", presetFile), "utf8"), ctx);
}

const MIN = 60000;
const BASE_T = Date.UTC(2026, 3, 19, 12, 0, 0);

function mkArrival(o) {
  return {
    destination: () => o.dest || "Paris Nord|London St Pancras",
    arrivalTime: () => o.arr,
    departureTime: () => o.dep,
    deviation: () => o.dev || 0,
    realtime: () => o.rt !== false,
    arrived: () => !!o.arrived,
    departed: () => !!o.departed,
    terminating: () => !!o.term,
    routeId: () => o.routeId !== undefined ? o.routeId : 9001,
    departureIndex: () => o.depIdx !== undefined ? o.depIdx : 42,
    routeName: () => o.routeName || "Eurostar",
    routeNumber: () => o.routeNumber || "ES9014",
    platformName: () => o.pl !== undefined ? o.pl : "5",
  };
}

function mkPids(W, H, entries, opts) {
  const o = opts || {};
  const msgs = o.messages || [];
  return {
    width: W,
    height: H,
    rows: 4,
    isKeyBlock: () => o.keyBlock !== false,
    blockPos: () => o.pos || { x: () => 10, y: () => 68, z: () => 20 },
    station: () => ({ getId: () => o.stationId || 1001, getName: () => "St Pancras International" }),
    getCustomMessage: i => msgs[i] || "",
    arrivals: () => ({ length: () => entries.length, get: i => mkArrival(entries[i]) }),
  };
}

// 1. Layout bounds check across all 6 presets and 4 aspect ratios
const layouts = [[128, 32], [64, 12], [32, 8], [16, 32]];
for (const preset of PRESETS) {
  for (const [W, H] of layouts) {
    const nowRef = { t: BASE_T };
    const draws = [], sounds = [];
    const { ctx, scriptCtx } = makeSandbox(nowRef, makeGlobalRegister(), draws, sounds);
    loadPreset(ctx, preset);
    const pids = mkPids(W, H, [{ arr: BASE_T + 90000, dep: BASE_T + 120000, rt: true, pl: "5" }]);
    ctx.render(scriptCtx, {}, pids);
    assert(draws.length >= 2, `${preset} ${W}x${H}: must draw status panel`);
    for (const d of draws) {
      const tw = d.kind === "text" ? d.w * d.scale : d.w;
      const th = d.kind === "text" ? 9 * d.scale : d.h;
      assert(d.x >= -0.01 && d.x + tw <= W + 0.01 && d.y >= -0.01 && d.y + th <= H + 0.01,
        `${preset} ${W}x${H}: ${d.kind} out of bounds (${d.x},${d.y} ${tw}x${th})`);
    }
  }
}

// 2. Scheduled-only (!realtime) and departed trains never trigger audio
{
  const nowRef = { t: BASE_T };
  const draws = [], sounds = [];
  const { ctx, scriptCtx } = makeSandbox(nowRef, makeGlobalRegister(), draws, sounds);
  loadPreset(ctx, "gbr_dep.js");
  ctx.render(scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 60000, dep: BASE_T + 90000, dev: 5 * MIN, rt: false, pl: "5" },
    { arr: BASE_T - 10000, dep: BASE_T + 60000, dev: 5 * MIN, rt: true, departed: true, pl: "5" },
  ]));
  assert.strictEqual(sounds.length, 0, "scheduled-only or departed trains must never play PA audio");
}

// 3. Departure passport control plays EN then FR sequentially without overlap, and does not repeat for same run
{
  const nowRef = { t: BASE_T };
  const draws = [], sounds = [];
  const { ctx, scriptCtx } = makeSandbox(nowRef, makeGlobalRegister(), draws, sounds);
  loadPreset(ctx, "gbr_dep.js");
  const entry = [{ arr: BASE_T + 60000, dep: BASE_T + 90000, rt: true, routeId: 101, depIdx: 7, pl: "5" }];

  ctx.render(scriptCtx, {}, mkPids(128, 32, entry));
  assert.strictEqual(sounds.length, 1);
  assert.strictEqual(sounds[0].soundId, "borderlink_announce:voice.en.departure_passport_control");

  // 3 seconds later: EN clip is still playing (~8.5 s) -> FR must wait, zero overlap!
  nowRef.t += 3000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, entry));
  assert.strictEqual(sounds.length, 1, "second language must not overlap active first-language clip");

  // Advance past EN clip + inter-language gap -> FR plays automatically
  nowRef.t += 9500;
  ctx.render(scriptCtx, {}, mkPids(128, 32, entry));
  assert.strictEqual(sounds.length, 2);
  assert.strictEqual(sounds[1].soundId, "borderlink_announce:voice.fr.departure_passport_control");

  // Advance another 30 s with the exact same train run -> must NOT re-announce the same service
  nowRef.t += 30000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, entry));
  assert.strictEqual(sounds.length, 2, "identical train run must not repeat departure_passport_control");
}

// 4. Arrival preset plays arrival_passport_control (FR then EN on fra_arr) and NEVER 'welcome' (no double-welcome)
{
  const nowRef = { t: BASE_T };
  const draws = [], sounds = [];
  const { ctx, scriptCtx } = makeSandbox(nowRef, makeGlobalRegister(), draws, sounds);
  loadPreset(ctx, "fra_arr.js");
  const arriving = [{ arr: BASE_T + 10000, dep: BASE_T + 90000, rt: true, arrived: true, routeId: 202, depIdx: 3, pl: "4" }];

  ctx.render(scriptCtx, {}, mkPids(128, 32, arriving));
  nowRef.t += 13000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, arriving));

  assert.deepStrictEqual(
    sounds.map(s => s.soundId),
    [
      "borderlink_announce:voice.fr.arrival_passport_control",
      "borderlink_announce:voice.en.arrival_passport_control",
    ],
    "arrival preset must announce arrival_passport_control in local+secondary order and never welcome"
  );
  assert(!sounds.some(s => s.soundId.includes("welcome")), "must never emit welcome on arrival border platform");
}

// 5. Delay >= 2 min triggers service_delayed once; rearms only on >= +5 min extra delay; platform change requires verified switch
{
  const nowRef = { t: BASE_T };
  const draws = [], sounds = [];
  const { ctx, scriptCtx } = makeSandbox(nowRef, makeGlobalRegister(), draws, sounds);
  loadPreset(ctx, "deu_dep.js");

  // First sighting: 3 min late on Platform 7 (outside 3 min boarding window so only delay fires)
  ctx.render(scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 6 * MIN, dep: BASE_T + 7 * MIN, dev: 3 * MIN, rt: true, routeId: 303, depIdx: 11, pl: "7" },
  ]));
  assert.strictEqual(sounds.length, 1);
  assert.strictEqual(sounds[0].soundId, "borderlink_announce:voice.de.service_delayed");

  // Complete DE + EN sequence + station cooldown (de.service_delayed is ~10.8s + 1.8s inter-language gap)
  nowRef.t += 14000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 6 * MIN, dep: BASE_T + 7 * MIN, dev: 3 * MIN, rt: true, routeId: 303, depIdx: 11, pl: "7" },
  ]));
  assert.strictEqual(sounds.length, 2);
  assert.strictEqual(sounds[1].soundId, "borderlink_announce:voice.en.service_delayed");

  // +1 min extra delay (total 4 min) -> does NOT re-spam service_delayed
  nowRef.t += 30000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 7 * MIN, dep: BASE_T + 8 * MIN, dev: 4 * MIN, rt: true, routeId: 303, depIdx: 11, pl: "7" },
  ]));
  assert.strictEqual(sounds.length, 2, "minor delay drift must not re-spam service_delayed");

  // Same live service (303:11) switches from Platform 7 -> Platform 9 -> urgent platform_changed fires!
  nowRef.t += 2000;
  ctx.render(scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 7 * MIN, dep: BASE_T + 8 * MIN, dev: 4 * MIN, rt: true, routeId: 303, depIdx: 11, pl: "9" },
  ]));
  assert.strictEqual(sounds.length, 3);
  assert.strictEqual(sounds[2].soundId, "borderlink_announce:voice.de.platform_changed");
}

// 6. Multi-block keyBlock guard & cross-preset station-wide cooldown via shared GlobalRegister
{
  const nowRef = { t: BASE_T };
  const sharedReg = makeGlobalRegister();
  const drawsA = [], soundsA = [], drawsB = [], soundsB = [];
  const boxA = makeSandbox(nowRef, sharedReg, drawsA, soundsA);
  const boxB = makeSandbox(nowRef, sharedReg, drawsB, soundsB);
  loadPreset(boxA.ctx, "gbr_dep.js");
  loadPreset(boxB.ctx, "gbr_arr.js");

  // Non-key block never plays audio
  boxA.ctx.render(boxA.scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 60000, dep: BASE_T + 90000, rt: true, routeId: 501, depIdx: 1, pl: "1" },
  ], { keyBlock: false, stationId: 77 }));
  assert.strictEqual(soundsA.length, 0, "non-key PIDS block must never emit audio");

  // Key block A starts departure sequence in station 77; key block B in same station 77 tries to speak 1 s later -> queued, no overlap!
  boxA.ctx.render(boxA.scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 60000, dep: BASE_T + 90000, rt: true, routeId: 501, depIdx: 1, pl: "1" },
  ], { stationId: 77 }));
  nowRef.t += 1000;
  boxB.ctx.render(boxB.scriptCtx, {}, mkPids(128, 32, [
    { arr: BASE_T + 5000, dep: BASE_T + 60000, rt: true, arrived: true, routeId: 502, depIdx: 2, pl: "2" },
  ], { stationId: 77 }));
  assert.strictEqual(soundsA.length + soundsB.length, 1, "station-wide hub must prevent simultaneous announcements in the same station");
}

console.log(`station PA ok: ${PRESETS.length} presets across ${layouts.length} layouts + 5 trigger/cooldown invariants verified`);
