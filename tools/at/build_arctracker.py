"""Writes app/src/main/assets/arctracker.json: workshop, Outpost, project and Research Station
costs as ARC Tracker published them (read through ARC Tracker's game data on 19 Dec 2026).
Usage: python3 build_arctracker.py <research.txt> <out.json>"""
import json, sys, time
R, OUT = sys.argv[1], sys.argv[2]

def req(s):
    return {k: int(v) for k, v in (p.split(':') for p in s.split(',') if p)}

stations = [
 ("workbench", "Workbench", []),
 ("equipment_bench", "Gear Bench", [("plastic_parts:25,fabric:30", None), ("power_cable:3,electrical_components:5,hornet_driver:5", None), ("industrial_battery:3,advanced_electrical_components:5,bastion_cell:6", None)]),
 ("explosives_bench", "Explosives Station", [("chemicals:50,arc_alloy:6", None), ("synthesized_fuel:3,crude_explosives:5,pop_trigger:5", None), ("laboratory_reagents:3,explosive_compound:5,rocketeer_driver:3", None)]),
 ("med_station", "Medical Lab", [("fabric:50,arc_alloy:6", None), ("cracked_bioscanner:2,durable_cloth:5,tick_pod:8", None), ("rusted_shut_medical_kit:3,antiseptic:8,surveyor_vault:5", None)]),
 ("refiner", "Refiner", [("metal_parts:60,arc_powercell:5", None), ("toaster:3,arc_motion_core:5,fireball_burner:8", None), ("motor:3,arc_circuitry:10,bombardier_cell:6", None)]),
 ("utility_bench", "Utility Station", [("plastic_parts:50,arc_alloy:6", None), ("damaged_heat_sink:2,electrical_components:5,snitch_scanner:6", None), ("fried_motherboard:3,advanced_electrical_components:5,leaper_pulse_unit:4", None)]),
 ("weapon_bench", "Gunsmith", [("metal_parts:20,rubber_parts:30", None), ("rusted_tools:3,mechanical_components:5,wasp_driver:8", None), ("rusted_gear:3,advanced_mechanical_components:5,sentinel_firing_core:4", None), ("radial_press:3,magnetic_accelerator:3,emperor_modulator:1", "Needs 4 Outpost rooms")]),
 ("research_station", "Research Station", [("planks:35,battered_paperback:5,mini_pump:3", "Needs 1 Outpost room"), ("calculator:3,raider_logbook:3,skulker_targeter:5", "Needs 2 Outpost rooms"), ("differential_microphone:3,exodus_technical_handbook:3,bully_fragmenter:6", "Needs 3 Outpost rooms"), ("thermal_shaker:3,arc_data_module:3,frigate_inductor:1", "Needs 4 Outpost rooms")]),
 ("scrappy", "Scrappy", [("", None), ("dog_collar:1", None), ("lemon:3,apricot:3", None), ("prickly_pear:6,olives:6,cat_bed:1", None), ("mushroom:12,apricot:12,very_comfortable_pillow:3", None)]),
]
notes = {"workbench": "Built from the start. It has no upgrades.", "scrappy": "Level 1 is free."}
out = {"source": "ARC Tracker", "at": int(time.time() * 1000), "stations": [], "outpost": [], "projects": [], "research": [],
       "rp": {"battered_paperback": 50, "raider_logbook": 100, "exodus_technical_handbook": 150, "arc_data_module": 200, "frigate_diagnostic_node": 1000}}
for sid, n, lv in stations:
    st = {"id": sid, "n": n, "levels": []}
    if sid in notes: st["note"] = notes[sid]
    for i, (r, pre) in enumerate(lv, 1):
        e = {"l": i, "req": req(r)}
        if pre: e["pre"] = pre
        st["levels"].append(e)
    out["stations"].append(st)

out["outpost"] = [
 {"id": "outpost_room_2", "n": "Outpost: 2nd room", "req": req("cable_stripper:3,sheetmetal:20,steel_cable:3"), "pre": "Any of Panoramic, Timeless or Chalet Room. Unlocks Research Station level 2."},
 {"id": "outpost_room_3", "n": "Outpost: 3rd room", "req": req("epoxy_bucket:3,hand_drill:3,planks:35"), "pre": "Unlocks Research Station level 3."},
 {"id": "outpost_room_4", "n": "Outpost: 4th room", "req": req("insulation_roll:3,laser_level:3,sheetmetal:40"), "pre": "Studious Room is also offered. Unlocks Research Station level 4 and Gunsmith level 4."},
]

