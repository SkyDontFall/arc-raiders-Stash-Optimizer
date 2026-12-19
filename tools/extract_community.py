"""Reshape the community data repository (RaidTheory/arcraiders-data, MIT) into the
small community.json the app bundles. Usage: python3 extract_community.py <repo dir> <sha> <out.json>
Only reshapes: workshop costs, project phase costs, craft quantity and bench per item."""
import json, glob, sys
R, sha, out = sys.argv[1], sys.argv[2], sys.argv[3]
en = lambda x: (x or {}).get('en') if isinstance(x, dict) else x
items = {}
for f in sorted(glob.glob(R + '/items/*.json')):
    d = json.load(open(f, encoding='utf-8'))
    cb = d.get('craftBench'); cb = cb if isinstance(cb, list) else ([cb] if cb else [])
    it = {'n': en(d.get('name')) or d['id']}
    if d.get('recipe'):
        it['q'] = d.get('craftQuantity', 1)
        it['b'] = [b for b in cb if b != 'in_raid']
        it['bl'] = d.get('stationLevelRequired', 1)
    items[d['id']] = it
hideout, benches = [], {}
for f in sorted(glob.glob(R + '/hideout/*.json')):
    d = json.load(open(f, encoding='utf-8')); benches[d['id']] = en(d.get('name')) or d['id']
    for L in d.get('levels', []):
        req = {r['itemId']: r['quantity'] for r in L.get('requirementItemIds', []) if isinstance(r, dict)}
        if req: hideout.append({'id': 'h_%s_%d' % (d['id'], L['level']), 'n': '%s level %d' % (benches[d['id']], L['level']), 'req': req})
projects = []
for p in json.load(open(R + '/projects.json', encoding='utf-8')):
    if p.get('disabled'): continue
    for i, ph in enumerate(p.get('phases', [])):
        req = {}
        for r in ph.get('requirementItemIds') or []:
            if isinstance(r, dict) and r.get('itemId'): req[r['itemId']] = req.get(r['itemId'], 0) + r['quantity']
        if req:
            nm = en(ph.get('name'))
            projects.append({'id': 'p_%s_%d' % (p['id'], i + 1), 'n': '%s, phase %d%s' % (en(p['name']), i + 1, (': ' + nm) if nm else ''), 'req': req})
json.dump({'sha': sha, 'items': items, 'hideout': hideout, 'projects': projects, 'benches': benches},
          open(out, 'w', encoding='utf-8'), separators=(',', ':'), ensure_ascii=False)
print(len(items), len(hideout), len(projects))
