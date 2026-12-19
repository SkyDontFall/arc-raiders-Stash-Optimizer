// Runs the prototype's own plan(), matchId() and parsePaste() on fixed scenarios and writes the results
// as golden files for the Kotlin unit tests (core/src/test/resources). Usage: node tools/golden/make_golden.js
const fs = require('fs'), path = require('path');
const here = __dirname, out = path.join(here, '..', '..', 'core', 'src', 'test', 'resources');
const html = fs.readFileSync(path.join(here, 'prototype-index.html'), 'utf8');
const gd = fs.readFileSync(path.join(here, 'prototype-gamedata.js'), 'utf8');
const window = {}; eval(gd); const GAME = window.GAME;
const js = html.slice(html.indexOf('const G=window.GAME'), html.indexOf('function figs('));
const js2 = html.slice(html.indexOf('function findArr('), html.indexOf('let revMeta=null;'));
const api = new Function('window', js + js2 + '\nreturn {plan,matchId,parsePaste,setS:x=>{S=Object.assign(fresh(),x)},FURN,I};')({ GAME });

// Seeded random so the goldens are reproducible.
let seed = 12345; const rnd = () => (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
const ids = GAME.items.map(i => i.id);
const EXAMPLE = {metal_parts:187,plastic_parts:94,rubber_parts:112,fabric:73,chemicals:88,wires:41,electrical_components:24,mechanical_components:19,steel_spring:21,duct_tape:17,arc_alloy:23,oil:19,simple_gun_parts:16,arc_powercell:9,battery:18,durable_cloth:16,bandage:12,herbal_bandage:6,shield_recharger:9,light_ammo:320,medium_ammo:185,heavy_ammo:90,ferro_i:2,kettle_i:2,rattler_i:1,light_shield:2,rubber_duck:3,alien_duck:1,film_reel:2,breathtaking_snow_globe:1,rope:7,lemon:16,apricot:14,broken_flashlight:5,damaged_heat_sink:4,dog_collar:2,fried_motherboard:3,rusted_tools:4,cat_bed:2};
const scen = [];
const furnAll = api.FURN.map(f => ({k: f.k}));
scen.push({name: 'example', S: {inv: EXAMPLE, slots: 88, furn: [{k:'sturdy_shelf'},{k:'diner_cupboard'},{k:'battered_weapon_rack'}]}});
scen.push({name: 'example-no-furniture', S: {inv: EXAMPLE, slots: 88}});
scen.push({name: 'example-goals-keep', S: {inv: EXAMPLE, slots: 64, goals: GAME.goals.slice(0, 6).map(g => g.id), keep: {metal_parts: 100, rubber_duck: 3}, furn: [{k:'diner_cupboard'}]}});
scen.push({name: 'example-benches-gear', S: {inv: EXAMPLE, slots: 120, gear: true, bench: {workbench: 1, refiner: 0, med_station: 2, weapon_bench: 3}, never: {light_ammo: 1}}});
scen.push({name: 'example-arc-needs', S: {inv: EXAMPLE, slots: 88, atNeed: {chemicals: 60, wires: 30, fabric: 200}, useAT: true, keep: {wires: 10}, furn: furnAll}});
scen.push({name: 'example-arc-needs-off', S: {inv: EXAMPLE, slots: 88, atNeed: {chemicals: 60}, useAT: false}});
scen.push({name: 'stored', S: {inv: EXAMPLE, slots: 70, out: {rubber_duck: 40, cat_bed: 3}, furn: [{k:'sturdy_den_shelf'},{k:'battered_stash'},{k:'diner_cupboard'}]}});
for (let n = 0; n < 40; n++) {
  const inv = {};
  const count = 5 + Math.floor(rnd() * 60);
  for (let i = 0; i < count; i++) { const id = ids[Math.floor(rnd() * ids.length)]; inv[id] = 1 + Math.floor(rnd() * (rnd() < 0.3 ? 400 : 30)); }
  const furn = []; const fc = Math.floor(rnd() * 5); for (let i = 0; i < fc; i++) furn.push({k: api.FURN[Math.floor(rnd() * api.FURN.length)].k});
  const goals = []; const gc = Math.floor(rnd() * 4); for (let i = 0; i < gc; i++) goals.push(GAME.goals[Math.floor(rnd() * GAME.goals.length)].id);
  const keep = {}; for (const id of Object.keys(inv)) if (rnd() < 0.1) keep[id] = Math.floor(rnd() * 50);
  const bench = {}; for (const b of ['workbench','weapon_bench','equipment_bench','explosives_bench','med_station','refiner','utility_bench']) if (rnd() < 0.4) bench[b] = Math.floor(rnd() * 4);
  const out = {}; if (rnd() < 0.3) for (const id of ids.filter(i => api.I[i].t === 'Trinket').slice(0, 3)) out[id] = 1 + Math.floor(rnd() * 20);
  scen.push({name: 'random-' + n, S: {inv, slots: 64 + 24 * Math.floor(rnd() * 10), furn, goals, keep, bench, gear: rnd() < 0.3, out, atNeed: rnd() < 0.3 ? {metal_parts: 50, wires: 20} : {}, useAT: rnd() < 0.7}});
}
const results = scen.map(sc => {
  api.setS(JSON.parse(JSON.stringify(sc.S)));
  const P = api.plan();
  return {
    name: sc.name, input: sc.S,
    expected: {
      before: P.before, afterCraft: P.afterCraft, afterMove: P.afterMove, furnFree: P.furnFree,
      reserve: P.res,
      crafts: P.craftList.map(c => ({id: c.id, k: c.k, make: c.make, use: c.use, vin: c.vin, vout: c.vout, sv: c.sv, back: c.back})),
      caps: P.caps.map(c => ({k: c.f.k, filled: c.f.s - c.left, items: c.items})),
      sells: P.sells.map(s => ({id: s.id, m: s.m, fs: s.fs, coins: s.coins, gets: s.rec ? s.rec.gets : null, net: s.rec ? s.rec.net : null})),
      inv: P.inv,
    },
  };
});
fs.writeFileSync(path.join(out, 'golden-plans.json'), JSON.stringify({goals: GAME.goals, scenarios: results}));
fs.writeFileSync(path.join(out, 'prototype-items.json'), JSON.stringify({items: GAME.items}));

const pastes = ['Metal Parts 87', '87 x Metal Parts', 'Metal Parts: 87', '12 x Wires', 'Rubber Ducks 3', 'metal part 5',
  'Fabric 40\nChemicals = 7\n3 × Rope\nSomething Unknown 4\nBattery', 'Advanced Electrical 9', 'Arc Alloy - 12',
  '[{"itemId":"metal_parts","quantity":10},{"name":"Wires","count":4},{"id":"rope","qty":2},{"name":{"en":"Fabric"},"amount":5},{"name":"Nope Thing"}]',
  '{"data":{"items":[{"id":"oil","quantity":3},{"name":"Duct Tape","count":0}]}}', 'Light Ammo x 250', 'ARC Powercells 4', 'snow globe 1'];
const pres = pastes.map(t => ({text: t, rows: api.parsePaste(t)}));
fs.writeFileSync(path.join(out, 'golden-paste.json'), JSON.stringify(pres));
console.log(results.length, 'plan scenarios,', pres.length, 'paste cases');