P = lambda n, r="", x=None: {"n": n, "req": req(r), **({"x": x} if x else {})}
out["projects"] = [
 {"id": "trophy_display_project", "n": "Trophy Display", "phases": [
   P("Roaming Threats", "rusted_bolts:3,pop_trigger:15,tick_pod:15,surveyor_vault:5"),
   P("Soaring Menaces", "spotter_relay:10,expired_respirator:3,wasp_driver:20,hornet_driver:15"),
   P("Ferocious Foes", "arc_performance_steel:10,shredder_gyro:5,leaper_pulse_unit:10,bastion_cell:5"),
   P("Dominant Dangers", "arc_synthetic_resin:10,magnetic_accelerator:10,rocketeer_driver:8,queen_reactor:3"),
   P("Imposing Behemoths", "exodus_modules:5,geiger_counter:3,bombardier_cell:8,matriarch_reactor:3")]},
 {"id": "the_guests_have_arrived_project", "n": "The Guests Have Arrived", "phases": [
   P("Presents", "bloated_tuna_can:2,bully_fragmenter:2,insulation_roll:2,candleberries:15"),
   P("Food", "expired_pasta:2,vaporizer_regulator:2,fancy_plate:2,candleberries:15"),
   P("Party Like The Ferrovians", x=["Snowball fight during Flickering Flames (10 times)"]),
   P("A Favor for Vaulto", x=["Extract together with other Raiders (2 times)"]),
   P("Decisive Action", x=["Deal 1,500 damage to ARC"])]},
 {"id": "flickering_flames_project", "n": "Flickering Flames", "phases": [
   P("Banquet Basics", "durable_cloth:10,battery:10,pop_trigger:5,candleberries:5"),
   P("Lights and Tableware", "advanced_electrical_components:5,silver_teaspoon_set:2,firefly_burner:5,candleberries:10"),
   P("Clear The Way", x=["Heal Raiders or fight fire-wielding ARC"])]},
 {"id": "souls_offering_project", "n": "Soul's Offering", "phases": [
   P("Construct Vaulto's Offering", "dead_flowers:1,rock_salt:2,arc_alloy:15,expired_respirator:1"),
   P("Construct Ferrovia's Offering", "dead_flowers:3,railway_lantern:2,advanced_arc_powercell:15,remote_raider_flare:10"),
   P("Construct Murteta's Offering", "fancy_plate:2,mask_fragment:1,insulation_roll:1,fertilizer:5"),
   P("Honor The Fallen", x=["Set off a firework on the Santa Maria Houses rooftop"])]},
 {"id": "sheltered_retreat_project", "n": "Sheltered Retreat", "phases": [
   P("Research topside living conditions", x=["Inspect standing structures topside"]),
   P("Gather building materials", "planks:3,sheetmetal:5,arc_alloy:10,advanced_electrical_components:3"),
   P("Safeguard the building site", x=["Distract and destroy ARC at the building site"])]},
 {"id": "phantom_targets_project", "n": "Phantom Targets (Part 1)", "phases": [
   P("Upgrade Cargo Elevator Antennas", x=["Upgrade 3 Cargo Elevator antennas"]),
   P("Test ARC Parts for Irregular Behavior", x=["Deal 1,000 damage to ARC"]),
   P("Test Multiple ARC Destruction Methods", x=["Destroy ARC with fire, energy and launcher damage"])]},
 {"id": "phantom_targets_part_2_project", "n": "Phantom Targets (Part 2)", "phases": [
   P("Bring In Glitched Wasp Parts for Testing", "glitched_arc_power_converter:10,glitched_arc_transmitter:10,glitched_arc_phased_array:10,advanced_arc_powercell:10"),
   P("Perform Final Tests on Glitched Wasp Parts", "glitched_arc_light_ring:10,glitched_arc_circuitry:10,arc_thermo_lining:10,arc_circuitry:10"),
   P("Conduct One Final Explosive Test", x=["Deal 100 damage to ARC"])]},
]

for line in open(R, encoding="utf-8"):
    slug, n, k, l, rp, r = line.rstrip("\n").split("|")
    e = {"id": slug, "n": n, "k": k, "l": int(l), "rp": int(rp), "req": req(r)}
    if k == "perk": e["x"] = ["Finish its research task in a raid first"]
    out["research"].append(e)

# Outpost furniture catalogue (ARC Tracker get_outposts): id;kind;how;research level;points;craft
import os
FURN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "furniture.txt")
out["furniture"] = []
for line in open(FURN, encoding="utf-8"):
    if line.startswith("#") or not line.strip(): continue
    fid, kind, how, lvl, rp, craft = line.rstrip("\n").split(";")
    e = {"id": fid, "n": fid.replace("_", " ").title(), "k": kind, "how": how, "req": req(craft)}
    if lvl: e["l"] = int(lvl)
    if rp: e["rp"] = int(rp)
    out["furniture"].append(e)

json.dump(out, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
print(len(out["stations"]), len(out["outpost"]), len(out["projects"]), len(out["research"]), len(out["furniture"]))
