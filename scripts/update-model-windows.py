#!/usr/bin/env python3
"""Writes the context windows and prices the Assistant's agent knows, from pi's model catalog (pi-ai, MIT).

    scripts/update-model-windows.py [PI_AI_DATA_DIR]

PI_AI_DATA_DIR is pi-ai's dist/providers/data (default: the pi installed for this user). One window
a model, whoever serves it: the smallest any provider gives, so a guess never overshoots. Ids are
kept as the Assistant looks them up: lower case, without the provider before the last "/" and
without a ":variant" after. Run it when models people use are missing; commit what it writes.
"""
import glob, json, os, sys
import urllib.parse

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   'app/src/main/assets/assistant/model-windows.json')

def default_dir():
    found = sorted(glob.glob(os.path.expanduser(
        '~/.pi/agent/install/releases/*/node_modules/@earendil-works/pi-ai/dist/providers/data')))
    if not found:
        sys.exit('pi-ai was not found: give its dist/providers/data folder')
    return found[-1]

def normal(model_id):
    name = model_id.lower().lstrip('~')
    name = name.rsplit('/', 1)[-1]
    return name.split(':', 1)[0].strip()

def models(node, out):
    if isinstance(node, dict):
        if 'id' in node and isinstance(node.get('contextWindow'), int):
            out.append((node['id'], node['contextWindow']))
        for value in node.values():
            models(value, out)
    elif isinstance(node, list):
        for value in node:
            models(value, out)

data = sys.argv[1] if len(sys.argv) > 1 else default_dir()
windows = {}
for path in sorted(glob.glob(os.path.join(data, '*.json'))):
    found = []
    with open(path) as f:
        models(json.load(f), found)
    for model_id, window in found:
        name = normal(model_id)
        if not name or window < 1024:
            continue
        windows[name] = min(window, windows.get(name, window))
version = ''
package = os.path.join(data, '..', '..', '..', 'package.json')
if os.path.exists(package):
    version = ' ' + json.load(open(package)).get('version', '')
os.makedirs(os.path.dirname(OUT), exist_ok=True)
with open(OUT, 'w') as f:
    json.dump({'source': 'pi-ai%s model catalog (MIT), the smallest window any provider gives' % version,
               'windows': dict(sorted(windows.items()))}, f, indent=0, separators=(',', ':'))
    f.write('\n')
print('%d models -> %s' % (len(windows), OUT))


# Prices, by the service's host: the same model costs another sum elsewhere.
PRICES = os.path.join(os.path.dirname(OUT), 'model-prices.json')
# Paid by the month or reached with another login than a key: a price a token would mislead.
NO_PRICE = ('chatgpt.com', 'githubcopilot.com', 'token-plan', 'amazonaws.com', 'aiplatform', 'radius.pi.dev')

def priced(node, out):
    if isinstance(node, dict):
        if 'id' in node and isinstance(node.get('cost'), dict):
            host = urllib.parse.urlparse(node.get('baseUrl') or '').hostname or ''
            cost = node['cost']
            row = [cost.get(k, 0) for k in ('input', 'output', 'cacheRead', 'cacheWrite')]
            free = node['id'].endswith(':free')
            # Nought is what the catalog has where nobody knows.
            if host and '{' not in host and not any(n in host for n in NO_PRICE) and (free or any(row)) and min(row) >= 0:
                for tier in cost.get('tiers', []):
                    row.append([tier['inputTokensAbove']] + [tier.get(k, 0) for k in ('input', 'output', 'cacheRead', 'cacheWrite')])
                out.setdefault(host, {})[node['id'].lower()] = row
        for value in node.values():
            priced(value, out)
    elif isinstance(node, list):
        for value in node:
            priced(value, out)

prices = {}
for path in sorted(glob.glob(os.path.join(data, '*.json'))):
    with open(path) as f:
        priced(json.load(f), prices)
with open(PRICES, 'w') as f:
    f.write('{\n"source":%s,\n"unit":"dollars a million tokens: input, output, read from cache, written to cache, then [above so many tokens, the same four]",\n"services":{\n'
            % json.dumps('pi-ai%s model catalog (MIT)' % version))
    f.write(',\n'.join('%s:{\n%s\n}' % (json.dumps(host), ',\n'.join('%s:%s' % (json.dumps(m), json.dumps(row, separators=(',', ':')))
            for m, row in sorted(models_.items()))) for host, models_ in sorted(prices.items())))
    f.write('\n}\n}\n')
print('%d prices of %d services -> %s' % (sum(map(len, prices.values())), len(prices), PRICES))
