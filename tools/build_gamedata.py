"""Build data/src/main/assets/gamedata.json from github.com/RaidTheory/arcraiders-data (MIT).

Usage:
  python tools/build_gamedata.py <path to an unzipped arcraiders-data checkout, or its .zip> [out.json]

Same rules as the prototype's build_gamedata.py, plus structured workshop modules, quests and
projects so ARC Tracker progress can be turned into "still needed" materials. The app's weekly
refresh (GameDataParser.kt) applies the same rules to the same files: keep the two in step.
"""
import datetime, glob, json, os, sys, zipfile

src = sys.argv[1]
out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), '..', 'data', 'src', 'main', 'assets', 'gamedata.json')

if src.endswith('.zip'):
    z = zipfile.ZipFile(src)
    root = z.namelist()[0].split('/')[0]
    names = [n[len(root) + 1:] for n in z.namelist()]
    def ls(prefix): return sorted(n for n in names if n.startswith(prefix) and n.endswith('.json') and n.count('/') == prefix.count('/'))
    def load(p): return json.loads(z.read(root + '/' + p))
else:
    def ls(prefix): return sorted(os.path.relpath(f, src).replace('\\', '/') for f in glob.glob(os.path.join(src, prefix, '*.json')))
    def load(p): return json.load(open(os.path.join(src, p), encoding='utf-8'))

en = lambda x: (x or {}).get('en') if isinstance(x, dict) else x

def reqs(lst, ids):
    req = {}
    for r in lst or []:
        if isinstance(r, dict) and r.get('itemId') in ids and (r.get('quantity') or 0) > 0:
            req[r['itemId']] = req.get(r['itemId'], 0) + int(r['quantity'])
    return req

items = []
for f in ls('items/'):
    d = load(f)
    cb = d.get('craftBench'); cb = cb if isinstance(cb, list) else ([cb] if cb else [])
    it = {'id': d['id'], 'n': en(d.get('name')) or d['id'], 't': d.get('type') or 'Misc', 'r': d.get('rarity'),
          'v': int(d.get('value') or 0), 's': int(d.get('stackSize') or 1)}
    if d.get('recipe'):
        it['rc'] = d['recipe']; it['b'] = [b for b in cb if b != 'in_raid']
        it['bl'] = int(d.get('stationLevelRequired') or 1); it['q'] = int(d.get('craftQuantity') or 1)
    if d.get('recyclesInto'): it['ry'] = d['recyclesInto']
    if d.get('questItem'): it['qi'] = 1
    items.append(it)
ids = {i['id'] for i in items}

benches, modules = {}, []
for f in ls('hideout/'):
    d = load(f)
    benches[d['id']] = en(d.get('name')) or d['id']
    levels = [{'level': int(L['level']), 'req': reqs(L.get('requirementItemIds'), ids)} for L in d.get('levels', [])]
    modules.append({'id': d['id'], 'n': benches[d['id']], 'max': int(d.get('maxLevel') or len(levels)), 'levels': levels})
benches['in_raid'] = 'In raid'

projects = []
for p in load('projects.json'):
    if p.get('disabled'): continue
    phases = [{'phase': i + 1, 'n': en(ph.get('name')) or '', 'req': reqs(ph.get('requirementItemIds'), ids)}
              for i, ph in enumerate(p.get('phases', []))]
    projects.append({'id': p['id'], 'n': en(p.get('name')) or p['id'], 'phases': phases})

quests = []
for f in ls('quests/'):
    q = load(f)
    quests.append({'id': q['id'], 'n': en(q.get('name')) or q['id'], 'req': reqs(q.get('requiredItemIds'), ids)})

data = {'source': 'RaidTheory/arcraiders-data', 'builtAt': datetime.date.today().isoformat(),
        'items': items, 'benches': benches, 'modules': modules, 'quests': quests, 'projects': projects}
with open(out, 'w', encoding='utf-8') as fh:
    json.dump(data, fh, separators=(',', ':'), ensure_ascii=False)
print(len(items), 'items,', len(modules), 'modules,', len(quests), 'quests,', len(projects), 'projects,', os.path.getsize(out), 'bytes')
