"""Rebuild cards_<lang>.properties from a pre-migration description snapshot.

The snapshot (``desc_snapshot.txt``) records pre-migration text keyed by rule path, but five
decks share the bare ``rule.*`` namespace, so a path alone does not identify its deck.
Resolution strategy:

  1. For each deck file, collect its ``*.description`` rule paths in file order.
  2. Apportion the snapshot's entries to decks using those paths, so a shared bare
     ``rule.contactNN...`` path is consumed by exactly one deck.
  3. Emit ``<localization key>=<snapshot text>``.

Verifies the result is lossless: every snapshot text must appear exactly once.

NOTE: requires ``desc_snapshot.txt`` in the backend working directory, produced before the
migration via:
    python - <<'PY'
    import glob, io
    rows = []
    for f in glob.glob('src/main/resources/*_contacts.properties'):
        t = io.open(f, encoding='utf-8').read().replace('\\r\\n', '\\n')
        for l in t.split('\\n'):
            if '.description=' in l and not l.lstrip().startswith('#'):
                k, _, v = l.partition('=')
                if v.strip():
                    rows.append('%s=%s' % (k.strip(), v.strip()))
    io.open('desc_snapshot.txt', 'w', encoding='utf-8').write('\\n'.join(sorted(rows)))
    PY
"""
import io
from collections import Counter, defaultdict

RES = 'src/main/resources/'
LANG = 'ru'

DECKS = [
    ('another_contacts.properties', 'another'),
    ('search_contacts.properties', 'search'),
    ('special_contacts.properties', 'special'),
    ('common_contacts.properties', 'common'),
    ('america_contacts.properties', 'america'),
    ('europe_contacts.properties', 'europe'),
    ('asia_contacts.properties', 'asia'),
    ('expedition_contacts.properties', 'expedition'),
]


def load_snapshot():
    """Ordered list of (rule_path, text) captured before migration."""
    rows = []
    with io.open('desc_snapshot.txt', encoding='utf-8') as fh:
        for line in fh:
            line = line.rstrip('\n')
            if '.description=' not in line:
                continue
            p, _, v = line.partition('=')
            p, v = p.strip(), v.strip()
            if v and not v.startswith('card.'):
                rows.append((p, v))
    return rows


def deck_keys(deck_file):
    """[(localization key, rule_path)] for a migrated deck file, in order."""
    t = io.open(RES + deck_file, encoding='utf-8').read().replace('\r\n', '\n')
    out = []
    for line in t.split('\n'):
        if '.description=' not in line or line.lstrip().startswith('#'):
            continue
        path, _, value = line.partition('=')
        path, value = path.strip(), value.strip()
        if value.startswith('card.'):
            out.append((value, path))
    return out


def main():
    snap_rows = load_snapshot()

    # Snapshot texts grouped by rule path, preserving multiplicity.
    snap_by_path = defaultdict(list)
    for p, v in snap_rows:
        snap_by_path[p].append(v)

    assigned = {}          # localization key -> text
    consumed = Counter()   # rule path -> how many snapshot entries we used
    unresolved = []

    for deck_file, _deck in DECKS:
        try:
            keys = deck_keys(deck_file)
        except FileNotFoundError:
            continue
        for key, rule_path in keys:
            texts = snap_by_path.get(rule_path)
            if not texts:
                unresolved.append((deck_file, rule_path))
                continue
            idx = consumed[rule_path]
            if idx >= len(texts):
                unresolved.append((deck_file, rule_path))
                continue
            text = texts[idx]
            consumed[rule_path] = idx + 1
            if key in assigned and assigned[key] != text:
                raise SystemExit('key conflict: %s' % key)
            assigned[key] = text

    # Lossless check: every snapshot text must be used exactly once.
    used = Counter()
    for key, text in assigned.items():
        used[text] += 1
    snap_c = Counter(v for _, v in snap_rows)
    lost = snap_c - used
    extra = used - snap_c

    header = (
        '# Card text (%s). Managed by rebuild_bundle.py from desc_snapshot.txt\n'
        '# Keys are referenced from rule decks via *.description=card.<deck>.<path>\n'
        '# Encoding: UTF-8 (no BOM), CRLF.\n\n' % LANG
    )
    body = '\n'.join('%s=%s' % (k, v) for k, v in sorted(assigned.items()))
    data = (header + body + '\n').encode('utf-8').replace(b'\r\n', b'\n').replace(b'\n', b'\r\n')
    io.open(RES + 'cards_%s.properties' % LANG, 'wb').write(data)

    print('snapshot texts :', len(snap_rows))
    print('bundle keys    :', len(assigned))
    print('lost           :', sum(lost.values()))
    print('extra          :', sum(extra.values()))
    print('unresolved     :', len(unresolved))
    for f, p in unresolved[:6]:
        print('    ', f, p)
    print('RESULT:', 'LOSSLESS' if not lost and not extra else 'MISMATCH')


if __name__ == '__main__':
    main()