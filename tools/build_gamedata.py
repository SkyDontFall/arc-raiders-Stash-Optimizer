"""Build data/src/main/assets/gamedata-sources.json, the game data that ships inside the app.

Usage:
  python tools/build_gamedata.py [out.json]

Optional: set METAFORGE_API_KEY_FILE to a file holding your MetaForge API key for a higher rate limit.
The key is read from the file, sent only to metaforge.app, and never written anywhere.

Sources:
  - MetaForge (https://metaforge.app/arc-raiders/api): items with crafting components, and quests.
    Free to use with a visible credit to metaforge.app, which the app shows.
  - github.com/RaidTheory/arcraiders-data (MIT): workshop upgrade costs (hideout/*.json) and project
    phase costs (projects.json), which MetaForge doesn't publish.

This script only downloads and trims: it keeps the fields the app reads, in the sources' own shape.
All the rules (which items count, id matching, bench names) live in one place, GameDataBuilder.kt, which
the app runs on this file at first launch and on every refresh. So there is nothing here to keep in step.
"""
import datetime, json, os, sys, time, urllib.request, urllib.error

OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), '..', 'data', 'src', 'main', 'assets', 'gamedata-sources.json')
MF = 'https://metaforge.app/api/arc-raiders'
REPO = 'RaidTheory/arcraiders-data'
UA = 'StashOptimizer/1.0 (personal Android app; game data build script)'

key = None
if os.environ.get('METAFORGE_API_KEY_FILE'):
    with open(os.environ['METAFORGE_API_KEY_FILE'], encoding='utf-8') as fh:
        key = fh.read().strip() or None


def get(url, headers=None, tries=4):
    h = {'User-Agent': UA, 'Accept': 'application/json'}
    h.update(headers or {})
    for attempt in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=60) as r:
                return json.loads(r.read().decode('utf-8'))
        except urllib.error.HTTPError as e:
            if e.code == 429 and attempt < tries - 1:
                wait = int(e.headers.get('Retry-After') or 30)
                print(f'  rate limited, waiting {wait}s', file=sys.stderr)
                time.sleep(min(wait, 120))
                continue
            raise


def mf(path):
    return get(MF + path, {'X-API-Key': key} if key else None)


def mf_pages(path, limit):
    """Pages until the total is reached. MetaForge's last page can still say hasNextPage, so count instead."""
    out, page = [], 1
    while True:
        j = mf(f'{path}{"&" if "?" in path else "?"}page={page}&limit={limit}')
        data = j.get('data') or []
        out += data
        p = j.get('pagination') or {}
        total, pages = p.get('total'), p.get('totalPages')
        print(f'  {path} page {page}: {len(out)}/{total}', file=sys.stderr)
        if not data or (total is not None and len(out) >= total) or (pages is not None and page >= pages):
            return out
        page += 1


def pick(o, *keys):
    return {k: o[k] for k in keys if k in o and o[k] is not None}


def ref_list(lst, inner):
    """[{quantity, component|item: {id}}] -> the same with only the id kept."""
    out = []
    for c in lst or []:
        if not isinstance(c, dict):
            continue
        ref = c.get(inner) if isinstance(c.get(inner), dict) else {}
        out.append({'quantity': c.get('quantity'), inner: {'id': ref.get('id')}})
    return out


def trim_item(i):
    t = pick(i, 'id', 'name', 'item_type', 'rarity', 'value', 'workbench')
    sb = i.get('stat_block') or {}
    if sb.get('stackSize') is not None:
        t['stat_block'] = {'stackSize': sb['stackSize']}
    if i.get('components'):
        t['components'] = ref_list(i['components'], 'component')
    if i.get('recycle_components'):
        t['recycle_components'] = ref_list(i['recycle_components'], 'component')
    recipes = ((i.get('relationships') or {}).get('recipes')) or []
    if recipes:
        t['relationships'] = {'recipes': [pick(r, 'outputQuantity', 'station') for r in recipes if isinstance(r, dict)]}
    return t


def trim_quest(q):
    t = pick(q, 'id', 'name', 'trader_name')
    t['required_items'] = [
        {'item_id': r.get('item_id') or (r.get('item') or {}).get('id'), 'quantity': r.get('quantity')}
        for r in q.get('required_items') or [] if isinstance(r, dict)
    ]
    return t


en = lambda x: (x or {}).get('en') if isinstance(x, dict) else x


def community():
    tree = get(f'https://api.github.com/repos/{REPO}/git/trees/main?recursive=1')['tree']
    files = sorted(e['path'] for e in tree if e['type'] == 'blob' and e['path'].startswith('hideout/')
                   and e['path'].endswith('.json') and e['path'].count('/') == 1)
    raw = lambda p: get(f'https://raw.githubusercontent.com/{REPO}/main/{p}')
    hideout = []
    for f in files:
        d = raw(f)
        hideout.append({'id': d.get('id'), 'name': en(d.get('name')), 'maxLevel': d.get('maxLevel'),
                        'levels': [pick(L, 'level', 'requirementItemIds') for L in d.get('levels') or []]})
    projects = []
    for p in raw('projects.json'):
        projects.append({'id': p.get('id'), 'name': en(p.get('name')), 'disabled': bool(p.get('disabled')),
                         'phases': [{'name': en(ph.get('name')), 'requirementItemIds': ph.get('requirementItemIds') or []}
                                    for ph in p.get('phases') or []]})
    return hideout, projects


print('MetaForge items…', file=sys.stderr)
items = [trim_item(i) for i in mf_pages('/items?includeComponents=true', 100)]
print('MetaForge quests…', file=sys.stderr)
quests = [trim_quest(q) for q in mf_pages('/quests', 100)]
print('Community workshop and projects…', file=sys.stderr)
hideout, projects = community()

data = {
    'builtAt': datetime.date.today().isoformat(),
    'metaforge': {'items': items, 'quests': quests},
    'community': {'hideout': hideout, 'projects': projects},
}
with open(OUT, 'w', encoding='utf-8', newline='\n') as fh:
    json.dump(data, fh, separators=(',', ':'), ensure_ascii=False)
print(len(items), 'items,', len(quests), 'quests,', len(hideout), 'workshop modules,', len(projects), 'projects,',
      os.path.getsize(OUT), 'bytes')
